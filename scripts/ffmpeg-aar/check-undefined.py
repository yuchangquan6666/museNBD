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
"""
import glob
import os
import subprocess
import sys

ALLOWLIST = {
    "_ZNSt6__ndk127__from_chars_floating_pointIfEENS_19__from_chars_resultIT_EEPKcS5_NS_12chars_formatE",
    "_ZNSt6__ndk127__from_chars_floating_pointIdEENS_19__from_chars_resultIT_EEPKcS5_NS_12chars_formatE",
}


def syms(path, undefined):
    flag = "--undefined-only" if undefined else "--defined-only"
    out = subprocess.run(["nm", "-D", flag, path], capture_output=True, text=True)
    if out.returncode != 0:
        raise SystemExit("nm failed on %s: %s" % (path, out.stderr.strip()))
    names = set()
    for line in out.stdout.splitlines():
        parts = line.split()
        if len(parts) >= 3 and parts[1] in ("U", "w", "T", "W", "D", "B", "R"):
            names.add(parts[2].split("@")[0])
        elif len(parts) == 2 and parts[0] in ("U", "w"):
            names.add(parts[1].split("@")[0])
    return names


def main():
    so_path, ndk27, ndk29, unified, triple = sys.argv[1:6]
    sysroot_lib = os.path.join(
        ndk27, "toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib", triple)
    providers = [unified]
    for cand in glob.glob(os.path.join(sysroot_lib, "*.so")):
        providers.append(cand)
    ndk29_cxx = os.path.join(
        ndk29, "toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib",
        triple, "libc++_shared.so")
    if not os.path.isfile(ndk29_cxx):
        raise SystemExit("NDK29 libc++_shared.so not found at %s" % ndk29_cxx)
    providers.append(ndk29_cxx)
    # Oracle premise: NDK 29's libc++ must define both allowlisted symbols.
    def29 = syms(ndk29_cxx, undefined=False)
    for sym in sorted(ALLOWLIST):
        print(("PASS " if sym in def29 else "FAIL ") +
              "NDK29 libc++_shared.so defines " + sym.split("EENS_")[0][-40:])
        if sym not in def29:
            raise SystemExit("oracle premise broken: NDK29 libc++ lacks " + sym)
    provided = set()
    for p in providers:
        provided |= syms(p, undefined=False)
    und = syms(so_path, undefined=True)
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
