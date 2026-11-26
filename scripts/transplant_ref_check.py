#!/usr/bin/env python3
"""NBD transplant reference gate (5.8.14, adapted from BD 56.9 method_ref_check.py).

BD lesson (56.9 D1): no existing gate checked that an invoke target actually
exists in its declaring class. NBD learned the same lesson the hard way:
route-B transplanted PlayerView$1 whole-class from the old fork, but the
synthetic accessor it calls, PlayerView.access$202 (videoTransform setter),
was never added to the merge spec -- the 5.8.13 APK crashed with
NoSuchMethodError only when the animation ran to completion.

This gate checks, for merged AAR jars AND for a finished APK's dex files,
that every method/field reference whose owner class is defined in the checked
set resolves to a definition in that class or one of its superclasses /
interfaces. The chain is walked through the FULL universe: the checked jars /
dex plus the platform android.jar (compileSdk 37, the same one the build
compiles against), so a reference to an inherited framework method resolves
instead of being waved through as "external". A reference whose owner class
is not in the checked set at all is EXTERNAL (framework / other library),
not a failure. Only references provably dangling inside the checked set FAIL.

Crucially, the check covers references made BY transplanted classes
themselves (PlayerView$1's access$202 call is the calibration case), not
just host-code references.

Without --android-jar (fallback): a chain that leaves the checked set at a
framework class is EXTERNAL, except synthetic compiler-generated methods
(access$* / lambda$*), which javac only ever defines in the owner class
itself -- those FAIL when absent from the owner even without the platform
jar. With --android-jar (normal path) the walk is complete and FAIL is
rigorous. One stub gap is handled explicitly: android.jar drops covariant
return-type overrides (ByteBuffer declares only position(I) Buffer, while
the real libcore class also has position(I) ByteBuffer); a same-name+params
method whose return type is a supertype of the ref's return type counts as
resolved (covariant-return fallback).

Calibration:
  --jar  on the 5.8.13 (M12) merged media3-ui jar -> FAIL, exactly 1:
         PlayerView$1 -> PlayerView.access$202
  --jar  on the 5.8.14 merged media3-ui jar -> PASS (0 failures)
  --apk  on the 5.8.13 signed APK -> FAIL, 3: the access$202 ref plus 2
         pre-existing desugar-latent field refs (j$.sun.misc.DesugarUnsafe
         ARRAY_BYTE_BASE_OFFSET / ARRAY_BYTE_INDEX_SCALE, used by
         j$.sun.nio.cs.StringUTF16.getChar but never defined in the APK's
         DesugarUnsafe; dexdump-confirmed, out of scope for 5.8.14 -- see
         the 5.8.14 report, do NOT allowlist them away silently)
  --apk  on the 5.8.14 signed APK -> FAIL, 2 (the same 2 desugar-latent
         refs; access$202 resolved)

Usage:
  python3 transplant_ref_check.py --jar merged-media3-common.jar merged-media3-extractor.jar merged-media3-ui.jar [--android-jar ~/workspace/tools/android-sdk-musenbd/platforms/android-37/android.jar]
  python3 transplant_ref_check.py --apk app-mobile-arm64-v8a-debug.apk [--apk app-mobile-armeabi-v7a-debug.apk] [--android-jar ...]
Exit 1 if any FAIL, else 0.
"""
import io
import struct
import sys
import zipfile

OBJECT_METHODS = {
    ("getClass", "()Ljava/lang/Class;"), ("hashCode", "()I"),
    ("equals", "(Ljava/lang/Object;)Z"), ("toString", "()Ljava/lang/String;"),
    ("clone", "()Ljava/lang/Object;"), ("notify", "()V"),
    ("notifyAll", "()V"), ("wait", "()V"), ("wait", "(J)V"),
    ("wait", "(JI)V"), ("finalize", "()V"),
}
ANDROID_JAR_DEFAULT = "~/workspace/tools/android-sdk-musenbd/platforms/android-37/android.jar"


def _uleb128(buf, pos):
    result = 0
    shift = 0
    while True:
        b = buf[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not (b & 0x80):
            return result, pos
        shift += 7


# ---------------------------------------------------------------- jar/class
def parse_class(data):
    """Return (this, super, interfaces, fields, methods, refs) for one .class.
    fields/methods: set of (name, desc). refs: list of (kind, owner, name,
    desc) where kind is 'method', 'field' or 'iface-method'. Owner/name are
    internal names (slashes, no L...; prefix)."""
    assert data[:4] == b"\xca\xfe\xba\xbe", "not a class file"
    pos = 8
    cp_count = struct.unpack(">H", data[pos:pos + 2])[0]
    pos += 2
    cp = [None] * cp_count  # 1-based
    i = 1
    while i < cp_count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            ln = struct.unpack(">H", data[pos:pos + 2])[0]
            pos += 2
            cp[i] = ("Utf8", data[pos:pos + ln].decode("utf-8", "replace"))
            pos += ln
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = (tag, struct.unpack(">H", data[pos:pos + 2])[0])
            pos += 2
        elif tag == 15:
            cp[i] = (tag, data[pos], struct.unpack(">H", data[pos + 1:pos + 3])[0])
            pos += 3
        elif tag in (3, 4):
            pos += 4
            cp[i] = (tag, None)
        elif tag in (5, 6):
            pos += 8
            cp[i] = (tag, None)
            i += 1
        elif tag in (9, 10, 11, 12, 17, 18):
            a, b = struct.unpack(">HH", data[pos:pos + 4])
            cp[i] = (tag, a, b)
            pos += 4
        elif tag == 14:
            pos += 4
            cp[i] = (tag, None)
        else:
            raise ValueError(f"bad constant-pool tag {tag} at index {i}")
        i += 1

    def utf(idx):
        return cp[idx][1]

    def cls_name(idx):
        return utf(cp[idx][1])

    pos += 2  # access_flags
    this = cls_name(struct.unpack(">H", data[pos:pos + 2])[0])
    pos += 2
    super_idx = struct.unpack(">H", data[pos:pos + 2])[0]
    pos += 2
    super_name = cls_name(super_idx) if super_idx else None
    ifc_count = struct.unpack(">H", data[pos:pos + 2])[0]
    pos += 2
    ifaces = []
    for _ in range(ifc_count):
        ifaces.append(cls_name(struct.unpack(">H", data[pos:pos + 2])[0]))
        pos += 2
    fields = set()
    methods = set()
    for dest in (fields, methods):
        count = struct.unpack(">H", data[pos:pos + 2])[0]
        pos += 2
        for _ in range(count):
            pos += 2  # access_flags
            name = utf(struct.unpack(">H", data[pos:pos + 2])[0])
            pos += 2
            desc = utf(struct.unpack(">H", data[pos:pos + 2])[0])
            pos += 2
            dest.add((name, desc))
            acount = struct.unpack(">H", data[pos:pos + 2])[0]
            pos += 2
            for _ in range(acount):
                pos += 2  # attribute_name_index
                alen = struct.unpack(">I", data[pos:pos + 4])[0]
                pos += 4 + alen
    refs = []
    for idx in range(1, cp_count):
        e = cp[idx]
        if e is None:
            continue
        if e[0] in (9, 10, 11):
            owner = cls_name(e[1])
            nt = cp[e[2]]
            name, desc = utf(nt[1]), utf(nt[2])
            kind = "field" if e[0] == 9 else ("iface-method" if e[0] == 11 else "method")
            refs.append((kind, owner, name, desc))
        elif e[0] == 15:
            # MethodHandle: resolve its target ref as well (lambda targets).
            tgt = cp[e[2]]
            if tgt is not None and tgt[0] in (9, 10, 11):
                owner = cls_name(tgt[1])
                nt = cp[tgt[2]]
                name, desc = utf(nt[1]), utf(nt[2])
                kind = "field" if tgt[0] == 9 else ("iface-method" if tgt[0] == 11 else "method")
                refs.append((kind, owner, name, desc))
    return this, super_name, ifaces, fields, methods, refs


def load_jar_classes(path):
    """Map internal class name -> (super, ifaces, fields, methods); plus refs."""
    classes = {}
    all_refs = []
    with zipfile.ZipFile(path) as z:
        for name in z.namelist():
            if not name.endswith(".class"):
                continue
            this, sup, ifaces, fields, methods, refs = parse_class(z.read(name))
            if this in classes:
                raise SystemExit(f"duplicate class {this} in {path}")
            classes[this] = (sup, ifaces, fields, methods)
            for kind, owner, mname, desc in refs:
                all_refs.append((this, kind, owner, mname, desc))
    return classes, all_refs


# ---------------------------------------------------------------- dex
def parse_dex(data):
    """Return (classes, all_refs) for one dex. Keys are type descriptors
    (e.g. 'Landroidx/media3/ui/PlayerView;'). all_refs are (src, kind,
    owner, name, desc) with src=None (id-table refs have no single source)."""
    def u32(off):
        return struct.unpack("<I", data[off:off + 4])[0]

    def u16(off):
        return struct.unpack("<H", data[off:off + 2])[0]

    string_ids_size, string_ids_off = u32(56), u32(60)
    type_ids_size, type_ids_off = u32(64), u32(68)
    proto_ids_size, proto_ids_off = u32(72), u32(76)
    field_ids_size, field_ids_off = u32(80), u32(84)
    method_ids_size, method_ids_off = u32(88), u32(92)
    class_defs_size, class_defs_off = u32(96), u32(100)
    strings = []
    for i in range(string_ids_size):
        off = u32(string_ids_off + 4 * i)
        _, p = _uleb128(data, off)
        end = data.index(b"\x00", p)
        strings.append(data[p:end].decode("utf-8", "replace"))
    types = [strings[u32(type_ids_off + 4 * i)] for i in range(type_ids_size)]
    protos = []
    for i in range(proto_ids_size):
        base = proto_ids_off + 12 * i
        ret = types[u32(base + 4)]
        plist_off = u32(base + 8)
        params = []
        if plist_off:
            n = u32(plist_off)
            params = [types[u16(plist_off + 4 + 2 * j)] for j in range(n)]
        protos.append("(" + "".join(params) + ")" + ret)
    field_ids = []
    for i in range(field_ids_size):
        base = field_ids_off + 8 * i
        field_ids.append((types[u16(base)], types[u16(base + 2)], strings[u32(base + 4)]))
    method_ids = []
    for i in range(method_ids_size):
        base = method_ids_off + 8 * i
        method_ids.append((types[u16(base)], protos[u16(base + 2)], strings[u32(base + 4)]))
    classes = {}
    for i in range(class_defs_size):
        base = class_defs_off + 32 * i
        cls = types[u32(base)]
        sup_idx = u32(base + 8)
        sup = types[sup_idx] if sup_idx != 0xFFFFFFFF else None
        ifaces_off = u32(base + 12)
        ifaces = []
        if ifaces_off:
            n = u32(ifaces_off)
            ifaces = [types[u16(ifaces_off + 4 + 2 * j)] for j in range(n)]
        fields, methods = set(), set()
        data_off = u32(base + 24)
        if data_off:
            pos = data_off
            nsf, pos = _uleb128(data, pos)
            nif, pos = _uleb128(data, pos)
            ndm, pos = _uleb128(data, pos)
            nvm, pos = _uleb128(data, pos)
            fidx = 0
            for _ in range(nsf):
                d, pos = _uleb128(data, pos)
                fidx += d
                _, pos = _uleb128(data, pos)  # access_flags
                _, ftype, fname = field_ids[fidx]
                fields.add((fname, ftype))
            fidx = 0
            for _ in range(nif):
                d, pos = _uleb128(data, pos)
                fidx += d
                _, pos = _uleb128(data, pos)  # access_flags
                _, ftype, fname = field_ids[fidx]
                fields.add((fname, ftype))
            midx = 0
            for _ in range(ndm):
                d, pos = _uleb128(data, pos)
                midx += d
                _, pos = _uleb128(data, pos)  # access_flags
                _, pos = _uleb128(data, pos)  # code_off
                _, mproto, mname = method_ids[midx]
                methods.add((mname, mproto))
            midx = 0
            for _ in range(nvm):
                d, pos = _uleb128(data, pos)
                midx += d
                _, pos = _uleb128(data, pos)  # access_flags
                _, pos = _uleb128(data, pos)  # code_off
                _, mproto, mname = method_ids[midx]
                methods.add((mname, mproto))
        classes[cls] = (sup, ifaces, fields, methods)
    # Reference set: every method/field id in the tables. An id whose owner
    # class is defined in this APK must resolve inside the APK (or the
    # platform jar); anything else is external. This is the conservative
    # gate: a dangling transplanted accessor (owner in-APK, method absent)
    # FAILs here, exactly as it did at runtime.
    all_refs = []
    for (owner, mproto, mname) in method_ids:
        all_refs.append((None, "method", owner, mname, mproto))
    for (owner, ftype, fname) in field_ids:
        all_refs.append((None, "field", owner, fname, ftype))
    return classes, all_refs


# ---------------------------------------------------------------- resolver
def _key(kind_key, raw):
    """Normalize a class key to internal form (slashes, no L...;).
    Jar keys already are; dex keys are descriptors."""
    if raw is None:
        return None
    if raw.startswith("L") and raw.endswith(";"):
        return raw[1:-1]
    return raw


def _split_desc(desc):
    """'(params)ret' -> (params, ret)."""
    i = desc.index(")")
    return desc[1:i], desc[i + 1:]


def _is_subtype(sub, sup, universe):
    """Is `sub` a subtype of `sup`? Both are type descriptors (or internal
    names for classes). Used only for the covariant-return fallback."""
    if sub == sup:
        return True
    if len(sub) == 1 or len(sup) == 1:
        return False  # primitives (equality handled above)
    if sub.startswith("["):
        if sup.startswith("["):
            return _is_subtype(sub[1:], sup[1:], universe)
        return sup in ("Ljava/lang/Object;", "Ljava/lang/Cloneable;",
                       "Ljava/io/Serializable;")
    if sup.startswith("["):
        return False
    sub_i, sup_i = _key(None, sub), _key(None, sup)
    # Walk sub's superclass + interface chain in the universe.
    stack, seen = [sub_i], set()
    while stack:
        cur = stack.pop()
        if cur in seen or not cur:
            continue
        seen.add(cur)
        if cur == sup_i:
            return True
        e = universe.get(cur)
        if e is None:
            continue
        if e[0]:
            stack.append(e[0])
        stack.extend(e[1])
    return False


def resolve_member(universe, checked_keys, kind, owner, name, desc):
    """Resolve one (kind, owner, name, desc) reference. `universe` is the
    checked classes plus the platform jar (platform entries win on key
    collision: at runtime the boot classloader shadows APK stubs in
    android.*/java.* namespaces, e.g. the 968 android.* stub classes R8
    leaves in classes24.dex). `checked_keys` is the set of owner classes
    the gate judges: only references whose owner is in the checked set can
    FAIL; references to platform/other-library owners are EXTERNAL -- the
    platform jar only supplies chain definitions for the walk, never a
    verdict on its own classes. Returns 'ok', 'external' or 'fail'.

    Exact-descriptor match in the owner chain wins. Failing that, a
    covariant-return fallback applies: android.jar stubs drop covariant
    overrides (e.g. ByteBuffer only declares position(I)Ljava/nio/Buffer;
    while the real libcore class also has position(I)Ljava/nio/ByteBuffer;,
    which upstream code references). If a method with the same name+params
    exists in the chain whose return type is a supertype of the ref's
    return type, the real runtime class has the override -- 'ok'.
    Synthetic methods (access$* / lambda$*) are only ever defined in the
    owner class itself, so for them an absent owner-local definition is
    'fail' even when the chain leaves the universe at a framework class.
    """
    if owner not in checked_keys:
        return "external"
    params, ret = _split_desc(desc) if kind == "method" else (None, desc)
    stack, seen = [owner], set()
    first_outside = None
    covariant = False
    while stack:
        cur = stack.pop()
        if cur in seen or not cur:
            continue
        seen.add(cur)
        if cur not in universe:
            if first_outside is None:
                first_outside = cur
            continue
        e = universe[cur]
        if (name, desc) in e[2 if kind == "field" else 3]:
            return "ok"
        if kind == "method":
            for (mname, mdesc) in e[3]:
                if mname != name:
                    continue
                mparams, mret = _split_desc(mdesc)
                if mparams == params and _is_subtype(ret, mret, universe):
                    covariant = True
        if e[0]:
            stack.append(e[0])
        stack.extend(e[1])
    if covariant:
        return "ok"
    if first_outside is None:
        # Chain fully inside the universe, ends at java/lang/Object.
        if kind == "method" and (name, desc) in OBJECT_METHODS:
            return "external"
        return "fail"
    if name.startswith("access$") or name.startswith("lambda$"):
        e = universe[owner]
        return "fail" if (name, desc) not in e[2 if kind == "field" else 3] else "ok"
    return "external"


def check_refs(checked, platform, all_refs, mode):
    """checked: key -> (super, ifaces, fields, methods) in internal form.
    platform: same shape from android.jar (definitions only)."""
    universe = dict(checked)
    universe.update(platform)  # platform wins on key collision (boot wins)

    fails, external, checked_n = [], [], 0
    checked_keys = set(checked)
    seen_refs = set()
    for src, kind, owner_raw, name, desc in all_refs:
        owner = _key(None, owner_raw)
        key = (kind, owner, name, desc)
        if key in seen_refs:
            continue
        seen_refs.add(key)
        checked_n += 1
        # A method/field id that the owner class itself defines is a
        # definition, not a dangling reference. (Dex method_ids list every
        # method a dex class defines, including its own <clinit>; without
        # this skip, stub android.* classes' own <clinit> would FAIL
        # because android.jar stubs declare no <clinit>.)
        own = checked.get(owner)
        if own is not None and (name, desc) in own[2 if kind == "field" else 3]:
            continue
        r = resolve_member(universe, checked_keys, kind, owner, name, desc)
        if r == "ok":
            continue
        if r == "fail":
            fails.append((src, kind, owner, name, desc))
        else:
            external.append((src, kind, owner, name, desc))
    print(f"[{mode}] refs checked (dedup): {checked_n}")
    print(f"[{mode}] IN-SET FAILURES: {len(fails)}")
    for src, kind, owner, name, desc in fails[:50]:
        print(f"  FAIL {src or '?'} {kind} {owner}->{name}{desc}")
    print(f"[{mode}] EXTERNAL (owner/chain leaves set): {len(external)}")
    return 1 if fails else 0


def load_platform(path):
    import os
    if not path:
        return {}
    path = os.path.expanduser(path)
    classes, _ = load_jar_classes(path)
    print(f"[platform] {path}: {len(classes)} classes")
    return classes


def main(argv):
    args = argv[1:]
    android_jar = None
    if "--android-jar" in args:
        i = args.index("--android-jar")
        android_jar = args[i + 1]
        args = args[:i] + args[i + 2:]
    if len(args) < 2 or args[0] not in ("--jar", "--apk"):
        print(__doc__)
        return 2
    mode, paths = args[0], args[1:]
    platform = load_platform(android_jar) if android_jar else {}
    if mode == "--jar":
        checked, all_refs = {}, []
        for p in paths:
            c, r = load_jar_classes(p)
            for k, v in c.items():
                if k in checked:
                    raise SystemExit(f"duplicate class {k} in {p}")
                checked[k] = v
            all_refs.extend(r)
        return check_refs(checked, platform, all_refs, "jar")
    checked, all_refs = {}, []
    for p in paths:
        with zipfile.ZipFile(p) as z:
            for name in sorted(z.namelist()):
                if not (name.startswith("classes") and name.endswith(".dex")):
                    continue
                c, r = parse_dex(z.read(name))
                for k, v in c.items():
                    kk = _key(None, k)
                    if kk in checked:
                        raise SystemExit(f"duplicate dex class {k} in {p}")
                    checked[kk] = (_key(None, v[0]), [_key(None, x) for x in v[1]], v[2], v[3])
                all_refs.extend(r)
    return check_refs(checked, platform, all_refs, "dex")


if __name__ == "__main__":
    sys.exit(main(sys.argv))
