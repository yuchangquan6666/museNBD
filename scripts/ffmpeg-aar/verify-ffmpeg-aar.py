#!/usr/bin/env python3
"""Verify lib-decoder-ffmpeg-release.aar against the MpvNativeLibraries gate.

Re-implements the ffmpegArchive side of
buildSrc/.../MpvNativeLibraries.hostLibraries() (readelf-based), plus
AAR-content checks (classes.jar, manifest, STORED .so). Exits 1 on any FAIL.
"""
import hashlib
import subprocess
import sys
import zipfile

ABIS = ["arm64-v8a", "armeabi-v7a"]
SPLIT = {
    "libavcodec.so", "libavdevice.so", "libavfilter.so", "libavformat.so",
    "libavutil.so", "libswresample.so", "libswscale.so",
}
EXPECTED_CLASSES = [
    "androidx/media3/decoder/ffmpeg/FfmpegAudioDecoder.class",
    "androidx/media3/decoder/ffmpeg/FfmpegAudioRenderer.class",
    "androidx/media3/decoder/ffmpeg/FfmpegDecoderException.class",
    "androidx/media3/decoder/ffmpeg/FfmpegInitializationData.class",
    "androidx/media3/decoder/ffmpeg/FfmpegLibrary.class",
    "androidx/media3/decoder/ffmpeg/FfmpegVideoDecoder.class",
    "androidx/media3/decoder/ffmpeg/FfmpegVideoRecoveryController.class",
    "androidx/media3/decoder/ffmpeg/FfmpegVideoRenderer.class",
    "androidx/media3/decoder/ffmpeg/package-info.class",
]
# Unified libffmpeg.so, byte-identical to G3's lib-mpvplayer-release.aar.
PIN_SHA256 = {
    "arm64-v8a": "c5c8e6b32d07cabb5859912c7e9f2b92ea4d3cb5559c225ab04c2f3946190835",
    "armeabi-v7a": "3bb69c0fa9c2a75d371476d653f8020f554822e73c0cce6f8853047b2dbb61b1",
}

FAILURES = []


def check(ok, label, detail=""):
    print(("PASS " if ok else "FAIL ") + label + ((" :: " + detail) if detail else ""))
    if not ok:
        FAILURES.append(label)


def readelf_needed(path_bytes, tmp_path):
    with open(tmp_path, "wb") as f:
        f.write(path_bytes)
    out = subprocess.run(["readelf", "-d", tmp_path], capture_output=True, text=True)
    if out.returncode != 0:
        return None, out.stderr.strip()
    needed = []
    for line in out.stdout.splitlines():
        if "(NEEDED)" in line:
            needed.append(line.rsplit("[", 1)[1].rstrip("]"))
    return needed, ""


def readelf_header(tmp_path):
    out = subprocess.run(["readelf", "-h", tmp_path], capture_output=True, text=True)
    cls = machine = ""
    for line in out.stdout.splitlines():
        if "Class:" in line:
            cls = line.split(":", 1)[1].strip()
        if "Machine:" in line:
            machine = line.split(":", 1)[1].strip()
    return cls, machine


def main():
    aar = sys.argv[1]
    z = zipfile.ZipFile(aar)
    names = z.namelist()
    infos = {i.filename: i for i in z.infolist()}

    check("AndroidManifest.xml" in names, "manifest present")
    if "AndroidManifest.xml" in names:
        m = z.read("AndroidManifest.xml").decode()
        check('package="androidx.media3.decoder.ffmpeg"' in m, "manifest package")
        check('android:minSdkVersion="23"' in m, "manifest minSdk 23")
    check("proguard.txt" in names and infos["proguard.txt"].file_size > 0, "proguard.txt non-empty")
    check("R.txt" in names, "R.txt present")
    check("classes.jar" in names, "classes.jar present")

    if "classes.jar" in names:
        import io
        cj = zipfile.ZipFile(io.BytesIO(z.read("classes.jar")))
        cnames = cj.namelist()
        for expected in EXPECTED_CLASSES:
            check(expected in cnames, "classes.jar has " + expected.split("/")[-1])
        check(not any(c.endswith("/R.class") or "/R$" in c for c in cnames),
              "classes.jar has no R class")
        check(len([c for c in cnames if c.endswith(".class")]) >= len(EXPECTED_CLASSES),
              "classes.jar class count >= %d" % len(EXPECTED_CLASSES),
              "%d classes" % len([c for c in cnames if c.endswith(".class")]))

    for abi in ABIS:
        print("--- ABI %s" % abi)
        for split in sorted(SPLIT):
            check("jni/%s/%s" % (abi, split) not in names,
                  "no split entry jni/%s/%s" % (abi, split))
        for lib in ("libffmpegJNI.so", "libffmpeg.so"):
            entry = "jni/%s/%s" % (abi, lib)
            check(entry in names, "%s present" % entry)
            if entry not in names:
                continue
            data = z.read(entry)
            check(0 < len(data) <= 128 * 1024 * 1024, "%s size 1..128MB" % entry,
                  "%d bytes" % len(data))
            check(infos[entry].compress_type == zipfile.ZIP_STORED,
                  "%s STORED" % entry, "compress_type=%d" % infos[entry].compress_type)
            tmp = "/tmp/verify-%s-%s" % (abi, lib)
            needed, err = readelf_needed(data, tmp)
            check(needed is not None, "%s readelf parses" % entry, err)
            if needed is None:
                continue
            cls, machine = readelf_header(tmp)
            want_cls = "ELF64" if abi == "arm64-v8a" else "ELF32"
            want_machine = "AArch64" if abi == "arm64-v8a" else "ARM"
            check(cls == want_cls and machine == want_machine,
                  "%s ELF %s/%s" % (entry, want_cls, want_machine), "%s/%s" % (cls, machine))
            if lib == "libffmpegJNI.so":
                check("libffmpeg.so" in needed, "%s NEEDs libffmpeg.so" % entry,
                      "NEEDs=%s" % ",".join(needed))
                check(not (set(needed) & SPLIT), "%s NEEDs no split lib" % entry,
                      "NEEDs=%s" % ",".join(needed))
            else:
                check(not (set(needed) & SPLIT), "%s NEEDs no split lib" % entry,
                      "NEEDs=%s" % ",".join(needed))
                sha = hashlib.sha256(data).hexdigest()
                check(sha == PIN_SHA256[abi], "%s sha256 pinned (== G3 mpv AAR)" % entry, sha)
        dovi = "jni/%s/libffmpegDoviJNI.so" % abi
        check(dovi not in names, "libffmpegDoviJNI.so absent (fork has none; gate is conditional)")

    print("VERIFY-FFMPEG-AAR: %s (%d failures)" % ("PASS" if not FAILURES else "FAIL", len(FAILURES)))
    sys.exit(1 if FAILURES else 0)


if __name__ == "__main__":
    main()
