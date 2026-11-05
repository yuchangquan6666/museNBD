# MuseBD 源码重构方案清单（只出方案，不施工）

> 立项背景：用户 2026-11-05 09:16 拍板“感觉很需要重构，现在很多东西盘不了就是源码的问题”，09:17 点选“立项重构，先出方案清单过目”。
> 本文件只出方案，不改任何代码树与现行文件，不承诺工期，不擅自开工。施工等用户过目点选后另派。
> 现行行为基线：37.24 合并版成品 `MuseBD_v1.9.37.24_diag_signed.apk`（65,375,431B、md5 `a4880855…`、vc538、1.9.37.24，云端 release `build-20261105-3724-final-r1`）。

---

## 1. 目标与非目标

**目标（一句话）：** 以一份能 Gradle 构建的源码工程为底，把 MuseBD 至今全部改动在源码层重做一遍，之后改动走源码、构建走 Gradle，让现在盘不了的东西都能盘死。

**非目标（明确不做）：**

- 不改包名（`com.muse.android.BD`）、不改签名（testkey，证书 SHA-256 `a40da80a…`，否则已装用户无法覆盖升级）、不改版号规则（四段 `1.9.X.Y`、vc 跟涨，下一号必须大于 538）。
- 不借重构之名做新功能：重构只求行为对齐，新功能（Box 队列、ANR 修法之外的任何新增）另立项，见 §9。
- 不碰 MPV 线：FongMi MPV 线已于 2026-11-04 21:00 由用户拍板停线，交付区 41 个包已进回收站，重构不复活它。
- 不动 py 源：maomi 等 py 蜘蛛不受影响；壳内 Python 环境（Chaquopy）只做配置对齐，不改蜘蛛协议。
- 不动 classes5 对应的依赖版本：现行 classes5（7,142 个 smali）是冻结的第三方 dex，在源码侧对应为锁版本的依赖声明，不是移植对象（见 §3 第 0 项）。
- 不改用户数据：配置、历史、本地扫描生成文件、偏好键的读写语义必须原样对齐。

---

## 2. 底本对比：FongMi 上游 vs Vesper r156

### 2.1 实测现状（只写核过的）

| 项 | FongMi 上游（GitHub `FongMi/TV`） | Vesper r156（本地 `~/workspace/vesper_r156/昏黄影视-可构建源码-r156`） |
|---|---|---|
| 身份 | MuseBD 的实际底子（FongMi 手机版 Java 树） | 用户 2026-11-05 09:15 已纠正：昏黄影视就是 Vesper，只改了名字；可 Gradle 构建 |
| 规模 | 仓约 138MB（gh api 实测 size 141,804KB，默认分支 fongmi） | 38MB、612 个 Java 文件；模块：app、catvod、chaquo、forcetech、hook、quickjs、thunder、zlive |
| 包名／版号 | 上游自带（待 P0 核 mobile flavor 的 applicationId） | `applicationId com.huanghun.tv`、vc1063、versionName 1.0.4（均须改掉，不能沿用） |
| Vesper 机制 | 无 | 源码在位：`LocalSourceHub.java` 4,017 行、`VodConfig.java` 441 行，另有 `LocalSourceRefresh`、`MoveHistory` 等 |
| Chaquopy | 上游含 Python 桥接（待 P0 核 requirements 形态） | chaquo 模块在位，`requirements.txt` 在位（含 ujson 旧版备份） |
| 签名 | 上游自带调试／发布配置（不能用） | 自带 `keystore/` 目录（不能用，必须换 testkey） |

### 2.2 关键不对称证据

- **r156 的 VodConfig 只有 441 行，而 MuseBD 现行 `VodConfig.smali` 是 12,000 行级**（musePkgOne 一法就占 L4245–6003，另有 parseConfig、scanLocalDir、rescanLocal、getSites、getHome 等全套改动）。结论：Vesper 机制在 r156 里是薄接线＋厚 `LocalSourceHub`；MuseBD 的 VodConfig 改动绝大部分是我们自己的，**选 r156 作底也省不掉 VodConfig 的重做**。
- **MuseBD 自有层规模**：现行树 `Muse*` 开头 smali 489 个，`LocalSourceHub` 13 类（classes6），`MuseMainSoeHandler`、`MuseReaderRouter` 等均在 classes4。无论选哪个底本，这批都得重做。
- **r156 自带发散模块**：hook、thunder、zlive、forcetech、quickjs 是 Vesper 自己的东西，MuseBD 没有；选 r156 作底须逐项决定留、删、还是隔离，是一笔额外裁剪账。

### 2.3 优劣与决定（用户 2026-11-05 09:30 已定：选 C）

| 底本 | 优 | 劣 | 风险 |
|---|---|---|---|
| **A. FongMi 上游** | 亲缘最正（MuseBD 的实际底子），改动面最干净，无 Vesper 发散模块要裁 | Vesper 机制须在源码层重新移植（但有 r156 源码可对照，不必从混淆包反推）；上游构建配置、mobile flavor 细节待 P0 核实 | 上游版本与 MuseBD 现行底包的版本差（上游 5.5.6 之后是否漂移）待 P0 对照 |
| **B. Vesper r156** | Vesper 机制源码现成，LocalSourceHub 4,017 行可直接对齐；已验证可 Gradle 构建 | 须裁剪发散模块、改包名改版号；VodConfig 仍须大改；r156 自身与 MuseBD 的 UI／功能差待 P0 逐项核 | 容易把 Vesper 的东西误当成 MuseBD 的东西带进来（以“编出来是 Vesper，不是 MuseBD”为戒） |
| **C. 混合（倾向）** | **FongMi 上游作底本，r156 只作 Vesper 机制的源码参照**：底本干净，Vesper 移植有源码可抄 | 仍须做一次 Vesper 机制的源码移植（工作量小于从 smali 反推，大于直接复用 r156） | 移植时以 r156 源码为准绳、以 MuseBD 现行 smali 行为为准，不得两头各抄一半 |

**倾向 C，理由一句话：** 底本越干净，重做时的“这是谁的东西”越分得清；r156 的价值在于让 Vesper 移植从“反推”变成“对照”，而不是让它当底。

---

## 3. 改动盘点：必须在源码层重做的全部内容

> 盘点口径：以现行 37.24 树（`tree_3724_final`，30,776 个 smali）＋已交付规格为准；每项附证据出处；施工前 P0 须逐项落点复核、冻结清单，**本表不是最终施工清单，是盘点起点**。

### 第 0 项：先声明的依赖与基建（不是功能，但是重做的地基）

| 内容 | 证据出处 |
|---|---|
| classes5 对应第三方依赖锁版本（老 Gson 等），只声明、不移植、不升级 | 现行树 classes5 7,142 文件零差异（REVIEW_3724_FINAL_R1） |
| Chaquopy 配置对齐：CPython 3.11、arm64-v8a、requirements 形态；**原生 AES 库（pycryptodome／cryptography）在此一步进 requirements，一行配置的事**，直接终结 09:08–09:11 的 AES 线 | 37.24 包内 `assets/chaquopy/`；r156 chaquo 模块 `requirements.txt` |
| 签名 testkey、包名、版号规则、云端构建工作流从 apktool 改为 Gradle | AGENTS.md 构建工具链；37.24 云端出包记录 |

### 核心链（不动就不是 MuseBD）

| # | 模块 | 现行落点／证据 |
|---|---|---|
| 1 | VodConfig 全套改动：parseConfig、parseFullSiteJson、scanLocalDir、scanLocalPy、setHome、getHome、getSites、rescanLocal、generate、clear、musePkgOne／musePkgLoad／musePkgResolve（特殊文件夹） | `tree_3724_final` classes4 VodConfig；CHAIN_3724_SPECIAL.md；BUILD_3724_SPECIAL.md |
| 2 | 本地扫描与 Vesper 机制：LocalSourceHub 13 类（扫描、生成、读回、合并、刷新、回写、保护、去重、删／移文件、目录树选） | classes6 LocalSourceHub；r156 源码对照；VESPER_FILLIN_PREP_20261105.md |
| 3 | Loader 链：PyLoader、JarLoader（spiders 缓存语义、trying-marker）、BaseLoader、SiteApi（homeContent、isSpider、6 法 catch）、Task（5 线程池→20？以 37.23 为准）、SiteViewModel fallback | 37.23 交付记录；ANR_FIX_PLAN_20261105.md §1 链路单 |
| 4 | 方向 A 与看门狗：getSites 主线程回填、museAutoMaybeRescan divert、E3 解析层、loader access | 37.16／37.20／37.21 交付记录 |
| 5 | trying-marker 防重入（`muse_spider_trying_<key>` 落盘持久）与缓存毒化语义（setHome 只清标记不清缓存、load 才清缓存） | VESPER_FILLIN_PREP_20261105.md；07:46 采集大全三连空白证据 |
| 6 | SOE Handler 原型＋SOE 落盘门：App.onCreate 尾部安装、sRecovered／sRecoveredAt／sRecoveredKey、内存门→落盘门→吞路径、flag 不自动清除、跨站隔离 | CHAIN_3724.md；CHAIN_3724_SOE_PERSIST.md；BUILD_3724_FINAL.md §2.1 |
| 7 | 路由器修复：MuseReaderRouter.isVideoUrl 回环 9978/proxy 的 url= 提取＋递归判型（仅回环可信） | BUILD_3724_FINAL.md §2.2；CHAIN_3724_ROUTER.md |
| 8 | 特殊文件夹修复：特殊/ 下 7 包 8 站，咪咕不进 vod 列表 | BUILD_3724_SPECIAL.md；CHAIN_3724_SPECIAL.md |

### 管理线（米赢三项＋站源框，规格已出、只待重做）

| # | 模块 | 证据出处 |
|---|---|---|
| 9 | 本地源管理中心＋批量测活＋批量处置（默认只隐藏）＋测试状态持久化 | FEATURE_SPEC_MIYING.md（§2） |
| 10 | 站源编辑器＋单源自检 | FEATURE_SPEC_MIYING.md（§3） |
| 11 | 配置历史回滚（最近 10 条、DB 行不删） | FEATURE_SPEC_MIYING.md（§4）；树内 MuseConfigHistorySheet 在位 |
| 12 | 站源框删／移：删磁盘源文件（不可逆、二次确认）、按分类移、按目录移（树选）、多选勾选行 | FEATURE_SPEC_SITEDLG_DELMOVE.md |
| 13 | 对话框几何：header 64dip、recycler weight、底栏 168、根复算 2520、减半 1260 的验收口径 | .31.103／.31.105 几何记录；REVIEW_31103／31105 |

### 表现层与外围

| # | 模块 | 证据出处 |
|---|---|---|
| 14 | Muse 层：UiTheme、MuseBannerView、MuseCardFx、MuseDetail、MuseStats（含 W 下信息钮门控 engine==1）、MuseDanmu（弹幕）、MuseComicWebActivity 等 489 个 Muse* 类 | 现行树 survey；W／信息钮定性记录 |
| 15 | 首页与分类：轮播取舍（.31.38：首页只留旋转卡片、分类页轮播全删）、顶栏、小房子“当前源”chip、CME 快照 | .31.38／37.22 交付记录 |
| 16 | TMDB 手动匹配（用户自填 key、无 key 提示、绝不硬编码私人 key）＋搜索站点全选／全不选＋导航栏排序 | FEATURE_SPEC_31105.md；树内 MuseTmdb* 在位 |
| 17 | 日志与上传链：MuseErrorLog、MuseGithubUpload（MuseBD-logs issues）、设置页 token 行、logplus | 07:22–07:35 上传链闭环记录 |
| 18 | 传输／下载／小说图片等我方独有层（与上游对比时的我方优势项） | FONGMI556_DIFF.md；BOX133_DIFF.md 我方优势段 |

> **未核实、不得直接列入施工清单的项（P0 补核）：** FongMi 上游 mobile flavor 与现行底包的版本差；r156 与 MuseBD 的 UI 差异逐项；37.8 唯一可用回退包之外的旧版行为（以 37.24 为准，不追旧版）。

---

## 4. 施工顺序（分阶段，每阶段有入口与出口）

| 阶段 | 做什么 | 入口 | 出口（缺一不可） |
|---|---|---|---|
| **P0 定盘** | 底本定案（§9 第 1 项）；底本干净构建出包并装机跑通；改动盘点逐项落点冻结（§3 表变施工清单）；37.24 行为基线＋真机回归清单冻结；工具链钉死（JDK／Gradle／AGP／Chaquopy／NDK 版本、testkey、版号下一号） | 用户点选底本 | 底本包可装机启动；冻结清单签字；回归清单冻结 |
| **P1 骨架** | 包名、签名、版号、flavor（mobile）、Chaquopy requirements（含原生 AES）、云端 Gradle 构建工作流；零行为改动 | P0 出口 | 骨架包与 37.24 同包名同签名、版号递增、装机启动、云端可重复出包 |
| **P2 核心链** | §3 第 1–8 项（VodConfig、Vesper、Loader、方向 A／看门狗、trying-marker、Handler、路由器、特殊文件夹） | P1 出口 | 核心链回归清单全过（见 §5） |
| **P3 管理线** | §3 第 9–13 项（管理中心、编辑器、历史回滚、删／移、对话框几何） | P2 出口 | 管理线回归清单全过；几何探针值与 .31.103／.31.105 口径一致 |
| **P4 表现层** | §3 第 14–18 项（Muse 层、首页／分类、TMDB／搜索／导航、日志上传、传输／下载） | P3 出口 | 表现层回归清单全过 |
| **P5 对齐与切换** | 全量回归（37.24 基线＋历史验单余项）＋性能／ANR 探针复核＋双轨发布与回退演练 | P4 出口 | 切换决策（见 §6）＋回退包就位 |

> 阶段之间不许跳：P2 未过不进 P3，P4 未过不进 P5；每阶段结束都是一次“可交付、可回退”的检查点。

---

## 5. 每阶段验收标准

**行为对齐口径（总则）：** 以 37.24 成品为行为基准，不是以上游或 r156 的行为为准；凡现行包真机已证实的行为，重构包必须复现，差异即偏差。

**关键路径真机回归清单（各阶段按归属取子集，P5 全量）：**

1. 装机不闪退、能打开、能出数据（交付铁律“能用”三条）。
2. 首页站切换：在线站出数据、本地站出数据、采集大全设首站后重载出 `parseJar key=` 行（缓存毒化判据）。
3. 同一站连崩两次（中间重开也算），第二次走原链（日志 `merge SOE delegate persisted`）。
4. 特殊/ 下 7 包 8 站重扫口径；酷酷怼回环代理走原生播放器。
5. 本地重扫、生成文件、站源框删／移、管理中心测活、编辑器自检、历史回滚各走一遍。
6. 搜索全选／导航排序／TMDB 手动匹配各走一遍；对话框几何探针四行齐出、根复算口径一致。
7. new_log 上传：真崩溃走原链时 MuseBD-logs 出现 issue（被吞的 SOE 不上传，不作判据）。
8. 慢站与 ANR：ANR 探针（若 §9 第 3 项定为并入重构）与 37.20 看门狗 E3 口径复核。

**静态复核与运行时校验的分工（smali 门禁的源码版）：**

- 静态：编译门禁（lint／构建警告清零口径）、依赖版本冻结复核、新增分支极性复核（smali_branch_polarity_gate 的源码等价物：条件分支逐条核）、API／权限清单复核。
- 运行时：37.3 教训的源码版——静态审不出的 VerifyError 类问题，改为构建期字节码校验＋启动回归＋关键路径真机回归覆盖，不以“编译通过”代替“跑通过”。
- 每阶段复核报告与施工回单分离（工部自查、刑部复核、主控亲验三路保留，亲验仍逐条核改动指令）。

---

## 6. 改包线与重构线的关系（利弊，不定案）

> 单线铁律（2026-11-01 定：每个新版一律在最新已发版树上改）在重构期间的适用：**在切换点之前，smali 线仍是唯一交付线；在切换点之后，源码线成为唯一交付线；任何时刻只许一条线出包，绝不两条线各出各的包让用户分不清。**

| 方案 | 做法 | 利 | 弊 |
|---|---|---|---|
| **S1 停线** | 改包线封存（只留 37.24／37.8 作回退），全力重构 | 无双线漂移；重构不受插队打断 | 重构期间用户无新版；ANR、Box 队列全部顺延 |
| **S2 并行（只出阻断修）** | 改包线只出阻断级修复（如启动崩、数据全空），其余全进重构 | 用户不断档；重构线干扰最小 | 阻断修仍须在 smali 线施工、且须同步记入重构清单（否则切换时丢修复） |
| **S3 并行（照常出小版）** | 改包线按原节奏出小版，重构线同步推进 | 用户体验最连续 | 双线漂移风险最大；每出一版都要做一次“smali 改动→源码清单”的同步，同步漏了就是切换时的行为回归 |

**切换点定义（三种都适用）：** P5 全量回归通过＋双轨发布观察期通过（观察期长度用户定），才切换；切换后 smali 线封存为只读档案，不再出包。
**回退条件：** 切换后真机出现 P5 清单外的系统性回归（启动崩、首页全空、站源全丢任一），立即回退到切换前最后一版 smali 包（37.24 或其后的阻断修版），重构线回炉，不带病硬撑。

---

## 7. 风险与回退

| 风险 | 缓解 | 回退 |
|---|---|---|
| **行为漂移**：smali 语义反推成源码时走样（寄存器、分支极性、缓存时序、trying-marker 与缓存毒化这类时序语义最易丢） | 每模块以 37.24 行为为准绳＋链路核查单（整路捋一遍规矩的源码版）；时序类模块（Loader、Handler、缓存）先出链路单再写代码 | 该模块回炉重做，不拖整阶段；阶段出口卡住不放行 |
| **工期失控**：盘点 18 项看着不多，但 VodConfig、Vesper、管理线三块都是千行级 | P0 冻结清单＋分阶段出口卡点；范围只许砍、不许中途加（新功能另立项） | 砍范围：先保 P2 核心链＋P5 切换，P3／P4 的非核心项可后移，但须用户点选 |
| **底本选错**：选了才发现亲缘不对（上游漂移、r156 发散裁不干净） | P0 设“底本验证关”：底本干净构建＋核心类对照抽查（VodConfig、LocalSourceHub、PyLoader 三处）不过即换底本，P0 内换底本成本最低 | P0 内换底本；P0 之后换底本须用户重新点选并重排工期量级 |
| **签名／包名／版号断档**：重构包无法覆盖升级已装版 | P1 骨架阶段即以 testkey 签名＋同包名出包并做覆盖安装实测，断档即 P1 不过 | 不切换；smali 线继续出包 |
| **云端构建链断档**：Gradle 云端工作流跑不通（apktool 工作流不能直接复用） | P1 即建 Gradle 云端工作流并跑通重复出包，跑不通不进 P2 | 暂缓切换；smali 云端线保留到 Gradle 链跑通为止 |

---

## 8. 工期量级（量级，非承诺）

> 以下只是量级估计，依据与不确定性写明，**不许当成工期承诺读**。

- **依据：** 改动面＝489 个 Muse* 类＋12,000 行级 VodConfig＋13 类 LocalSourceHub＋管理线三项完整规格＋表现层全套；参照物＝.31.90 单模块（LocalSourceHub）移植＋接线的体量、37.x 系列单功能批的体量、以及 37.24 四件合批的施工＋三路＋云端出包周期。
- **量级：** 以单线串行施工计，P0＋P1 约数周级；P2＋P3 约以月计；P4＋P5 约数周到月级；**全程约数月级**。并行加人、砍范围（§7）、或底本选 B（r156 直用）可压缩，但压缩幅度在 P0 冻结清单前无法量化。
- **不确定性来源（按影响排序）：** ① 底本选择（A／B／C 的工作量差主要在 Vesper 移植与裁剪两处）；② 行为漂移的返工次数（时序类模块最不可测）；③ 真机回归的轮次（用户实测反馈周期）；④ 改包线方案（S1／S2／S3 对重构线的干扰程度）。
- **不承诺的原因：** 工期精确数字需要 P0 冻结清单＋底本验证关的结果，现在给数字就是编造。

---

## 9. 待用户定的决策点清单（列出来，不替用户定）

1. **底本（已定）**：C 混合（FongMi 上游作底＋r156 只作 Vesper 参照，用户 2026-11-05 09:30 点选）。
2. **改包线**：S1 停线／S2 只出阻断修／S3 照常出小版（见 §6 利弊）。
3. **先后关系**：ANR 修法（A＋C 同批，ANR_FIX_PLAN_20261105.md）与 Box 队列（BOX133_DIFF.md 价值序：本地服务器、直播＋EPG＋回看、追剧 Follow、TMDB 全客户端、蓝光导航、Anime4K、音乐播放页、DLNA……）与重构的先后——三个选项：① 先修 ANR、再重构、Box 排重构后；② ANR 并入重构（P2 核心链里做）、Box 排重构后；③ 重构优先，ANR 与 Box 全排重构后（重构期间 ANR 只留探针）。
4. **切换方式**：双轨发布观察期（长度）／直接切换；观察期内的回退触发条件是否按 §6 执行。
5. **范围**：全量重做／先核心链（P2）后表现层（P4）分批切换（分批的中间态＝核心链源码化＋表现层仍 smali 是否可接受，须单独立项说明）。
6. **回退包保留**：37.24 与 37.8 是否作为切换后的长期回退包保留（保留位置与保留期）。

---

## 附：本方案的证据与未核实清单

**已核实（本轮 survey）：** r156 树结构与规模（38MB、612 Java、模块表、applicationId／vc／版号、LocalSourceHub 4,017 行、VodConfig 441 行、chaquo requirements 在位）；现行树规模（30,776 smali、Muse* 489、LocalSourceHub 13 类、classes5 7,142 零差异）；37.24 成品账目与云端 release；ANR 方案 A＋C 与链路单；Box 价值序。

**未核实（P0 补核，不得当成结论）：** FongMi 上游 mobile flavor 的构建配置与现行底包的版本差；r156 与 MuseBD 的 UI 差异逐项；上游 5.5.6 之后是否漂移；Gradle 云端工作流在现有私有仓的跑通情况。

> 本方案文档落盘：`~/workspace/apkwork/refactor_plan/REFACTOR_PLAN.md`。回单先给主控核，核后发用户过目；施工等方案过目点选后另派。

---

## 附补：工作地点修正（用户 2026-11-05 09:18 令，主控补记，非规划原稿）

- 本方案原稿出自规划轮（中书省回单在用户改令前已落盘），原稿默认工作地点为本地工作区；用户随后改令：**直接在 GitHub 立新库改，所有重构全放在 GitHub 那边**。本节为该令的修正，效力覆盖原稿中一切与工作地点相关的默认表述。
- 新库：`yuchangquan6666/museNBD`（private，2026-11-05 建，原名 MuseBD、同日用户令改名，https://github.com/yuchangquan6666/museNBD）。本方案文档已同步推入新库根目录 `REFACTOR_PLAN.md`。
- 此后规则：源码工程、分支、提交、构建、发布都在新库里进行；本地工作区只做中转核查，不再是改动落盘地；新库与现有云端出包线（`apk-cloud-build`，apktool 路）的关系（Gradle 工作流落哪库、切换前双线如何分工）在 P0 定盘、P1 骨架阶段落定，在此之前不擅自定。
- 其余章节（底本倾向、盘点、阶段、验收、风险、工期量级、决策点）不受本节影响，仍以原稿为准。

---

## 附补二：新工程定位（用户 2026-11-05 09:26 令，主控补记，效力高于 §1 相关非目标）

- 新工程版本号 **1.0.0.0**，一切从零开始。
- **不与 MuseBD 干扰、可共存**：新应用与 MuseBD 是两个独立应用，可同时安装；包名用户 2026-11-05 09:29 已定：`com.muse.android.NBD`（与 `com.muse.android.BD` 不同，可共存），数据与配置各自独立。
- 本节效力：§1 中“不改包名、不改签名、版号下一号必须大于 538”三条非目标作废（那是“重建 MuseBD”的前提；新定位是“新建独立应用”）；签名不再受覆盖升级约束（P1 定）；§6 的“切换点／回退到 MuseBD”概念作废——新应用无切换、无回退到 MuseBD 之说，MuseBD 线独立继续，两线互不干扰。
- 盘点（§3）仍为准，用户 2026-11-05 09:30 已确认：**功能紧跟 BD**——从零开始仅指新应用、新版号线，功能不是从零；盘点里的能力全部重做、与 BD 对齐，此点不再存疑。

---

## P1 已定（2026-11-05 用户定，P1 开工时追加；本节优先于 §4 旧口径）

用户 2026-11-05 10:46 令“按推荐 NBD P1定”，以下六项即为已定决定（用户可 veto，执行中不得擅自改）：

1. **AAR 路线**：向上游作者要 mpv／ffmpeg 的 AAR（保底本保真）；等 AAR 的同时 P1 骨架先做不依赖 mpv 的部分。Maven 补 stock media3 不是出路（MpvLibrary 只在作者的 mpvplayer AAR 里），不走这条。
2. **签名**：新建独立 key（新应用不受覆盖升级约束，不复用 MuseBD 的 testkey）。
3. **vc 起点**：1（新线独立，不与 vc538 混淆）。
4. **运行时分叉**：单体（与 MuseBD 一致，贴近 37.24 行为基线；拆六档独立 runtime APK 的事 P2 如需再议，不在 P1 做）。
5. **Python**：3.11（与 MuseBD 一致，保 py 源行为；上游的 3.10 不跟）。
6. **P1 出口口径（改写 §4 P1 行）**：原口径“骨架包与 37.24 同包名同签名、版号递增”与新工程定位（附补二：新包名、新版号线、签名不再受覆盖升级约束）冲突，作废；改写后 P1 出口（缺一不可）为：骨架包包名 com.muse.android.NBD、版号 1.0.0.0／vc1、新独立 key 签名、装机启动、云端可重复出包；零行为改动（相对 37.24 行为基线）。§4 风险行“签名／包名／版号断档”中“P1 即以 testkey 签名＋同包名出包并做覆盖安装实测”的对策同步作废（新应用与 MuseBD 共存，不做覆盖安装实测；改为共存安装实测）。

附：P1 入口调整——P0 构建门（mpv／ffmpeg AAR 缺口）未过不阻塞骨架先行；但骨架包“完整出包”仍以 AAR 门通过为前提，mpv 依赖的编译部分为 AAR 门后项，不得用空壳 AAR 蒙混（VerifyMpvNativeTask 双 ABI 真实 ELF 校验过不了空壳）。P5 的“切换”语义按新定位（共存）待后续重述，不在 P1 改。

补充（2026-11-05 10:54 用户定，ElderTV 清单过目时）：⑥ 壳内原生 Crypto 的验收随 P1 骨架一起验，不另起一版——P1 出口追加一项：Chaquopy requirements 含原生库（pycryptodome／cryptography），骨架验收含原生 AES 可用检查；该项不单独立项、不另起一版。

---

## 附补三：杜比视界＋LUT 预设改走 NBD 源码线（用户 2026-11-05 21:20 亲定，主控补记）

- 决定：杜比视界（DV）与 LUT 预设两项，**不走 MuseBD smali 线，改走 museNBD 源码线**。依据：对照报告 `~/workspace/apkwork/dv_lut_20261105/DV_LUT_DIFF.md`（2026-11-05，燃神 webhtv 5.6.0-beta → 我方 tree_3731）。
- MuseBD 线：37.x 不再给这两项占版号（37.36 空出）；37.33（MPV 黑屏修法）／37.34（webhtv 两项移植）／37.35（播放诊断＋swap 门）的排布不变。
- **杜比视界 → P2 区域（播放器核心链），新功能立项（不属 §3 行为对齐盘点）**：在 NBD 里它不是 smali 移植，而是源码实现——Exo 转换器 `DolbyVisionP81ExtractorsFactory`（P7→P8.1／HDR10 四档）＋GPU 渲染器 `ExoDv5*`＋原生 `libexo_dovi_renderer.so` 构建＋Maven 依赖 `exoplayerhdrutils:0.4.0`；MPV 侧 DV7（链路 C，`dovi_rpu` BSF／`dovi_split`）随 webhtv P2 路线从上游接，不再单独立项移植。许可证：hdrutils MIT 已证实；libplacebo LGPL 静态链接、webhtv GPL 复用口径与 P2 许可证待定项同一批定。量级参考（smali 线口径）：Java 约 2500–3500 行，包体积约 ＋10MB；NBD 源码线量级以 P2 实施时重估为准。
- **LUT 预设 → P4 区域（表现层／效果功能），新功能立项（不属 §3 行为对齐盘点）**：8 文件 lut 包（`LutStore`／`LutSetting`／`LutCubeParser`／`MpvLutShaderFactory`／`LutEffectFactory` 等）＋13 个 .cube 预设（可精选 5–6 个减体积）＋5 个偏好键＋`playerLut` 入口 UI。EXO 一半复用 Media3 `ColorLut`（NBD 底本自带），可早于 MPV 一半；MPV 一半是上游 webhtv 已有的 `MpvLutShaderFactory` 能力，随 P2 的 MPV 用户 shader 能力走，不再是移植落点问题。
- 前提：两项均在 **P1 出口之后**才进；P1 出口口径不受本节影响。
- 依赖：DV 链路 C 与 LUT 的 MPV 一半依赖 P2 的 MPV 原生构建与 webhtv 采用成果；DV 链路 A／B 依赖 P2 核心链的 Exo 渲染器建厂；LUT 的 EXO 一半只依赖 P4 与 Media3 `ColorLut`。
- 对照结论改写（NBD 语境）：
  - DV 对照结论“能搬但量大、近期不值、暂缓”是 **MuseBD smali 线口径**（smali 约 8000–12000 行＋新开 NDK 链），在 NBD 语境下作废，改写为“P2 区域立项、P1 出口后进，实施量级 P2 时重估”。但对照的收益提醒仍有效：有硬解的机子本来就能播 DV，NBD 上的收益同样集中在无硬解机型与 P7 双层片。
  - U3（拿真 DV7 双层片在 37.31 上试播）从“DV 立项依据”降为**背景参考，不再卡 NBD 排期**（NBD 播放器栈与 MuseBD 不同，37.31 的试播结果不能直接当 NBD 的立项依据）。
  - U1（我方 MPV 是否接受用户 shader）在 NBD 语境下改为 **P2 验证项**（随 webhtv P2 的 MPV 原生构建与用户 shader 能力验证）。
  - LUT 对照结论“能搬、值得排队”在 NBD 语境下不变，落点由“可与 37.34 同批议”改为“P4 区域、P1 出口后进，EXO 一半可先行”。
  - 其余存疑（U2 libdovi_android.so 是否随 AAR 来、U4 克隆版本差、U5 许可证、U6 音画不同步、U7 extension renderer mode）随各自落点带入 P2／P4 实施时重核，见 DV_LUT_DIFF.md §4。
- §1 补充说明：本节两项是用户另行点选的新功能，不属于“重构只求行为对齐”的 §3 盘点；§1“不借重构之名做新功能，另立项”一条按本节执行——即这两项就是另立的项，记入路线图但不混入 §3 对齐清单。
