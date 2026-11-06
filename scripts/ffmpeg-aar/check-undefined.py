#!/usr/bin/env python3
"""Bound the undefined symbols of a freshly linked libffmpegJNI.so.

The fork's libplacebo.a was built against NDK 29's libc++ (see
native-dependencies.properties: android.ndk.version=29.0.14206865), which
provides floating-point std::from_chars; NDK 27's libc++ (LLVM 18) does
not, so the link is done WITHOUT -Wl,--no-undefined and the two symbols
below stay undefined until runtime. They are proven to resolve at runtime:
the APK's libc++_shared.so comes from G3's lib-mpvplayer-release.aar and
`nm -D` on that file (both ABIs) shows both symbols defined; the NDK 29
copy on the runner is used here as a second oracle.

Rule: UND(libffmpegJNI.so) minus DEF(all providers) must be EXACTLY the
allowlist. Anything else unresolved fails the build.

Providers are discovered with find (never a guessed path): the unified
libffmpeg.so, the NDK 27 sysroot stubs for the linked system libs, the
NDK 27 libc++_shared.so, and the NDK 29 libc++_shared.so (oracle).
Symbols are read with readelf --dyn-syms, which works on NDK stub .so
files where nm -D sees nothing (run-3 lesson, 42298582892).
"""
import glob
import os
import re
import subprocess
import sys

ALLOWLIST = {
    "_ZNSt6__ndk127__from_chars_floating_pointIfEENS_19__from_chars_resultIT_EEPKcS5_NS_12chars_formatE",
    "_ZNSt6__ndk127__from_chars_floating_pointIdEENS_19__from_chars_resultIT_EEPKcS5_NS_12chars_formatE",
}
SYSTEM_LIBS = ["libc.so", "libm.so", "libdl.so", "liblog.so",
               "libandroid.so", "libEGL.so", "libGLESv3.so"]


def readelf_syms(path, want_undefined):
    out = subprocess.run(["readelf", "--dyn-syms", "-W", path],
                         capture_output=True, text=True)
    if out.returncode != 0:
        raise SystemExit("readelf failed on %s: %s" % (path, out.stderr.strip()))
    names = set()
    for line in out.stdout.splitlines():
        m = re.match(r"\s*\d+:\s+[0-9a-f]+\s+\d+\s+\S+\s+\S+\s+\S+\s+(\S+)\s+(\S+)", line)
        if not m:
            continue
        ndx, name = m.group(1), m.group(2).split("@")[0]
        if not name:
            continue
        if want_undefined and ndx == "UND":
            names.add(name)
        elif not want_undefined and ndx != "UND":
            names.add(name)
    return names


def find_lib(root, triple, name):
    """Find <name> under sysroot/usr/lib/<triple>*, prefer highest API dir."""
    cands = glob.glob(os.path.join(root, "toolchains/llvm/prebuilt/linux-x86_64/"
                                   "sysroot/usr/lib", triple + "*", name))
    cands += glob.glob(os.path.join(root, "toolchains/llvm/prebuilt/linux-x86_64/"
                                    "sysroot/usr/lib", triple, name))
    cands = sorted(set(cands))
    if not cands:
        raise SystemExit("provider not found: %s under %s" % (name, root))
    return cands[-1]


def main():
    so_path, ndk27, ndk29, unified, triple = sys.argv[1:6]
    providers = [unified]
    for lib in SYSTEM_LIBS:
        providers.append(find_lib(ndk27, triple, lib))
    providers.append(find_lib(ndk27, triple, "libc++_shared.so"))
    ndk29_cxx = find_lib(ndk29, triple, "libc++_shared.so")
    providers.append(ndk29_cxx)
    print("providers (%d):" % len(providers))
    for p in providers:
        print("  " + p)
    # Oracle premise: NDK 29's libc++ must define both allowlisted symbols.
    def29 = readelf_syms(ndk29_cxx, want_undefined=False)
    for sym in sorted(ALLOWLIST):
        ok = sym in def29
        print(("PASS " if ok else "FAIL ") + "NDK29 libc++ defines " + sym)
        if not ok:
            raise SystemExit("oracle premise broken: NDK29 libc++ lacks " + sym)
    provided = set()
    for p in providers:
        provided |= readelf_syms(p, want_undefined=False)
    und = readelf_syms(so_path, want_undefined=True)
    missing = und - provided
    print("undefined in %s: %d; unresolved after providers: %d"
          % (os.path.basename(so_path), len(und), len(missing)))
    for sym in sorted(missing):
        print("  unresolved: " + sym)
    if missing == ALLOWLIST:
        print("CHECK-UNDEFINED: PASS (unresolved == allowlist, 2 from_chars symbols)")
    else:
        print("CHECK-UNDEFINED: FAIL (unresolved != allowlist)")
        print("  expected only: %s" % sorted(ALLOWLIST))
        sys.exit(1)


if __name__ == "__main__":
    main()
