# maven-repo/ — fork media3 published artifacts (NBD route B) + Muse effect

Local Maven repository holding 6 FongMi/media modules as
`androidx.media3:media3-*:1.11.0`, consumed by the host build as normal
Maven coordinates. The host declares this directory as its FIRST
repository in `settings.gradle`, so these 6 fork artifacts win over
Google Maven stock of the same GAV; anything not present here falls
through to `google()` / `mavenCentral()`.

7th module (NBD 5.8.16, NOT fork): `com.muse.media3:media3-effect-muse:1.11.0`
— the self-written effect module (stock media3-effect 1.11.0 base +
the `setOutputSurfaceSizeAdjustmentEnabled` flag the fork exoplayer
AAR reflectively requires). See `BUILD_5816.md` in
`~/workspace/apkwork/nbd_merge/work/scratch/5816/work/` and the
`media3-effect-muse` row in the table below. It is published by the
local Gradle project in that same work directory
(`effect-muse/`, `:lib-effect:publishReleasePublicationToMavenRepository`),
NOT by the fork CI job.

## Publish source (pinned)

- Repository: FongMi/media, branch `release-1.11.0-fongmi`
- SHA: `3c2cbe8ac742c2fe15eff52f03eeb3b1b648848d`
  ("Preserve TTML layout, spacing, and proportional regions", 2026-08-12)
- Published by: CI job `publish-media3-fork` in
  `.github/workflows/build-mpv-runtime.yml` (gated by the
  `publish_media3` workflow_dispatch input; a standalone workflow file
  cannot be dispatched from a non-default branch — GitHub 404s it)
- Publish run that produced this directory: **44628603226**
  (commit `1555721`, after 3 failed runs: 44626621402 `yes` SIGPIPE in
  the SDK step, 44627015267 smbj allowlist, 44628314679 patch-script
  `$RUNNER_TEMP` quoting bug — all fixed in the workflow)
- Publish mechanism: fork `media3.publish.gradle.kts`,
  `publishReleasePublicationToMavenRepository -PmavenRepo=<dir>`
  (task name + property verified against the fork source at @3c2cbe8).
  The fork must be built standalone (`gradle.parent == null`), so the
  job clones it to `$RUNNER_TEMP` and publishes from there.
- One patch is applied to the throwaway CI clone only (never to the
  published AAR bytecode or POM dependency versions): the fork's
  `aarTypeWorkaround.kt` JAR/AAR allowlist is missing three plain-JAR
  deps, so `smbj`, `juniversalchardet` and `brotli:dec` are added to
  its `jarOnlyDependencies` before publishing. Without it,
  `:lib-datasource:generatePomFileForReleasePublication` fails with
  "com.hierynomus:smbj is not on the JAR or AAR list".
  The fork sources in this repo (`media3-fork/`, deleted by route B)
  were never modified.

## Published modules (7: 6 fork + 1 Muse)

| artifact | AAR size | classes | notes |
|---|---|---|---|
| media3-common 1.11.0 | 669,790 B | 393 (390 + 3 injected) | R.txt empty (no res); +2 whole-class transplants (see § method-gap repair) |
| media3-container 1.11.0 | 67,910 B | 43 | R.txt empty; fork-only field `NalUnitUtil$PpsData.numRefIdxL0DefaultActiveMinus1` |
| media3-datasource 1.11.0 | 182,361 B | 112 | incl. `IsoDataSource` / `IsoDataReader` / `SmbDataSource`; new transitive dep smbj 0.14.0 |
| media3-extractor 1.11.0 | 1,098,408 B | 569 | incl. `extractor/iso/`; +2 whole-class transplants |
| media3-ui 1.11.0 | 371,176 B | 98 (96 + 2 injected) | R.txt 493 lines; the R-sensitive module (55-string fix); +5 whole-class + 16 member transplants |
| media3-ui-danmaku 1.11.0 | 116,695 B | 58 | R.txt empty (no res/); no stock equivalent (Google Maven 404) |
| media3-effect-muse 1.11.0 (`com.muse.media3`) | 401,322 B | 238 | **Muse self-written, NOT fork** (5.8.16): stock effect 1.11.0 base, class list +0/−0 vs stock; adds `DefaultVideoFrameProcessor$Factory$Builder.setOutputSurfaceSizeAdjustmentEnabled(boolean)` (default `true`) + plumbing to `FinalShaderProgramWrapper`; no `annotations.zip` (lint-gradle unfetchable, see BUILD_5816.md); POM: compile common 1.11.0 + kotlin-stdlib 2.2.10, runtime concurrent-futures 1.2.0 + datasource 1.11.0 + coroutines-guava 1.9.0, no annotation entry (host provides it) |

AAR sizes above are post-transplant (common/extractor/ui changed by
the method-gap repair; class counts unchanged — transplants replace
or extend existing classes, they add none).

Each `1.11.0/` directory holds the AAR + POM + Gradle Module Metadata
(`.module`) + sources jar + md5/sha1/sha256/sha512 sidecars, as produced
by the fork's own publish plugin. Total repo size ≈ 5.5 MB (6 fork
modules ≈ 4.8 MB + Muse effect ≈ 0.7 MB).

POM dependency versions actually published (read from the POMs):
common — guava 33.3.1-android (compile), annotation-experimental 1.3.1
(compile, aar), annotation 1.6.0 (runtime); container — common (compile),
annotation 1.6.0 (runtime); datasource — common + database (compile),
annotation 1.6.0 (runtime), exifinterface 1.3.6 (runtime, aar),
smbj 0.14.0 (runtime); extractor — common + container (compile),
annotation 1.6.0 (runtime), juniversalchardet 1.0.3 (runtime),
decoder (runtime, aar); ui — common + ui-danmaku (compile),
kotlin-stdlib 2.2.10 (compile), annotation 1.6.0 (runtime),
recyclerview 1.3.0 (runtime, aar); ui-danmaku — common + datasource
(compile), okhttp 4.12.0 (compile), kotlin-stdlib 2.2.10 (compile),
datasource-okhttp (runtime, aar), brotli-dec 0.1.2 (runtime),
annotation 1.6.0 (runtime). Host resolution: annotation → 1.11.0
(highest), guava → 33.7.2-android (highest), okhttp → 5.5.0 (host
`force`); no new force/strictly pins were added for the fork versions.

## Byte injection (5 classes, old fork AARs → published AARs)

The 5 classes below exist only in the old fork AARs, not in
FongMi/media @3c2cbe8 source, but the host really calls them
(DOWNGRADE_BLOCKER_20261120.md §1–§2). They were copied byte-for-byte
from the old AARs into the published AARs' `classes.jar` BEFORE the
rewire commit, and the AAR checksum sidecars + `.module` size/hash
entries were recomputed to match (verified: all sidecars and both
`.module` aar entries match the new files).

Source AARs (route-A removal backup):
`work/scratch/fork-aars-removed/lib-media3-fork-{common,ui}-release.aar`
(md5 common 32868a14…, ui 2121bae7…).

| class | into | class md5 | R refs | 0x7f consts | inner classes |
|---|---|---|---|---|---|
| `androidx.media3.common.VideoTransform` | media3-common | 4b3b1af40efd5ccc28ede4aa3d704af4 | 0 | 0 | none |
| `androidx.media3.common.util.LocalClearKeyLicense` | media3-common | 368c4f92b5840ff5245d16373568afe6 | 0 | 0 | none |
| `androidx.media3.common.util.TrackSelectionUtil` | media3-common | ec1df6a414a11b8d1e524f0545fdc302 | 0 | 0 | none |
| `androidx.media3.ui.libass.LibassPlayerViewController` | media3-ui | 9b39049b1be3d0cf5d18e5b5db554e18 | 0 | 0 | none |
| `androidx.media3.ui.danmaku.DanmakuPlayerViewController` | media3-ui | 30c42d9f6a5e0646192049e4ef2621c0 | 0 | 0 | none |

Dependency closure of the 5 classes (javap constant pools, re-verified
after injection): all referenced media3 classes are inside the route-B
graph — published common / ui / ui-danmaku, or the kept old fork
exoplayer AAR (`exoplayer.libass.LibassPlaybackSession`,
`LibassSubtitleController`). No new baked-R risk: 0 R references in
all 5 classes. `exoplayer.trackselection.TrackSelectionUtil` is a
different FQN and does not collide.

## NOT published (deliberate, route B downgrade)

- **exoplayer**: the host keeps eating the old fork exoplayer AAR from
  `app/libs/` (`lib-media3-fork-exoplayer-release.aar`, md5
  e6f2aa8b7cf2dd716f37c7e78b0ada13). 18 host-used classes exist only in
  that AAR, not in @3c2cbe8 source — publishing exoplayer from @3c2cbe8
  would fail host compilation. Consequence, stated plainly: the
  `DownloadNotificationHelper` 7 dummy-id strings stay on the old
  fileTree path (see BUILD_NBD_TRACKNAME.md, DNH 7-item list); only the
  other 48 of the 55 strings are fixed by this repo.
- **effect**: banned (A8 namespace clash); host uses stock effect +
  5 app-source classes.
- **database / decoder / session / dash / hls / rtsp / datasource-okhttp**:
  stock 1.11.0 from Google Maven. datasource-okhttp was verified
  fork-identical at method/field level (fork source vs stock AAR javap);
  hls/rtsp fork-only classes (`HlsAdsParser`, `RtpMp2tReader`) have 0
  references in the published sources and the host, so stock stands.
- **decoder-ffmpeg / mpvplayer / hook / tvbus**: `files()` AARs in
  `app/libs/`, untouched.

## Method-gap repair (9 whole-class + 16 member transplants, 2026-11-20)

Host CI runs 44630427005 / 44631917947 failed with 96 javac errors
(17 distinct missing symbols + 2 NOT-OVERRIDE errors) — the old fork
AARs were built from a fork state NEWER than @3c2cbe8, with fork-only
API additions the published @3c2cbe8 classes lack. Audit
(`/tmp/method_gap.txt`, script `/tmp/method_gap_audit.py`): 61
old-only members in shared classes. Repair = same kind of operation
as the 5-class injection above (restore old-AAR-only fork API into
the published AARs); publish set (6 modules @3c2cbe8) and host
references unchanged.

Tool: `~/workspace/apkwork/nbd_crash_track/work/scratch/transplant/`
(`Transplant.java`, ASM 9.9 tree API; `spec.json`;
`transplant_run.py` driver — re-zips AARs, recomputes sidecars and
`.module` entries, verifies every step and fails loudly on any
mismatch). Proof before transplanting, per class/method:
- constant-pool scan: inlined 0x7f constants = 0 for every
  whole-class transplant and every transplanted method (new published
  classes also have 0 — library R fields are non-final, so Maven AARs
  are R-safe; only the old AARs carry baked consts, and only in
  PlayerView (17) / PlayerSeekView (10), which is why those two are
  method-transplanted, not whole-class);
- constant-pool class-closure scan: every class referenced by a
  transplanted class resolves inside the route-B graph (published
  modules + kept old exoplayer AAR + mpvplayer AAR + stock modules +
  framework) — the only "unresolved" refs are array types (`[I`,
  `[B`, `[L...;`), always VM-resolvable;
- new `PlayerView$1` is an empty class (no members), so overwriting it
  with the old AnimatorListener breaks nothing in the new code;
- the 2 NOT-OVERRIDE errors (`onDiscMenuStateChanged` at
  PlayerManager:1453, PlaybackActivity:421) are fixed by the
  `Player$Listener` whole-class transplant (default method restored).

Whole-class transplants (old bytes replace new bytes in `classes.jar`):

| class | into | old size | new size |
|---|---|---|---|
| `androidx.media3.common.Player` | media3-common | 14,314 B | 14,083 B |
| `androidx.media3.common.Player$Listener` | media3-common | 4,461 B | 6,981 B |
| `androidx.media3.extractor.DefaultExtractorsFactory` | media3-extractor | 14,405 B | 14,838 B |
| `androidx.media3.extractor.mkv.MatroskaExtractor` | media3-extractor | 46,793 B | 50,826 B |
| `androidx.media3.ui.CanvasSubtitleOutput` | media3-ui | 7,520 B | 8,917 B |
| `androidx.media3.ui.SubtitlePainter` | media3-ui | 12,229 B | 13,607 B |
| `androidx.media3.ui.SubtitleView` | media3-ui | 9,777 B | 11,096 B |
| `androidx.media3.ui.SubtitleView$Output` | media3-ui | 598 B | 663 B |
| `androidx.media3.ui.PlayerView$1` | media3-ui | 1,315 B | 216 B |

Member transplants (fields/methods copied from old into new class):
- `PlayerView`: fields `videoTransform`, `videoTransformAnimator`,
  `discMenuController`, `backendPlayer`, `videoAspectRatioOverride`;
  methods `getVideoTransform`, `setVideoTransform`,
  `animateVideoTransform`, `finishVideoTransformAnimation`,
  `getVideoBounds`, `getVideoAspectRatioOverride`,
  `setVideoAspectRatioOverride`, `setBackendPlayer`,
  `dispatchDiscMenuTouchEvent`, `setDiscMenuController`,
  `applyVideoTransform`, `lambda$animateVideoTransform$1`,
  `access$100`, `access$102`, `access$202` (5.8.14: `PlayerView$1` calls
  `access$202` when the transform animation ends -- it was missing from
  the 5.8.13 merge and crashed with NoSuchMethodError; see below).
- `PlayerSeekView`: field `durationSupplier`, method
  `setDurationSupplier`.

Verification after transplant (all in the driver output):
- merged jars: class counts unchanged (common 393, extractor 569,
  ui 98); every whole-class entry byte-identical to the old AAR;
  every merged member present per javap; merged PlayerView /
  PlayerSeekView inlined 0x7f consts = 0;
- ASM `CheckClassAdapter` over all 3 merged jars: 393 + 569 + 98
  classes, bad = 0 (frames valid);
- all 17 distinct run-2 missing symbols + `onDiscMenuStateChanged` +
  `setMatroskaExtractorFlagsForHttpSources` present in the merged
  AARs (javap);
- the remaining old-only members (`lambda$onImageAvailable$2` and the
  other synthetic `access$*` methods except `access$202`) have zero host
  references — they are compiler-generated, callable only from within
  their own class, and no transplanted method calls them. (`access$202`
  is the exception that proves the rule: `PlayerView$1.onAnimationEnd`
  DOES call it, which is why 5.8.13 crashed and 5.8.14 transplants it.
  The claim "zero references" is now checked mechanically, not by
  inspection: `scripts/transplant_ref_check.py --jar <merged jars>
  --android-jar <compileSdk android.jar>` resolves every method/field
  reference in the merged jars, including references made BY transplanted
  classes themselves. Calibration: the 5.8.13 merged ui jar FAILs with
  exactly 1 (`PlayerView$1 -> PlayerView.access$202`); the 5.8.14 merged
  jar PASSes with 0. The same script in `--apk` mode checks a finished
  APK's dex files the same way.)
- post-transplant AARs: common 669,790 B sha256 `c5311e47…`,
  extractor 1,098,408 B sha256 `b492bd04…`, ui 371,195 B sha256
  `6e3a8c9e…` (5.8.14; was 371,176 B / `bc70f9a9…` in 5.8.13);
  all sidecars and both `.module` aar entries verified matching.

## Re-publishing

Re-run the CI job with `publish_media3=true` (workflow_dispatch on
`build-mpv-runtime.yml`, ref `g8b/mpv-module`) only when the fork SHA
is re-pinned. It commits the fresh `maven-repo/` back to the branch.
After re-publishing, the 5-class injection above **and** the
method-gap repair in this section must be RE-APPLIED to the fresh
AARs (the publish overwrites them) before any rewire commit — neither
is part of the publish job. Re-apply with
`scratch/transplant/transplant_run.py` (the 5-class injection needs
its own re-run first, same as before).
