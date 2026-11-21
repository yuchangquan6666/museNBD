# museNBD P0 定盘 · 工具链与建议

- 性质：只钉死工具链事实与建议，不施工、不改配置、不做签名决定、
  不推库、不联系用户。本文件落盘本地 `~/workspace/apkwork/musenbd_p0/`，
  推库由尚书省协调员统一做。
- 底本事实依据：`UPSTREAM_SURVEY.md` §3（全部逐文件核过）；
  本地现状依据：调查 §5（本地构建不可行速判）。
- 定位提醒：以下版本均指“以 FongMi 上游 HEAD 作底本构建 museNBD”
  所需的工具链，不指 MuseBD smali 线的 apktool 工具链
  （JRE17／apktool 2.11.1／apksigner／pyzipalign 那套仍属 MuseBD 线，
  与 museNBD 线互不干扰）。

## 一、冻结的工具链事实（以调查为准）

| 项 | 冻结值 | 出处 |
|---|---|---|
| JDK | Java 21（全部模块 `compileOptions` 均为 VERSION_21；`gradle/gradle-daemon-jvm.properties` 由 foojay 解析器生成，`toolchainVersion=21`、`toolchainVendor=JETBRAINS`；根 settings 挂 `org.gradle.toolchains.foojay-resolver-convention` 1.0.0） | 调查 §3.2 |
| Gradle（wrapper） | 9.7.1（`gradle/wrapper/gradle-wrapper.properties`，distribution `gradle-9.7.1-bin.zip`） | 调查 §3.2（本清单实测复核：wrapper 文件确为 9.7.1） |
| AGP | 9.4.0（`gradle/libs.versions.toml` 的 `agp`） | 调查 §3.2（本清单实测复核：toml 确为 9.4.0） |
| Chaquopy 插件 | 17.2.0（`libs.versions.toml` 的 `python`；插件 id `com.chaquo.python`），只挂在 `chaquo/runtime/build.gradle`（独立 python-runtime 子工程） | 调查 §3.3（本清单实测复核：toml 确为 17.2.0） |
| Python（上游） | 3.10（`chaquo/runtime/build.gradle` 的 `chaquopy.defaultConfig.version = "3.10"`；`buildSrc` 多处硬校验 `libpython3.10.so` 与 `python_version == '3.10'`） | 调查 §3.3、D5 |
| Python（MuseBD） | 3.11（包内 `assets/chaquopy/build.json` 明文 `"python_version": "3.11"`，`libpython3.11.so` 在位） | 调查 §3.3、D5 |
| SDK | compileSdk 37、targetSdk 37、minSdk 24；buildTools `37.0.0` | 调查 §3.1 |
| flavor／ABI | 维度 `device`，leanback＋mobile 双 flavor；splits 仅 `arm64-v8a`、`armeabi-v7a`，`universalApk = false`；release 产物命名 `{device}-{abi}.apk` | 调查 §3.1 |
| 签名配置形态 | debug 与 release 均用 release 签名配置；配置期强制读根目录 `local.properties`（storeFile／keyAlias／storePassword），tarball 内无此文件 | 调查 §3.1、§5 |
| 上游 CI | `.github/workflows/` 仅 `pages.yml`，无 Android 构建工作流，须新写 | 调查 §3.6 |

## 二、JDK：本地只有 17，云端以 21 为准

- 事实：本地 `~/workspace/tools/jdk/bin` 为 Temurin 17.0.20.1、
  `~/workspace/tools/jre/bin` 为 JRE 17.0.11；上游要求 Java 21，
  本地无 JDK 21（调查 §5）。
- 冻结结论：museNBD 构建的 JDK 以 21 为准，不得用本地 JDK 17 凑、
  不得降 compileOptions、不改底本去凑数。
- 落地：云端 Actions 是正路（调查 §5 结论）；云端工作流须用 JDK 21
  （foojay 工具链 21／JETBRAINS 口径与上游配置一致为佳，
  具体发行版由兵部工作流任务定，本文件不替兵部定发行版细节）。
- 本地角色：本地只做中转核查，不做 museNBD 构建；本地 JDK 17 仍属
  MuseBD smali 线工具链，不得混用。

## 三、Gradle 与 AGP：以调查为准，不降级

- Gradle wrapper 9.7.1、AGP 9.4.0（见上表），冻结，不降级。
- 本地现状：`which gradle` 无、`~/.gradle` 不存在；wrapper 需下载
  Gradle 9.7.1，沙箱 curl 对外网不通，下载路径未验证（调查 §5、
  未核实第 8 项）——本地不硬凑，云端工作流须解决 wrapper 发行版获取。
- 仓库口径：mavenCentral＋google＋jitpack；`app/libs` 作 flatDir；
  `FAIL_ON_PROJECT_REPOS`（调查 §3.2）——云端工作流须按此口径配仓库，
  不得私加仓库改依赖解析结果。

## 四、Chaquopy：上游配置版本＋Python 3.10 vs 3.11 漂移（P1 再定，P0 不定）

- 上游配置（冻结事实）：Chaquopy 插件 17.2.0；Python 3.10；
  requirements 为 `chaquo/runtime/requirements.txt` 28 行 pin 版，
  含 `pycryptodome==3.21.0`、`cryptography==50.0.2`（本清单实测复核在位）；
  Python 运行时输入来自 `chaquo/runtime/native.lock.json`
  （仓库 `FongMi/python-android`、tag `v1.1.0`），tarball 内无 `wheels/` 与
  `native-bundles/`，须先跑 `python scripts/sync_python_runtime.py` 下载并验 SHA，
  否则 `chaquo/runtime/build.gradle` 直接抛错；另要求 PATH 中有可执行
  `patchelf`（或 `-PtvPatchelf=` 指定），用于改写 `libpython3.10.so` 的 soname，
  无 patchelf 即抛错（调查 §3.3）。
- 漂移事实：MuseBD Python 3.11 vs 上游 3.10，方向成因未核实
  （上游回退还是 MuseBD 自行升级，调查未核实第 6 项）。
- P0 不定、P1 再定的事：museNBD 的 Python 大版本定 3.10（跟上游）
  还是 3.11（跟 MuseBD），以及 requirements 28 项是否全盘沿用、
  是否增删——P1 盘点 Muse 层 Python 代码时以 3.10／3.11 差异实测为准再定。
  P0 只冻结“漂移存在、P1 再定”这一条，不许在 P0 写死任一版本当结论。
- 提醒：原生 AES 线（pycryptodome／cryptography）在上游 requirements 里
  已在位，P1 把 requirements 接通即终结 09:08–09:11 的 AES 线；
  但该 requirements 属于独立 python-runtime 子工程，其归属随运行时分叉
  路线（拆 runtime vs 单体）而定，见 `P0-CHECKLIST.md` 运行时分叉一节。

## 五、NDK：底本主包构建是否需要、外部 AAR 与 NDK 的关系（边界写清）

- 主包构建不需要完整 NDK：根与 app 均未声明 `ndkVersion`；
  唯一用 CMake 的模块是 `nodejs`（`cmake.version = '3.22.1'`，
  `cppFlags '-std=c++17'`，abiFilters 双 ABI，
  桥接源码 `nodejs/src/main/cpp/node_bridge.cpp`）（调查 §3.4）。
  即：只编主包（app＋catvod＋chaquo Java 侧）不需要 NDK；
  编 nodejs 模块时才需要 CMake 工具链＋完整 NDK 支撑。
- 本地 NDK 现状：`~/workspace/tools/ndk-r30-llvm/` 仅含 `bin/llvm-objcopy`、
  `llvm-strip`，不是完整 NDK；`/usr/bin/cmake` 存在——nodejs 模块的
  CMake 工具链在本地无完整 NDK 支撑（调查 §5），本地不凑。
- 外部 AAR 与 NDK 的关系（边界）：
  - mpv／ffmpeg AAR 是外部输入，不是 NDK 现场编出来的：
    `app/build.gradle` 的 `VerifyMpvNativeTask` 要求
    克隆 AAR（`maven-repo-clone/androidx/media3/media3-mpvplayer/1.11.0/media3-mpvplayer-1.11.0.aar`）
    与 `app/libs/lib-decoder-ffmpeg-release.aar`（B 波后旧 app/libs MPV 件已删），
    但 tarball 的 `app/libs/` 只有 `hook-release.aar` 与 `tvbus-release.aar`，
    两个 mpv／ffmpeg AAR 均不在仓库内（git-ignored，来自上游作者本地另一棵
    “Media source tree”，调查 §3.4）。云端构建须另行解决其来源
    （属兵部工作流任务，本文件只记缺口，不替兵部定来源）。
  - 预置原生不走 NDK 现场编：nodejs 预置双 ABI `libnode.so`（88M）、
    quickjs 预置 `runtime-release.aar`、thunder 预置 `.so` 由模块内携带、
    hook 源码在树内产物为 `app/libs/hook-release.aar`、
    tvbus 仅有 `app/libs/tvbus-release.aar` 无源码（用途未核实，调查未核实第 4 项）。
  - 主包原生排除：`AbiApkPackaging.configureNativeLibraries` 把 thunder、mpv、
    nodejs、quickjs 的特征 `.so` 从主包 `jniLibs` 排除（随独立 runtime APK 走），
    主包只保留 `libc++_shared.so` 的调试符号（调查 §3.4）——该排除逻辑
    属于拆 runtime 架构的一部分，若走单体路线须重审。
  - patchelf 只与 runtime APK 构建有关（改写 libpython soname），
    主包构建不必需（调查 §5）。
- 冻结边界一句话：NDK／CMake／patchelf／mpv AAR 四者各有归属，
  不得混成一句“缺 NDK 所以编不通”；主包缺的是签名配置与 mpv AAR，
  runtime 线缺的是 wheels／native-bundles／patchelf，nodejs 线缺的是完整 NDK。

## 六、签名建议：新应用不受覆盖升级约束，testkey 沿用与新 key 二选一

- 前提（已定）：新应用与 MuseBD 共存互不干扰，包名不同
  （`com.muse.android.NBD` vs `com.muse.android.BD`），数据与配置各自独立；
  签名不再受覆盖升级约束（方案附补二；方案 §1 旧的“不改签名”前提已作废）。
- 二选一：
  - A．沿用 testkey（与 MuseBD 同证书，SHA-256 `a40da80a…`）：
    利——密钥已在手、无需新建与保管新密钥、云端工作流可复用现有签名形态；
    弊——两应用共用同一证书，日后任一应用的证书事由（吊销、泄露、更换）
    都会牵连另一应用；且 testkey 是开发测试性质的密钥，
    与“独立新应用”的定位在仪制上不够干净。
  - B．新建独立 key（新应用专用）：
    利——两线证书隔离，互不牵连；新应用定位干净，日后换签、吊销、
    上架等事由只影响新应用；与“一切从零开始”的定位一致；
    弊——须新建密钥并妥善保管（secrets 化、备份、不进仓库），
    云端工作流的签名 secrets 须另配一套。
- 倾向建议：倾向 B（新建独立 key）。理由：新应用不受覆盖升级约束是
  本次定位的核心收益之一，沿用 testkey 等于把两线重新绑回同一证书，
  收益未用足；证书隔离的成本只是一次密钥新建与 secrets 配置，
  远小于日后牵连的处置成本。
- 明确不擅自定：以上只是倾向建议，最终签名决定由主控／用户定；
  在决定前，任何工作流、文档、构建配置不得默认写死任一密钥；
  密钥本身（storeFile、口令、别名）一律走云端 secrets／local.properties，
  不得写入仓库、不得写入本文档、不得在回单中出现。

## 七、版号与新 vc 起点建议（新线独立，与 MuseBD vc538 不混淆）

- 已定：新工程版号 1.0.0.0（用户 2026-11-05 09:26 令）。
- 建议：新线 versionCode 起点建议为 1。理由：
  - 新线独立：1.0.0.0 配 vc1 是最干净的起点，与 MuseBD 的 vc538
    无任何数值关联，不会让人误读为“MuseBD 的下一版”。
  - 不混淆：若沿用 539 起跳（vc538＋1），会 falsely 暗示新应用是
    MuseBD 线的延续，与“独立新应用、可共存”的定位冲突，
    且日后两线 vc 数值交叉时无法一眼分清归属。
  - 上游 vc 更不可用：上游 vc587 与 MuseBD vc538、与新线均无映射关系
    （调查 D1：上游 vc 已超过 MuseBD vc，不能用 vc 比新旧），
    新线 vc 不得取 587 或 588。
- 明确不擅自定：vc 起点 1 只是建议值，最终由主控／用户定；
  在决定前，构建配置不得默认写死任一 vc；
  一旦定下，新线 vc 此后只沿新线递增，不得再与 MuseBD 线数值交叉比对。
- 附带提醒：上游 versionName 5.8.7、MuseBD 1.9.37.24、新线 1.0.0.0
  三者分属三条线，文档与发布说明中须写清归属，不得只写数字不写归属。

## 八、本地构建不可行结论（冻结，云端是正路）

- 结论一句话（调查 §5）：本地编不通，缺口明确且多，云端 Actions 是正路。
- 缺口清单（冻结）：无 JDK 21、无 Gradle 发行版、无平台 37 完整 SDK
  （本地仅 android-35 一个 android.jar＋build-tools 35.0.0）、
  无完整 NDK、无签名 local.properties、无 mpv／ffmpeg AAR、
  无 Python wheels／native-bundles 同步结果、无 patchelf、无 Android 构建工作流。
- 本地不凑数：不改底本去凑、不降配置、不把 r156 或 MuseBD 的旧物拼进来凑数
  （调查 §5 原话）；下一步正路是兵部在 museNBD 库内写 Actions 工作流
  （JDK 21＋SDK 37＋签名 secrets＋mpv AAR 来源＋Python 运行时同步），
  本地仅作中转核查。

## 九、未闭合项（P0 内未闭合，归下一步）

- T1：签名二选一未定（倾向新 key）——归主控／用户定，决定前不得写死密钥。
- T2：新 vc 起点未定（建议 1）——归主控／用户定，决定前不得写死 vc。
- T3：Python 3.10 vs 3.11 未定——归 P1，以 Muse 层 Python 代码差异实测为准。
- T4：运行时分叉路线（拆 runtime vs 单体）未定——归 P1 前置决定，
  决定前 NDK／patchelf／mpv AAR／wheels 的归属按本文件 §5 边界分开记，
  不得混记。
- T5：云端 Actions 工作流未写——归兵部（JDK 21＋SDK 37＋签名 secrets＋
  mpv AAR 来源＋Python 运行时同步＋wrapper 发行版获取）。
- T6：mpv／ffmpeg AAR 来源未解决——归兵部工作流任务（外部输入，不在仓库内）。
- T7：tvbus-release.aar 用途与来源未核实——归 P1 盘点（调查未核实第 4 项）。
- T8：P1 出口口径与附补二的冲突——归协调员／主控（见 `P0-CHECKLIST.md` U1），
  本文件的签名／版号建议均按附补二口径写。
