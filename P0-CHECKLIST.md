# museNBD P0 定盘 · 冻结施工清单

- 性质：只冻结清单，不施工、不改代码、不推库、不联系用户。本文件落盘本地
  `~/workspace/apkwork/musenbd_p0/`，推库由尚书省协调员统一做。
- 底本：方案 C。FongMi 上游作底（`FongMi/TV`，fongmi 分支 HEAD，
  SHA `d45b53ac58e76ffd84b26711b6d7cbb0cd23ee1f`，2026-11-04，
  主题“Add mpv frame interpolation settings”，版号 5.8.7／vc587），
  r156 只作 Vesper 参照，不作底本。
- 新工程定位（已定，不许推翻）：独立新应用，与 MuseBD 共存互不干扰；
  包名 `com.muse.android.NBD`；版号 1.0.0.0；功能紧跟 BD；
  全部工作在 GitHub 新库 `yuchangquan6666/museNBD`（private）。
- 行为基准：MuseBD 37.24 成品（65,375,431B、md5
  `a4880855c99ecb924bd8d4f49ba819cb`、vc538、1.9.37.24，
  云端 release `build-20261105-3724-final-r1`）。
- 对照参照（只读，未改动）：`~/workspace/apkwork/loader_overhaul_3724/tree_3724_final/`。
- 上游调查依据：`UPSTREAM_SURVEY.md`（同目录，192 行）。以下“上游”均指该调查
  解包的 `upstream/` 树；凡本清单写“上游无对应／须新建”，均以调查 grep 为据，
  不许在施工时反向编造对应关系。
- 冻结状态说明：本清单全部 19 项（第 0 项＋第 1–18 项）P0 状态均为“已冻结”
  ——即清单条目、落点、备注已定盘；“已冻结”不等于“已施工”“已验证”，
  真机验证一律留待对应阶段（见 `REGRESSION.md`）。
- 方案原文冲突提醒（冻结时发现，未擅自改方案）：方案 §4 的 P1 出口写
  “骨架包与 37.24 同包名同签名”，但附补二已宣告该前提作废（新应用、
  新包名、签名不再受覆盖升级约束）。P1 出口口径须按附补二改写，
  改写由协调员／主控确认，见文末未闭合项 U1。本清单其余条目均按附补二口径写。

## 通用落点口径

- 上游 mobile flavor：`upstream/app/src/mobile/`（独立 Manifest，仅普通 LAUNCHER，
  103 个 Java）＋`upstream/app/src/main/`（330 个 Java）为 museNBD 的源码底；
  leanback 源集（101 个 Java）不在 museNBD 内，不得误引（调查 D10）。
- 上游内部类包名仍为 `com.fongmi.android.tv`；MuseBD 参照树内部类亦同名，
  仅 manifest 包名改过（调查 D6）。P1 改名时须与 namespace／applicationId／
  provider authorities 一并处理（P1 事，本清单不动）。
- 上游 grep `Muse` 0 命中、`ijk` 0 命中（调查 D7、D9）：凡 MuseBD 自研层，
  上游一律无对应，只能按 37.24 行为重写。

## 运行时分叉（D4）——先读，再看清单

上游最大漂移是运行时架构分叉（调查 D4）：上游已拆为 python／nodejs／quickjs／
thunder／bdj／mpv 六档独立 runtime APK，主包 manifest 用 `<queries>` 声明
`com.fongmi.runtime.*` 六包，主包排除四类特征 `.so`，运行时目录 catalog
默认指向 `https://github.com/FongMi/Release/releases/download/module/catalog.json`；
而 MuseBD 是单体包（全部运行时＋ijk 打进同一 APK，manifest queries 里无
`com.fongmi.runtime.*`）。本清单凡涉及 Loader／Python／播放器的项，均单列
“运行时分叉”影响，只标影响，不做 P1 决定：

- 对 P1 的含义：骨架阶段必须先定 museNBD 走“跟上游拆 runtime”还是
  “沿用 MuseBD 单体”——该决定影响包结构、manifest queries、catalog 来源、
  云端构建产物数（主包 1 个 vs 主包＋runtime 若干个），P0 不定。
- 对 P2 的含义：PyLoader／JsLoader／NodeLoader／SpiderLoader 的源码落点虽在
  上游主包内（见第 3 项），但其运行时本体在上游不在主包内；若走拆分路线，
  P2 须同时接通 runtime APK 的发现／匹配／下载链，否则 Python 蜘蛛跑不起来；
  若走单体路线，须把运行时打回主包并改掉 queries／catalog 依赖。
- 对 Python 版本的含义：见第 0 项与 `TOOLCHAIN.md`——上游 Python 3.10，
  MuseBD 3.11，P1 再定，不在 P0 定。
- 对播放器的含义：见第 18 项与 D9——上游 mpv 为独立 runtime，ijk 在上游
  源码中不存在；播放器路线属 P1／P2 决策点，P0 不定。

## 第 0 项：依赖与基建（地基）

- 上游对应：
  - 第三方依赖：`upstream/gradle/libs.versions.toml`（version catalog，
    Gson 2.14.0、OkHttp 5.5.0、Glide 5.0.9、Room 2.8.5 等，见调查 §3.5）。
  - Chaquopy：插件 17.2.0 只挂在 `upstream/chaquo/runtime/build.gradle`
    （独立 python-runtime 子工程），根工程与 app 模块均未挂 chaquo 插件；
    `upstream/chaquo/runtime/requirements.txt` 28 行 pin 版，
    含 `pycryptodome==3.21.0`、`cryptography==50.0.2`。
  - 签名：`upstream/app/build.gradle` 配置期强制读根目录 `local.properties`
   （storeFile／keyAlias／storePassword），tarball 内无此文件。
  - 构建工作流：上游 `.github/workflows/` 仅 `pages.yml`，无 Android 构建工作流，须新写。
- MuseBD 现行落点：classes5 7,142 个 smali 零差异（冻结的第三方 dex，
  只声明、不移植、不升级）；包内 `assets/chaquopy/`（Python 3.11）；
  证书 testkey（SHA-256 `a40da80a…`）；云端 apktool 出包线。
- P0 冻结状态：已冻结。
- 备注：classes5 对应依赖在源码侧为锁版本声明；MuseBD 运行时 Gson
  行为与老 Gson 一致（缺 `JsonObject.addProperty(String;Z)` 原始重载，
  .31.103／.31.104 已证实），但确切版本号在 smali 树内无版本文件可钉，
  P1 须以上游 Gson 2.14.0 实测为准（调查 D8，未核实项）。
- 运行时分叉影响：原生 AES 库在上游 requirements 里已在位
  （pycryptodome／cryptography），P1 把 requirements 接通即终结 09:08–09:11
  的 AES 线；但该 requirements 属于独立 python-runtime 子工程，
  若走单体路线，其归属须在 P1 重定（见上文“对 P1 的含义”）。

## 第 1 项：VodConfig 全套改动

- 上游对应：`upstream/app/src/main/java/com/fongmi/android/tv/api/config/VodConfig.java`
  （334 行）。在位：`parseConfig`、`getSites`、`getHome`／`setHome`、`clear`、`load`；
  无对应／须新建：`scanLocalDir`、`scanLocalPy`、`rescanLocal`、`musePkgOne`／
  `musePkgLoad`／`musePkgResolve`（特殊文件夹）、`generate` 的 MuseBD 语义
  ——上游该文件 grep `scanLocal`／`muse` 0 命中。
- MuseBD 现行落点：参照树 classes4 `VodConfig.smali`（12,000 行级，
  另有 `VodConfig$MuseAutoBgRun`／`MuseAutoRescanRun`／`MuseFirstScan*` 等内类）；
  证据 `CHAIN_3724_SPECIAL.md`、`BUILD_3724_SPECIAL.md`。
- P0 冻结状态：已冻结。
- 备注：r156 的 VodConfig 仅 441 行、LocalSourceHub 4,017 行（方案 §2.2），
  故 Vesper 机制在 r156 里是薄接线＋厚 LocalSourceHub；无论如何 VodConfig
  重做量都不因选 C 而省掉。另：上游 VodConfig 的 `setHome` 有
  `setHome(Config, Site, boolean save)` 私有重载，MuseBD 的 setHome 语义
  （与 trying-marker／缓存毒化的交互，见第 5 项）须以 37.24 行为为准绳重写，
  不得直接沿用上游签名语义。

## 第 2 项：本地扫描与 Vesper 机制

- 上游对应：上游无对应／须新建。上游 `api/loader/` 只有 BaseLoader／JarLoader／
  JsHost／JsLoader／NodeLoader／PyLoader／SpiderLoader／SpiderTestSession，
  无 LocalSourceHub；上游全部 Java 源码 grep `Muse` 0 命中。
- MuseBD 现行落点：参照树 classes6 `LocalSourceHub` 13 类
  （`LocalSourceHub.smali`＋`$Scan`／`$Ext` 等内类，`com.fongmi.android.tv.api.loader` 包下）；
  参照：r156 源码 `LocalSourceHub.java` 4,017 行只作对照，不作底本；
  证据 `VESPER_FILLIN_PREP_20261105.md`（方案 §3 表注）。
- P0 冻结状态：已冻结。
- 备注：本项是 P2 核心链中体量最大的一块之一；r156 对照价值在于
  “从反推变对照”，不得把 r156 的发散模块（hook／thunder／zlive／forcetech／
  quickjs，方案 §2.3）误当成 MuseBD 的东西带进来。

## 第 3 项：Loader 链

- 上游对应：
  - `upstream/app/src/main/java/com/fongmi/android/tv/api/loader/BaseLoader.java`（224 行）
  - `upstream/app/src/main/java/com/fongmi/android/tv/api/loader/JarLoader.java`（246 行）
  - `upstream/app/src/main/java/com/fongmi/android/tv/api/loader/PyLoader.java`（50 行，
    经 `RuntimeModule.PYTHON.entry(PythonRuntime.class)` 取独立 runtime 的 Python 运行时）
  - `upstream/app/src/main/java/com/fongmi/android/tv/api/loader/SpiderLoader.java`（168 行）
  - `upstream/app/src/main/java/com/fongmi/android/tv/api/SiteApi.java`（356 行，
    在位 `homeContent`、`isSpider`；`call`、`searchContent` 等全套）
  - `upstream/app/src/main/java/com/fongmi/android/tv/model/SiteViewModel.java`
  - Task／线程池：上游对应文件未在本清单核实——调查未逐项核 TaskRunner
    线程池数，写“未核实”，P1 盘点时以 37.23 交付记录为准绳核。
- MuseBD 现行落点：PyLoader、JarLoader（spiders 缓存语义、trying-marker）、
  BaseLoader、SiteApi（homeContent、isSpider、6 法 catch）、Task（5 线程池→20？
  以 37.23 为准）、SiteViewModel fallback；证据 37.23 交付记录、
  `ANR_FIX_PLAN_20261105.md` §1 链路单（该文件属 ANR 线，P0 只引用链路单，
  ANR 修法本身不在 P0 范围内，不碰）。
- P0 冻结状态：已冻结。
- 运行时分叉影响：上游 PyLoader 本体只有 50 行薄壳，真正的 Python 能力
  在独立 runtime APK 里（`com.fongmi.runtime.python`＋`chaquo/runtime` 子工程）。
  P2 若只移植 PyLoader 薄壳而不接通 runtime，Python 蜘蛛跑不起来；
  若走单体路线，须把 `chaquo/runtime` 的能力打回主包并改掉
  `RuntimeModule.PYTHON` 的发现路径。Js／Node 同理（quickjs／nodejs
  runtime）。此为 P1 必须先定的前置决定，P0 只标影响。

## 第 4 项：方向 A 与看门狗

- 上游对应：上游无对应／须新建。方向 A（getSites 主线程回填）、
  museAutoMaybeRescan divert、E3 解析层、loader access 均为 MuseBD 自研语义，
  上游 VodConfig／SiteApi／loader 目录 grep 相关 Muse 命名 0 命中。
- MuseBD 现行落点：37.16／37.20／37.21 交付记录；参照树内
  `VodConfig$MuseAutoRescanRun` 等内类为现行落点旁证。
- P0 冻结状态：已冻结。
- 备注：本项与第 3、5 项同属时序类模块（Loader、缓存时序），
  方案 §7 定为“最易丢语义”，施工前须先出链路核查单再写代码
  （整路捋一遍规矩的源码版）；ANR 看门狗 E3 口径复核见 `REGRESSION.md` 第 8 条，
  但 ANR 修法本身不在 P0 范围内。

## 第 5 项：trying-marker 防重入与缓存毒化语义

- 上游对应：上游无对应／须新建。上游 VodConfig／loader／SiteApi grep
  `trying` 0 命中；上游无 `muse_spider_trying_<key>` 落盘语义。
- MuseBD 现行落点：`muse_spider_trying_<key>` 落盘持久；setHome 只清标记
  不清缓存、load 才清缓存；证据 `VESPER_FILLIN_PREP_20261105.md`、
  07:46 采集大全三连空白证据（方案 §3 表注）。
- P0 冻结状态：已冻结。
- 备注：缓存毒化判据（采集大全设首站后重载出 `parseJar key=` 行）已冻结
  进 `REGRESSION.md` 第 2 条；本项语义若丢，首页站切换即回空白，
  属 P2 出口卡点项。

## 第 6 项：SOE Handler 原型＋SOE 落盘门

- 上游对应：上游无对应／须新建。上游 App／handler 目录无 MuseMainSoeHandler
  对应物（grep `Muse` 0 命中）。
- MuseBD 现行落点：参照树 classes4 `MuseMainSoeHandler.smali`（＋
  `$RecoverRunnable`）；App.onCreate 尾部安装；sRecovered／sRecoveredAt／
  sRecoveredKey；内存门→落盘门→吞路径；flag 不自动清除；跨站隔离；
  证据 `CHAIN_3724.md`、`CHAIN_3724_SOE_PERSIST.md`、`BUILD_3724_FINAL.md` §2.1。
- P0 冻结状态：已冻结。
- 备注：37.24 四件合批之一；回归判据（同一站连崩两次、第二次走原链、
  日志 `merge SOE delegate persisted`）见 `REGRESSION.md` 第 3 条。

## 第 7 项：路由器修复

- 上游对应：未核实。上游 `app/src/main/java` grep `isVideoUrl` 0 命中，
  本清单未定位上游路由器对应类（可能命名不同或在 catvod 侧），
  P1 盘点时须先定位再定“移植／新建”，不得默认上游有同名类。
- MuseBD 现行落点：参照树 classes4 `ui/custom/MuseReaderRouter.smali`；
  语义：`isVideoUrl` 回环 9978／proxy 的 `url=` 提取＋递归判型（仅回环可信）；
  证据 `BUILD_3724_FINAL.md` §2.2、`CHAIN_3724_ROUTER.md`。
- P0 冻结状态：已冻结（冻结的是“MuseBD 语义＋回归判据”，上游落点待 P1 补核）。
- 备注：37.24 四件合批之一；回归判据（酷酷怼回环代理走原生播放器）
  见 `REGRESSION.md` 第 4 条。

## 第 8 项：特殊文件夹修复

- 上游对应：上游无对应／须新建。特殊 `/` 文件夹语义（7 包 8 站、
  咪咕不进 vod 列表）为 MuseBD 自研，与第 1 项的 musePkg* 同源，
  上游 VodConfig 无对应方法。
- MuseBD 现行落点：第 1 项的 musePkgOne／musePkgLoad／musePkgResolve；
  证据 `BUILD_3724_SPECIAL.md`、`CHAIN_3724_SPECIAL.md`。
- P0 冻结状态：已冻结。
- 备注：37.24 四件合批之一；回归判据（特殊/ 下 7 包 8 站重扫口径）
  见 `REGRESSION.md` 第 4 条。

## 第 9 项：本地源管理中心＋批量测活＋批量处置＋测试状态持久化

- 上游对应：上游无对应／须新建（管理中心为米赢三项之一的我方规格，
  上游无对应管理中心；上游 mobile 源集的设置页结构可作 UI 落点参照，
  但功能须新建）。
- MuseBD 现行落点：规格 `FEATURE_SPEC_MIYING.md` §2（管理中心）；
  现行树内管理中心实现状态未在本清单逐项核——方案 §3 表注只给规格出处，
  故实现落点写“未核实：以规格为准、P3 施工时先核树内现状”。
- P0 冻结状态：已冻结（冻结的是规格，不是实现）。
- 备注：硬要求（方案 §2 与 2026-10-31 规格记录）：只能手动触发、
  有并发上限与取消键、绝不在首页／分类页自动全量测活、处置默认只隐藏
  （与第 12 项的文件级删除严格区分）。

## 第 10 项：站源编辑器＋单源自检

- 上游对应：上游无对应／须新建（同第 9 项口径）。
- MuseBD 现行落点：规格 `FEATURE_SPEC_MIYING.md` §3；实现落点未核实
  （同第 9 项，P3 施工时先核）。
- P0 冻结状态：已冻结（冻结的是规格）。
- 备注：入口均走设置页新增行／管理中心行内编辑，不在 SiteDialog／首页／
  分类页／搜索设入口（方案 §3 表注所引规格口径）。

## 第 11 项：配置历史回滚

- 上游对应：上游无对应／须新建。
- MuseBD 现行落点：规格 `FEATURE_SPEC_MIYING.md` §4（最近 10 条、DB 行不删，
  方案首选 A：复用 Config DB）；参照树内 `MuseConfigHistorySheet` 在位
  （方案 §3 表注），其余实现细节未核实，P3 施工时先核。
- P0 冻结状态：已冻结（冻结的是规格＋10 条上限＋DB 行不删两条硬口径）。
- 备注：方案 B（新文件）仅作回退，不作首选。

## 第 12 项：站源框删／移

- 上游对应：上游 mobile 站源框在位，可作 UI 底：
  `upstream/app/src/mobile/java/com/fongmi/android/tv/ui/dialog/SiteDialog.java`、
  `upstream/app/src/mobile/res/layout/dialog_site.xml`；
  但删／移功能上游无对应／须新建（上游 SiteDialog 无 delete／move 入口，
  以调查“上游无 LocalSourceHub”为准；删／移底层须接第 2 项）。
- MuseBD 现行落点：规格 `FEATURE_SPEC_SITEDLG_DELMOVE.md`；
  底层 `LocalSourceHub.deleteSiteFile`／`moveSiteTo` 已在（2026-10-31 规格记录），
  对话框入口缺失；实现落点细节未逐项核，P3 施工时先核。
- P0 冻结状态：已冻结（冻结的是规格）。
- 备注：删语义＝删磁盘源文件、不可逆、重扫无法恢复、二次确认硬要求
  （标题“删除源文件”）；与第 9 项管理中心的“默认只隐藏”严格区分，
  两者不得共用确认框、文案关键词严格区分。

## 第 13 项：对话框几何

- 上游对应：上游 mobile 布局在位：
  `upstream/app/src/mobile/res/layout/dialog_site.xml`（几何口径以
  MuseBD 验收口径为准，不以上游布局为准）。
- MuseBD 现行落点：header 64dip、recycler weight、底栏 168、根复算 2520、
  减半 1260 的验收口径；证据 .31.103／.31.105 几何记录、
  `REVIEW_31103`／`REVIEW_31105`。
- P0 冻结状态：已冻结。
- 备注：P3 出口判据为几何探针值与 .31.103／.31.105 口径一致
  （探针四行齐出、根复算口径一致，见 `REGRESSION.md` 第 6 条）；
  上游布局若与该口径冲突，以 MuseBD 口径为准改布局。

## 第 14 项：Muse 层（表现层自研）

- 上游对应：上游无对应／须新建。上游全部 Java 源码 grep `Muse` 0 命中，
  无 UiTheme、MuseBannerView、MuseCardFx、MuseDetail、MuseStats、
  MuseDanmu、MuseComicWebActivity 对应物。
- MuseBD 现行落点：参照树 `Muse*.smali` 共 489 个（本清单实测复核：
  classes2 171＋classes4 158＋classes6 160 之和与方案一致，find 计数亦为 489），
  含 W 下信息钮门控（engine==1）等语义；证据现行树 survey、W／信息钮定性记录。
- P0 冻结状态：已冻结。
- 备注：489 个只是 `Muse*` 命名文件的下限，非 Muse 命名的改动
  （heal／扫描／UiTheme 等）未逐项计数（调查未核实第 5 项），
  P4 盘点时须另做全量 diff，不得以 489 当成自研层总量。

## 第 15 项：首页与分类

- 上游对应：上游 mobile 首页／分类在位，可作 UI 底：
  `upstream/app/src/mobile/` 下 HomeActivity（实现
  `NavigationBarView.OnItemSelectedListener`，与 leanback 版不同，
  以 mobile 版为准）及 fragment／adapter 源集；但 MuseBD 的轮播取舍、
  顶栏、小房子“当前源”chip、CME 快照语义上游无对应／须按 37.24 重写。
- MuseBD 现行落点：.31.38（首页只留旋转卡片、分类页轮播全删）、
  37.22 交付记录。
- P0 冻结状态：已冻结。
- 备注：.31.38 口径覆盖之前全部缩小与分类轮播的部分计划，
  不得按旧清单动手（对齐综述口径）。

## 第 16 项：TMDB 手动匹配＋搜索站点全选／全不选＋导航栏排序

- 上游对应：上游无对应／须新建（TMDB 手动匹配、搜索全选、导航排序
  均为 MuseBD 规格项；上游搜索／导航实现可作 UI 参照，但功能须新建）。
- MuseBD 现行落点：规格 `FEATURE_SPEC_31105.md`；参照树内 `MuseTmdb*` 在位
  （方案 §3 表注），实现细节未逐项核，P4 施工时先核。
- P0 冻结状态：已冻结（冻结的是规格）。
- 备注：TMDB key 方案＝用户自填设置入口、无 key 提示填写、
  绝不硬编码私人 key（硬红线）；搜索全选须与 SiteDialog／搜索小房子隔离
  （.31.105 规格口径）。

## 第 17 项：日志与上传链

- 上游对应：上游无对应／须新建（MuseErrorLog、MuseGithubUpload、
  MuseBD-logs issues 上传链、设置页 token 行为 MuseBD 自研）。
- MuseBD 现行落点：07:22–07:35 上传链闭环记录；设置页 token 行、logplus；
  实现细节未逐项核，P4 施工时先核。
- P0 冻结状态：已冻结。
- 备注：回归判据见 `REGRESSION.md` 第 7 条：真崩溃走原链时
  MuseBD-logs 出现 issue；被吞的 SOE 不上传，不作判据。

## 第 18 项：传输／下载／小说图片等我方独有层

- 上游对应：上游无对应／须新建（与上游对比时的我方优势项，
  上游无对应实现；上游自带的 thunder／DLNA 等不得与我方传输／下载层混淆）。
- MuseBD 现行落点：证据 `FONGMI556_DIFF.md`、`BOX133_DIFF.md` 我方优势段；
  参照树内 MuseSourceTransfer、MuseDownloadCenter、MuseNovelWeb、
  MuseComicWeb 等 Activity 为旁证，实现细节未逐项核，P4 施工时先核。
- P0 冻结状态：已冻结。
- 运行时分叉影响：上游 thunder 为独立 runtime APK；若 museNBD 走拆分路线，
  我方下载层与 thunder runtime 的关系须在 P1／P2 定（是复用、隔离还是
  不接），P0 不定；若走单体路线，我方下载层打回主包，不走 runtime 发现链。
- 播放器附注（D9）：MuseBD 树内同时含 mpv 双 `.so` 与 ijk 系列
  （`libijkplayer.so` 等），上游当前源码 grep `ijk` 0 命中、mpv 为独立 runtime。
  ijk 路来源未核实（底包残留还是 MuseBD 自研，调查未核实第 7 项），
  museNBD 播放器路线（mpv-only 还是 mpv＋ijk）属 P1／P2 决策点，P0 不定，
  本清单不把 ijk 写进任何一项的上游对应。

## 清单项数

- 共 19 项：第 0 项 1 项＋第 1–18 项 18 项。
- 其中“上游无对应／须新建”为主：除第 1、3、13、15 项有上游部分对应可作底外，
  其余项上游均无对应或仅 UI 壳可参照；第 7 项上游落点未核实（见该项）。

## 未闭合项（P0 内未闭合，归下一步）

- U1：方案 §4 P1 出口“同包名同签名”与附补二冲突——归协调员／主控，
  P1 开工前改写 P1 出口口径（按附补二：新包名、新版号线、签名 P1 定）。
- U2：第 3 项 Task／线程池上游对应未核——归 P1 盘点，以 37.23 交付记录为准绳核。
- U3：第 7 项上游路由器对应类未定位——归 P1 盘点，先定位再定移植／新建。
- U4：第 9–12、16–18 项实现落点细节未逐项核——归对应阶段施工前（P3／P4），
  以规格为准、先核树内现状再施工。
- U5：第 14 项非 Muse 命名的改动规模未计数——归 P4 盘点，另做全量 diff。
- U6：ijk 路来源未核实——归 P1／P2 播放器路线决策时核（调查未核实第 7 项）。
- U7：MuseBD 自身 Gson 确切版本号未钉死——归 P1，以上游 Gson 2.14.0 实测为准。
- U8：运行时分叉路线（拆 runtime vs 单体）未定——归 P1 前置决定，P0 只标影响。
- U9：Python 3.10 vs 3.11 未定——归 P1，见 `TOOLCHAIN.md`。
- U10：签名与新 vc 起点未定——归主控／用户，见 `TOOLCHAIN.md`（本清单不擅自定）。
