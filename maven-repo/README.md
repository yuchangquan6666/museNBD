# maven-repo/ — fork media3 published artifacts (NBD route B)

Local Maven repository holding 6 FongMi/media modules as
`androidx.media3:media3-*:1.11.0`, consumed by the host build as normal
Maven coordinates. The host declares this directory as its FIRST
repository in `settings.gradle`, so these 6 fork artifacts win over
Google Maven stock of the same GAV; anything not present here falls
through to `google()` / `mavenCentral()`.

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

## Published modules (6)

| artifact | AAR size | classes | notes |
|---|---|---|---|
| media3-common 1.11.0 | 669,910 B | 393 (390 + 3 injected) | R.txt empty (no res) |
| media3-container 1.11.0 | 67,910 B | 43 | R.txt empty; fork-only field `NalUnitUtil$PpsData.numRefIdxL0DefaultActiveMinus1` |
| media3-datasource 1.11.0 | 182,361 B | 112 | incl. `IsoDataSource` / `IsoDataReader` / `SmbDataSource`; new transitive dep smbj 0.14.0 |
| media3-extractor 1.11.0 | 1,099,488 B | 569 | incl. `extractor/iso/` |
| media3-ui 1.11.0 | 370,891 B | 98 (96 + 2 injected) | R.txt 493 lines; the R-sensitive module (55-string fix) |
| media3-ui-danmaku 1.11.0 | 116,695 B | 58 | R.txt empty (no res/); no stock equivalent (Google Maven 404) |

Each `1.11.0/` directory holds the AAR + POM + Gradle Module Metadata
(`.module`) + sources jar + md5/sha1/sha256/sha512 sidecars, as produced
by the fork's own publish plugin. Total repo size ≈ 4.8 MB.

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

## Re-publishing

Re-run the CI job with `publish_media3=true` (workflow_dispatch on
`build-mpv-runtime.yml`, ref `g8b/mpv-module`) only when the fork SHA
is re-pinned. It commits the fresh `maven-repo/` back to the branch.
After re-publishing, the 5-class injection above must be RE-APPLIED
to the fresh AARs (the publish overwrites them) before any rewire
commit — the injection is not part of the publish job.
