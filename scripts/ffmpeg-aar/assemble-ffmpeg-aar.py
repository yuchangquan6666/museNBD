#!/usr/bin/env python3
"""Assemble lib-decoder-ffmpeg-release.aar (diag, G4-ffmpeg).

Mirrors G3's hand-packed AAR layout: text-XML AndroidManifest, classes.jar,
proguard.txt, empty R.txt, jni/<abi>/*.so STORED, everything else DEFLATED.
"""
import argparse
import os
import zipfile

ABIS = ["arm64-v8a", "armeabi-v7a"]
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

MANIFEST = (
    '<?xml version="1.0" encoding="utf-8"?>\n'
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android"'
    ' package="androidx.media3.decoder.ffmpeg">\n'
    '    <uses-sdk android:minSdkVersion="23" />\n'
    '</manifest>\n'
)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--classes-root", required=True)
    ap.add_argument("--fork-main", required=True)
    ap.add_argument("--fork-module", required=True)
    ap.add_argument("--unified", required=True)
    ap.add_argument("--jni", required=True)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()

    # classes.jar: only the ffmpeg classes (+ their inner classes),
    # never R classes (this module has no res/ so none should exist).
    class_files = []
    for dirpath, _dirs, files in os.walk(args.classes_root):
        for f in files:
            if f.endswith(".class"):
                full = os.path.join(dirpath, f)
                rel = os.path.relpath(full, args.classes_root).replace(os.sep, "/")
                class_files.append((rel, full))
    class_files.sort()
    rels = [r for r, _ in class_files]
    for expected in EXPECTED_CLASSES:
        assert expected in rels, "missing compiled class: %s" % expected
    bad_r = [r for r in rels if "/R" in r or r.endswith("/R.class")]
    assert not bad_r, "unexpected R classes in output: %s" % bad_r
    print("classes.jar: %d .class files" % len(class_files))
    for r, _ in class_files:
        print("  " + r)

    classes_jar = os.path.join(os.path.dirname(args.out), "ffmpeg-classes.jar")
    with zipfile.ZipFile(classes_jar, "w", zipfile.ZIP_DEFLATED) as z:
        for rel, full in class_files:
            z.write(full, rel)

    with open(os.path.join(args.fork_module, "proguard-rules.txt"), "rb") as f:
        proguard = f.read()
    assert proguard.strip(), "proguard-rules.txt empty"
    license_files = {}
    for name in ("LICENSE.libplacebo", "NOTICE.libplacebo"):
        p = os.path.join(args.fork_main, "resources", "META-INF", name)
        with open(p, "rb") as f:
            license_files["META-INF/" + name] = f.read()

    with zipfile.ZipFile(args.out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("AndroidManifest.xml", MANIFEST)
        z.write(classes_jar, "classes.jar")
        z.writestr("proguard.txt", proguard)
        z.writestr("R.txt", b"")
        for arc, data in sorted(license_files.items()):
            z.writestr(arc, data)
        for abi in ABIS:
            for name, src in (
                ("libffmpegJNI.so", os.path.join(args.jni, "libffmpegJNI-%s.so" % abi)),
                ("libffmpeg.so", os.path.join(args.unified, abi, "libffmpeg.so")),
            ):
                with open(src, "rb") as f:
                    data = f.read()
                assert len(data) > 0, "empty %s" % src
                z.writestr(
                    zipfile.ZipInfo("jni/%s/%s" % (abi, name)),
                    data,
                    compress_type=zipfile.ZIP_STORED,
                )
    print("wrote %s" % args.out)


if __name__ == "__main__":
    main()
