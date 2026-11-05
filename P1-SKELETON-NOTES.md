# museNBD P1 骨架说明（分支 p1-skeleton，绝不改 main）

基底：main HEAD `657e9d2`。本分支只做 P1 骨架，不碰 mpv 编译门。
主线文档 `REFACTOR_PLAN.md` 与 `PROGRESS.md` 未动（由协调员在 main 上维护）。

## 1. 用户已定的六项落点（2026-11-05 10:46，照单执行）

| # | 决定 | 落点证据 |
|---|------|---------|
| 1 | AAR 路线＝向上游作者要 mpv／ffmpeg 的 AAR（保真）；不等 AAR 时先做非 mpv 骨架；不走 Maven stock media3 | 见 §4 AAR 门清单；`app/build.gradle` 依赖处与 `AbiApkPackaging` 均只有 GATE 注释，**未加任何 media3 依赖、未造空壳 AAR** |
| 2 | 签名＝新建独立 key，不复用 MuseBD 的 testkey | 见 §3；本分支**未生成任何 key、未提交任何 keystore／口令**；key 生成是用户动作，命令见 §3 |
| 3 | vc 起点＝1 | `app/build.gradle`：`versionCode 1` |
| 4 | 运行时分叉＝单体（与 MuseBD 一致）；拆六档 runtime 的事 P2 再议，P1 不做 | 主工程 `settings.gradle` 仍只含 `:app :catvod :chaquo :nodejs :quickjs :thunder`；独立 runtime 构建器 `runtime/` 未动（其分包逻辑、包名、版本参数均保持原样，见 §5 未决） |
| 5 | Python＝3.11（与 MuseBD 一致；上游的 3.10 不跟） | 见 §2；Chaquopy 插件版本不变（`gradle/libs.versions.toml` 的 `python = "17.2.0"` 是**插件版本**，不是解释器版本，勿混淆） |
| 6 | P1 出口口径：包名 `com.muse.android.NBD`、版号 `1.0.0.0`／vc1、新 key | `app/build.gradle`：`namespace = 'com.muse.android.NBD'`、`applicationId "com.muse.android.NBD"`、`versionName "1.0.0.0"` |

## 2. Python 3.11 改了哪里（配置，不是注释）

- `chaquo/runtime/build.gradle`：`chaquopy { defaultConfig { version = "3.11" } }`（唯一真正的解释器版本配置处）。
- `buildSrc/.../AbiApkPackaging.groovy`：`PYTHON_LIBRARIES` 中 `libpython3.10.so` → `libpython3.11.so`。
- `buildSrc/.../PreparePythonAarTask.groovy`：3 处 `libpython3.10.so` → `libpython3.11.so`（临时文件名、AAR 条目名、patchelf `--set-soname`）。
- `scripts/runtime_catalog.py`：python 模块的 `.so` 清单中 `libpython3.10.so` → `libpython3.11.so`。
- 依据：Chaquopy 17.x 支持 3.11，且 3.11 仍支持 `armeabi-v7a`（3.12 起仅 64 位），故双 ABI（`arm64-v8a`／`armeabi-v7a`）配置无需改动。
- **未决／诚实边界**：3.11 的原生输入（`chaquo/runtime` 的 wheels／native-bundles，源自 `FongMi/python-android` v1.1.0 的 3.10 时代同步物）尚未重新同步；配置改到 3.11 不等于 python runtime 打包已能成功，须跑 `scripts/sync_python_runtime.py` 重新同步 3.11 输入后才算闭合（见 §5）。另：Chaquopy 要求构建机 Python 大小版本与目标一致，runtime 子工程的 CI 须装 Python 3.11（主工程 `build-base` 工作流不涉及 runtime 子工程）。

## 3. 签名骨架（只配骨架，不生成 key）

`app/build.gradle` 原逻辑是配置期无条件读 `local.properties`（文件缺失即配置失败）且 debug／release 共用同一 release 签名配置。现改为：

- 读取顺序：Gradle 属性（`-P` 或 `~/.gradle/gradle.properties`，**不在仓库内**）＞ 环境变量 ＞ 旧 `local.properties`（git-ignored，仅作兼容回退，键名不变）。
  - 属性名：`museStoreFile`／`museKeyAlias`／`museStorePassword`／`museKeyPassword`；
  - 环境变量：`MUSE_STORE_FILE`／`MUSE_KEY_ALIAS`／`MUSE_STORE_PASSWORD`／`MUSE_KEY_PASSWORD`；
  - `museKeyPassword` 未单独给时回退到 `museStorePassword`（沿用上游“key 口令＝store 口令”的旧行为）。
- keystore 文件不存在时：`signingConfigs.release` 根本不创建，`buildTypes` 里 `findByName('release')` 为空即跳过——**缺 key 永不导致骨架配置失败**；此时 debug 走默认 debug key，release 为未签名状态（须用户供 key 后才可签名发布）。
- 路径语义：`museStoreFile` 若写相对路径，按 `app/` 目录解析；建议一律写绝对路径。

### 用户生成新 key 的命令（用户动作，主控转交；口令一律由用户自定，此处不写任何口令值）

```bash
# 1. 在仓库之外生成新 key（不要放进仓库、不要提交）：
keytool -genkeypair -v \
  -keystore /path/outside/repo/museNBD-release.keystore \
  -alias musenbd -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass <用户自定的store口令> -keypass <用户自定的key口令> \
  -dname "CN=museNBD, OU=museNBD, O=museNBD, C=CN"

# 2. 把路径与口令写进用户家目录的 Gradle 属性（~/.gradle/gradle.properties），不要写进仓库：
# museStoreFile=/path/outside/repo/museNBD-release.keystore
# museKeyAlias=musenbd
# museStorePassword=<用户自定的store口令>
# museKeyPassword=<用户自定的key口令>

# 3. 备份 keystore 与口令（丢了无法再签名同一包名升级）；CI 内仍用一次性 debug keystore，不用此 key。
```

## 4. AAR 门后项清单（全部是“门后项”，不是骨架失败）

| 门后项 | 预期位置／引用 | 现状 |
|---|---|---|
| `lib-mpvplayer-release.aar`（内含 `androidx.media3.mpvplayer.MpvLibrary` 与 `libmpv.so`／`libplayer.so`） | `app/libs/`（`app/build.gradle` 的 `fileTree(libs, *.aar)` 拾取；`AbiApkPackaging` 的 `verify* MpvNative` 校验；`chaquo/runtime` 的 `cxxAar` 输入；`runtime/` 的 mpv／python 模块输入） | 缺失（上游 git-ignored，`.gitignore` 的 `lib-*.aar`）。`App.java` 等 107 个文件 import `androidx.media3.*`，编译必先过此门 |
| `lib-decoder-ffmpeg-release.aar`（内含统一 `libffmpeg.so`） | `app/libs/`（`verify* MpvNative` 第二输入；`runtime/` 的 mpv 模块 `ffmpegAar` 输入） | 缺失；`VerifyMpvNativeTask` 会校验双 ABI 真实 ELF（`libmpv.so`／`libplayer.so` 须依赖同一 `libffmpeg.so`），空壳 AAR 过不了，故不造壳 |
| 结论 | — | 只要 AAR 未到，`assembleMobileDebug` 先在编译期以 `androidx.media3.* does not exist` 失败（CI 运行号 `41958316500` 实证）；即使编译通过，`verify*MobileDebugMpvNative`（`mergeNativeLibs` 前置）仍是第二道门。这是**产品输入缺口**，不是骨架配置错误；骨架验收以“除 AAR 门外无其它失败”为准 |

不走的路（已钉死）：Maven 补 stock `androidx.media3`——`MpvLibrary` 只在作者的 mpvplayer AAR 里，stock 包没有它；造空壳 AAR 蒙混——第二层 ELF 校验会拦。

## 5. 改动文件清单与“改了什么／没改什么”

改动（本分支提交内，`git diff main...p1-skeleton --stat` 可复核）：

- `app/build.gradle`：命名空间／applicationId／vc／versionName／EventBus 索引包／签名骨架／AAR GATE 注释。
- `settings.gradle`：`rootProject.name = "TV"` → `"museNBD"`（仅 Gradle 工程名，不改应用显示名）。
- `app/src`（main／mobile／leanback 三套源码树）：534 个 Java 文件整包迁移 `com.fongmi.android.tv.*` → `com.muse.android.NBD.*`（目录＋`package` 声明＋`import`＋布局自定义 View 全限定名＋`AndroidManifest.xml` 的 `Startup` 全限定名＋`proguard-rules.pro` 的 keep 规则＋`eventBusIndex` 参数）；73 个 XML 文件随之改动；改后核查：Java 包声明与目录 0 失配、旧包引用 0 残留（下述有意保留的两类线串除外）。
- `catvod/.../NodeRuntimeApi.java`：`SERVICE_CLASS` 字符串 `com.fongmi.android.tv.api.node.NodeService` → 新包（否则 Node 运行时绑定找不到宿主 Service；这是跨模块的真实引用，必须跟改）。
- Python 3.11 四处（见 §2）。
- `.github/workflows/build-base.yml`：仅头注释的 P0 身份说明改为 P1 骨架说明，构建步骤 mechanics 一字未动；触发条件未动（push main＋workflow_dispatch，本分支 CI 用 dispatch 跑）。

**有意没改的（及原因）**：

- 各库模块 Java 包名（`com.github.catvod.*`、`com.fongmi.quickjs.*`、`com.fongmi.nodejs.*`、`com.fongmi.chaquo.*`、`com.xunlei.*`、`com.tvbus.engine` 等）与 `buildSrc` 的 `com.fongmi.gradle.*`：它们是库／构建逻辑身份，部分还是 runtime 入口类名字符串（`AbiApkPackaging.RUNTIME_PROFILES`、`catvod RuntimeModule`），改了会断 runtime 互操作；P1 不动。
- 库模块 namespace：`quickjs` 的 `com.fongmi.android.tv.quickjs` 等与 app 命名空间无关（库 R 类各自独立），P1 不动。
- 独立 runtime APK 包名（`com.fongmi.runtime.python`／`nodejs`／`quickjs`／`thunder`／`bdj`／`mpv`，见主 manifest `<queries>` 与 `RuntimeModule`／`RUNTIME_PROFILES`）：那是六档分包产品的身份，P1 定的是单体路线，分包身份改动属 P2 议题，P1 不动。
- 两类线串（刻意保留旧值，改了会断互操作）：`ExternalPlayback` 的 `com.fongmi.android.tv.external.*`（对外播放器的 intent extra 键）与 `RuntimeInstaller.RESULT`（`com.fongmi.android.tv.RUNTIME_INSTALL_RESULT`，与 runtime 安装结果广播对接）。
- 上游 runtime 目录默认值（`app/build.gradle` 的 `tvRuntimeCatalog` 默认 `https://github.com/FongMi/Release/.../catalog.json`）、`Github.java` 的 `FongMi/Release` 更新源、应用显示名 `app_name = "TV"`：均属产品／发布决策，非 P1 骨架四项，P1 不擅自改，留待主控定。
- `runtime/` 子工程：签名仍是旧的无条件读 `local.properties` 逻辑、版本仍走 `-Ptv*VersionCode／VersionName` 参数；P1 骨架验证不覆盖它（见 §6），改动留待 P2／runtime 专项。
- `REFACTOR_PLAN.md`、`PROGRESS.md`：未动（主线文档，协调员维护）。

## 6. 验证（本分支说明初版写就时）

- 静态核查已过：① 包声明与目录 0 失配；② app 源码／构建文件旧包引用 0 残留（除 §5 所列有意保留）；③ `grep` 确认 `versionCode 1`／`versionName "1.0.0.0"`／新 namespace／applicationId 各恰 1 处主声明；④ `git diff` 确认无 keystore／口令／`local.properties` 入 diff；⑤ 非 mpv 模块在 `settings.gradle` 中齐全（catvod／chaquo／nodejs／quickjs／thunder），`app/libs/` 内已追踪的 `hook-release.aar`／`tvbus-release.aar` 在位（非 mpv 侧的预编译输入齐全）。
- CI：`build-base` 工作流将在 `p1-skeleton` 分支上以 workflow_dispatch 跑一次（见下方“CI 记录”段，跑完后补记；预期：除 AAR 门 `verify*MobileDebugMpvNative` 缺失 AAR 失败外无其它失败）。
- 本地 Gradle 全量构建未跑（本机无完整 Android SDK／AGP 下载链路验证条件，以 CI 为准；不得把“静态核查过”说成“构建通过”）。

### CI 记录（已跑，2026-11-05）

- 工作流：`build-base`（mobile debug），workflow_dispatch 于分支 `p1-skeleton`，运行号 `41958316500`，头提交 `9838f34`（本分支骨架提交），2026-11-05 10:55:34–10:59:12 CST（UTC 02:55:34–02:59:12），结论 **failure**，失败任务 `:app:compileMobileDebugJavaWithJavac`，`BUILD FAILED in 3m 9s`，无 APK 产物。
- 失败点原文（失败日志统计，共 300 条 `error:`）：204 条 `package androidx.media3.* does not exist`（含 `androidx.media3.mpvplayer.MpvLibrary`），其余 96 条 `cannot find symbol`／`package Downloader does not exist` 全部出在 5 个 import media3 的文件（`PlayerManager`／`PlaybackSnapshot`／`ModuleViewModel`／`RuntimeInstaller`／`SubtitleOffsetUtil`），属 media3 缺失的级联错误；**0 条错误涉及新包名／旧包名／R／BuildConfig**，配置期（含 `generateMobileDebugBuildConfig`）正常通过。
- 结论：失败点恰为 AAR 门——media3 类只来自缺失的 mpvplayer AAR（`fileTree(libs, *.aar)` 无物可拾），与 P0 结论一致；除 AAR 门外无其它失败，骨架配置本身未被证伪。修正 §4 表述：AAR 门的第一道实际失败是编译期 media3 缺失，`verify*MobileDebugMpvNative` 的 ELF 校验是第二道门（编译通过后、在 `mergeNativeLibs` 前才会触发），两道门同属“等 AAR”，不另计。
- 诚实边界：本轮 CI 按 P0 流程先生成了一次性 debug keystore＋`local.properties`，故实际走的是签名骨架的“有 key”分支；“无 key 自动跳过”分支（`findByName('release')` 为空）本次 CI 未覆盖，仅经代码走读，待有 key／无 key 对照验证时再补。

## 7. ElderTV 候选⑥“壳内原生 Crypto”——验收随 P1 骨架，不单独立项

依据：用户 2026-11-05 10:54 定（已写进库内 `REFACTOR_PLAN.md`“P1 已定”一节，提交 `413815a`；本分支基底 `657e9d2` 早于该提交，故本节只记验收约定，不改主线文档）。

- **在位核实（已做，无需改代码）**：上游 `chaquo/runtime/requirements.txt` 已含原生库，且本分支未动该文件——
  - 第 6 行 `pycryptodome==3.21.0`、第 7 行 `cryptography==50.0.2`，另第 8 行 `cffi==2.0.0`／第 9 行 `pycparser==3.11`（原生绑定依赖）；
  - 该文件由 `chaquo/runtime/build.gradle` 的 `chaquopy { pip { install("-r", "requirements.txt") } }` 安装进 python runtime，属骨架已有配置，不是新增项。
- **验收项（随 P1 骨架验收做，不另起一版、不另立项）**：待 §2 的 Python 3.11 输入重同步与 §4 的 AAR 门解除、python runtime AAR 能构建后，在壳内 Python 环境跑一次原生 AES 可用检查即算⑥验收通过——
  1. `Crypto.Cipher.AES`（pycryptodome）CBC 与 GCM 各一轮加密→解密，断言还原明文；
  2. `cryptography` 的 AESGCM 一轮加密→解密，断言还原明文；
  3. 两项均过即⑥闭合；任一项不过则记为 P1 骨架验收失败项，不甩给后续单独立项。
- **诚实边界**：`requirements.txt` 的 pin 是 3.10 时代同步物的一部分；3.11 下 `pycryptodome`／`cryptography` 的 cp311 Android wheel 能否解析，属于 §2 重同步门内的一并检查项，不另设门；本分支现阶段只做到“配置在位＋验收方法已定”，未跑通实机 AES 检查（与骨架整体未构建通过的原因相同：AAR 门＋3.11 重同步门）。
