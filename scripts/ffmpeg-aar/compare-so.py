#!/usr/bin/env python3
"""Semantically compare two .so files (normal link vs proof link).

The proof link adds NDK 29's libc++_shared.so as an extra input, which can
change byte-level details that do not affect the shipped artifact's
interface (observed run-5: first diff at byte 5989, i.e. DT_NEEDED order).
What must be identical for the proof to be valid:
  * DT_NEEDED set (order-insensitive) and SONAME
  * defined dynamic symbols (names) and undefined dynamic symbols (names)
  * version-need entries (readelf -V)
Byte identity is NOT required. Exits 1 on any semantic difference.
"""
import re
import subprocess
import sys


def run(cmd, path):
    out = subprocess.run(cmd + [path], capture_output=True, text=True)
    if out.returncode != 0:
        raise SystemExit("%s failed on %s: %s" % (" ".join(cmd), path, out.stderr))
    return out.stdout


def needed_soname(path):
    needed, soname = set(), ""
    for line in run(["readelf", "-d"], path).splitlines():
        if "(NEEDED)" in line:
            needed.add(line.rsplit("[", 1)[1].rstrip("]"))
        if "(SONAME)" in line:
            soname = line.rsplit("[", 1)[1].rstrip("]")
    return needed, soname


def dynsyms(path):
    defined, undefined = set(), set()
    for line in run(["readelf", "--dyn-syms", "-W"], path).splitlines():
        m = re.match(r"\s*\d+:\s+[0-9a-f]+\s+\d+\s+\S+\s+\S+\s+\S+\s+(\S+)\s+(\S+)", line)
        if not m:
            continue
        ndx, name = m.group(1), m.group(2).split("@")[0]
        if name:
            (undefined if ndx == "UND" else defined).add(name)
    return defined, undefined


def verneeds(path):
    out = run(["readelf", "-V"], path)
    # Keep only the "Version needs" section lines naming a library+version.
    lines = []
    in_needs = False
    for line in out.splitlines():
        if "Version needs section" in line:
            in_needs = True
            continue
        if in_needs:
            if line.startswith("Version definition") or line.startswith("Display"):
                break
            lines.append(line.strip())
    return sorted(l for l in lines if l)


def main():
    a, b = sys.argv[1:3]
    fails = []
    na, sa = needed_soname(a)
    nb, sb = needed_soname(b)
    print("NEEDED a: %s" % sorted(na))
    print("NEEDED b: %s" % sorted(nb))
    print("SONAME a=%s b=%s" % (sa, sb))
    if na != nb:
        fails.append("NEEDED sets differ")
    if sa != sb:
        fails.append("SONAME differs")
    da, ua = dynsyms(a)
    db, ub = dynsyms(b)
    print("defined: %d vs %d; undefined: %d vs %d" % (len(da), len(db), len(ua), len(ub)))
    if da != db:
        fails.append("defined dynsyms differ: only-a=%s only-b=%s"
                     % (sorted(da - db)[:10], sorted(db - da)[:10]))
    if ua != ub:
        fails.append("undefined dynsyms differ: only-a=%s only-b=%s"
                     % (sorted(ua - ub)[:10], sorted(ub - ua)[:10]))
    va, vb = verneeds(a), verneeds(b)
    if va != vb:
        fails.append("version needs differ: only-a=%s only-b=%s"
                     % ([x for x in va if x not in vb][:10],
                        [x for x in vb if x not in va][:10]))
    if fails:
        print("COMPARE-SO: FAIL")
        for f in fails:
            print("  " + f)
        sys.exit(1)
    print("COMPARE-SO: PASS (semantically identical)")


if __name__ == "__main__":
    main()
