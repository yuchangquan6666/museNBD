#!/usr/bin/env bash
# diag(g4-ffmpeg): build lib-decoder-ffmpeg-release.aar from FongMi/media
#   branch release-1.11.0-fongmi @ 3c2cbe8ac742c2fe15eff52f03eeb3b1b648848d
# DIAGNOSTIC ONLY - DO NOT MERGE. Builds ONE AAR, touches no app code,
# runs no app CI. NDK is pinned to 27.3.13750724 (runner preinstalled
# default); any other NDK version fails this script.
#
# Layout of the produced AAR (per ABI arm64-v8a + armeabi-v7a):
#   jni/<abi>/libffmpegJNI.so  - JNI built here with the pinned NDK clang,
#                                linked against the UNIFIED libffmpeg.so
#                                (NOT the fork's split libav*/libsw* libs)
#   jni/<abi>/libffmpeg.so     - unified lib, byte-identical to the one in
#                                G3's lib-mpvplayer-release.aar (sha256 pinned)
#   classes.jar                - the 9 decoder_ffmpeg Java classes, compiled
#                                by the fork's own Gradle
#   AndroidManifest.xml (text XML, package androidx.media3.decoder.ffmpeg,
#   minSdk 23), proguard.txt (fork proguard-rules.txt), R.txt (empty),
#   META-INF/LICENSE.libplacebo + NOTICE.libplacebo (fork resources)
# Deliberately NOT included: split libav*/libsw* libs (the gate forbids
# them as AAR entries), libc++_shared.so (the mpv AAR already ships the
# same file; the gate does not require it in this AAR), libffmpegDoviJNI.so
# (does not exist in the fork).
set -euo pipefail

FORK_BRANCH="release-1.11.0-fongmi"
FORK_SHA="3c2cbe8ac742c2fe15eff52f03eeb3b1b648848d"
NDK_PIN="27.3.13750724"
SHA256_FFMPEG_ARM64="c5c8e6b32d07cabb5859912c7e9f2b92ea4d3cb5559c225ab04c2f3946190835"
SHA256_FFMPEG_ARMV7="3bb69c0fa9c2a75d371476d653f8020f554822e73c0cce6f8853047b2dbb61b1"

ROOT="$(pwd)"
OUT="$ROOT/out-ffmpeg-aar"
FORK_DIR="$ROOT/fork-media"
UNIFIED="$ROOT/scripts/ffmpeg-aar/unified-libffmpeg"

echo "=== [0/5] environment ==="
echo "ROOT=$ROOT"
java -version 2>&1
python3 --version
readelf --version | head -n 1
echo "ANDROID_HOME=${ANDROID_HOME:-<unset>}"
if [ -z "${ANDROID_HOME:-}" ]; then echo "FATAL: ANDROID_HOME unset"; exit 1; fi
echo "--- preinstalled NDKs:"; ls "$ANDROID_HOME/ndk/" || echo "(no ndk dir)"
NDK_DIR="$ANDROID_HOME/ndk/$NDK_PIN"
if [ ! -d "$NDK_DIR" ]; then echo "FATAL: pinned NDK $NDK_PIN not present at $NDK_DIR"; exit 1; fi
NDK_REV="$(grep '^Pkg.Revision' "$NDK_DIR/source.properties" | sed 's/.*= *//')"
echo "NDK_DIR=$NDK_DIR Pkg.Revision=$NDK_REV"
if [ "$NDK_REV" != "$NDK_PIN" ]; then echo "FATAL: NDK revision $NDK_REV != pinned $NDK_PIN"; exit 1; fi
export ANDROID_NDK_HOME="$NDK_DIR"
echo "ANDROID_NDK_HOME=$ANDROID_NDK_HOME (pinned, OK)"
mkdir -p "$OUT"

echo "=== [1/5] fork source (branch $FORK_BRANCH, SHA $FORK_SHA) ==="
if [ ! -d "$FORK_DIR" ]; then
  git clone --depth 1 --branch "$FORK_BRANCH" https://github.com/FongMi/media.git "$FORK_DIR"
fi
FORK_HEAD="$(git -C "$FORK_DIR" rev-parse HEAD)"
echo "fork HEAD=$FORK_HEAD"
if [ "$FORK_HEAD" != "$FORK_SHA" ]; then echo "FATAL: fork HEAD $FORK_HEAD != pinned $FORK_SHA"; exit 1; fi
FF="$FORK_DIR/libraries/decoder_ffmpeg/src/main"
for f in "$FF/java/androidx/media3/decoder/ffmpeg/FfmpegLibrary.java" \
         "$FF/jni/CMakeLists.txt" "$FF/jni/ffmain.cc" "$FF/jni/ffvideo_libav.c" \
         "$FF/ffmpeg/include/libavcodec/avcodec.h" \
         "$FF/renderer-sdk/arm64-v8a/lib/libplacebo.a" \
         "$FF/renderer-sdk/armeabi-v7a/lib/libplacebo.a"; do
  [ -f "$f" ] || { echo "FATAL: missing fork file $f"; exit 1; }
done
echo "fork files in place"

echo "=== [2/5] unified libffmpeg.so (sha256 pinned, ex G3 mpv AAR) ==="
echo "$SHA256_FFMPEG_ARM64  $UNIFIED/arm64-v8a/libffmpeg.so" | sha256sum -c -
echo "$SHA256_FFMPEG_ARMV7  $UNIFIED/armeabi-v7a/libffmpeg.so" | sha256sum -c -
ls -l "$UNIFIED/arm64-v8a/libffmpeg.so" "$UNIFIED/armeabi-v7a/libffmpeg.so"

echo "=== [3/5] JNI build with pinned NDK clang (API 23, both ABIs) ==="
TC="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin"
JNI_SRCS="ffmain.cc ffcommon.cc ffaudio.cc ffvideo.cc ffvideo_frame.cc ffvideo_gles.cc ffvideo_libav.c ffvideo_placebo.cc"
for ABI in arm64-v8a armeabi-v7a; do
  case "$ABI" in
    arm64-v8a)   TRIPLE="aarch64-linux-android23" ; EXTRA_LINK="-Wl,-Bsymbolic" ;;
    armeabi-v7a) TRIPLE="armv7a-linux-androideabi23" ; EXTRA_LINK="" ;;
  esac
  echo "--- ABI $ABI (triple $TRIPLE)"
  OBJDIR="$OUT/obj-$ABI"; mkdir -p "$OBJDIR"
  for SRC in $JNI_SRCS; do
    case "$SRC" in
      *.cc) CC="$TC/${TRIPLE}-clang++"; STD="-std=c++17" ;;
      *.c)  CC="$TC/${TRIPLE}-clang";    STD="" ;;
    esac
    # shellcheck disable=SC2086
    "$CC" $STD -O3 -DNDEBUG -fPIC -Wall -Wextra -pthread -DPL_STATIC \
      -I"$FF/ffmpeg/include" -I"$FF/renderer-sdk/$ABI/include" \
      -c "$FF/jni/$SRC" -o "$OBJDIR/${SRC%.*}.o"
  done
  # Link against the UNIFIED libffmpeg.so (given by file path, so DT_NEEDED
  # records its SONAME libffmpeg.so), plus static libplacebo.
  # shellcheck disable=SC2086
  "$TC/${TRIPLE}-clang++" -shared -Wl,-soname,libffmpegJNI.so \
    -o "$OUT/libffmpegJNI-$ABI.so" "$OBJDIR"/*.o \
    "$UNIFIED/$ABI/libffmpeg.so" "$FF/renderer-sdk/$ABI/lib/libplacebo.a" \
    -landroid -lEGL -lGLESv3 -ldl -lm -llog -pthread \
    -Wl,--exclude-libs,libplacebo.a $EXTRA_LINK
  echo "--- readelf -d $ABI/libffmpegJNI.so NEEDED:"
  readelf -d "$OUT/libffmpegJNI-$ABI.so" | grep -E 'NEEDED|SONAME' || true
  # Proof link: libplacebo.a needs float/double std::from_chars, which
  # NDK 27's libc++ (LLVM 18) lacks (added in LLVM 19 / NDK 28+), so the
  # normal link runs WITHOUT --no-undefined and leaves exactly those two
  # symbols undefined until runtime, where they resolve from the APK's
  # libc++_shared.so (mpv AAR copy, nm-verified to export both, both ABIs).
  # The proof link re-links the same objects WITH --no-undefined, adding
  # only the runner-preinstalled NDK 29 libc++_shared.so as an explicit
  # input (link-time resolution oracle, NOT a toolchain switch: the
  # compile still uses NDK 27 clang/headers). Shared-lib inputs contribute
  # no code to the output, so the two links must be byte-identical; cmp
  # proves the extra input changed nothing, and --no-undefined passing
  # proves every undefined symbol resolves from the real library set
  # (unified libffmpeg.so + NDK 27 sysroot stubs + NDK 29 libc++).
  # (run-3/run-4 lesson: NDK sysroot stub paths are not enumerable
  # reliably, so enumerating providers in Python was abandoned in favour
  # of letting the linker itself be the oracle.)
  case "$ABI" in
    arm64-v8a)   PROOF_TRIPLE="aarch64-linux-android" ;;
    armeabi-v7a) PROOF_TRIPLE="arm-linux-androideabi" ;;
  esac
  NDK29_CXX="$(find "$ANDROID_HOME/ndk/29.0.14206865" -name 'libc++_shared.so' \
    -path "*${PROOF_TRIPLE}*" | head -n 1)"
  [ -n "$NDK29_CXX" ] || { echo "FATAL: NDK29 libc++_shared.so not found"; exit 1; }
  echo "proof libc++_shared.so: $NDK29_CXX"
  # shellcheck disable=SC2086
  "$TC/${TRIPLE}-clang++" -shared -Wl,-soname,libffmpegJNI.so \
    -o "$OUT/libffmpegJNI-$ABI-proof.so" "$OBJDIR"/*.o "$NDK29_CXX" \
    "$UNIFIED/$ABI/libffmpeg.so" "$FF/renderer-sdk/$ABI/lib/libplacebo.a" \
    -landroid -lEGL -lGLESv3 -ldl -lm -llog -pthread \
    -Wl,--exclude-libs,libplacebo.a -Wl,--no-undefined $EXTRA_LINK
  # NOTE: cmp is informational only — the proof link may reorder
  # DT_NEEDED (first diff observed run-5 at byte 5989). The gate is the
  # semantic comparison below.
  if cmp -s "$OUT/libffmpegJNI-$ABI.so" "$OUT/libffmpegJNI-$ABI-proof.so"; then
    echo "proof link: byte-identical to normal link"
  else
    echo "proof link: bytes differ (expected: DT_NEEDED order); running semantic comparison"
  fi
  python3 scripts/ffmpeg-aar/compare-so.py \
    "$OUT/libffmpegJNI-$ABI.so" "$OUT/libffmpegJNI-$ABI-proof.so"
  rm -f "$OUT/libffmpegJNI-$ABI-proof.so"
  ls -l "$OUT/libffmpegJNI-$ABI.so"
done

echo "=== [4/5] Java build via fork Gradle (:lib-decoder-ffmpeg) ==="
cd "$FORK_DIR"
chmod +x gradlew
./gradlew :lib-decoder-ffmpeg:compileReleaseJavaWithJavac --no-daemon --console=plain --stacktrace
# media3 redirects module build dirs under <root>/buildout (not
# libraries/decoder_ffmpeg/build), so search the whole fork tree.
CLASS_FILE="$(find . -name 'FfmpegLibrary.class' -not -path '*/test/*' | head -n 1)"
# find ran under $FORK_DIR, but step [5/5] runs under $ROOT: absolutize.
CLASS_FILE="$FORK_DIR/${CLASS_FILE#./}"
[ -n "$CLASS_FILE" ] || { echo "FATAL: FfmpegLibrary.class not found under $FORK_DIR"; ls; exit 1; }
echo "CLASS_FILE=$CLASS_FILE"
CLASSES_ROOT="$(dirname "$CLASS_FILE" | sed 's|/androidx/media3/decoder/ffmpeg$||')"
echo "CLASSES_ROOT=$CLASSES_ROOT"
echo "--- compiled classes:"
(cd "$CLASSES_ROOT" && find . -name '*.class' | sort)
cd "$ROOT"

echo "=== [5/5] assemble AAR + verify ==="
python3 scripts/ffmpeg-aar/assemble-ffmpeg-aar.py \
  --classes-root "$CLASSES_ROOT" \
  --fork-main "$FF" \
  --fork-module "$FORK_DIR/libraries/decoder_ffmpeg" \
  --unified "$UNIFIED" \
  --jni "$OUT" \
  --out "$OUT/lib-decoder-ffmpeg-release.aar"
python3 scripts/ffmpeg-aar/verify-ffmpeg-aar.py "$OUT/lib-decoder-ffmpeg-release.aar"
echo "--- AAR listing:"
unzip -l "$OUT/lib-decoder-ffmpeg-release.aar"
sha256sum "$OUT/lib-decoder-ffmpeg-release.aar"
ls -l "$OUT/lib-decoder-ffmpeg-release.aar"
echo "BUILD-FFMPEG-AAR: OK"
