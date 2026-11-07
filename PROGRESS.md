# museNBD 工程进度日志（供每小时播报读取）

> 工程定位（用户已定）：独立新应用，与 MuseBD 共存互不干扰；包名 `com.muse.android.NBD`；版号 `1.0.0.0`、一切从零开始；功能紧跟 BD；底本方案 C（FongMi 上游作底，r156 只作 Vesper 参照）；全部工作在本库进行，本地工作区只做中转核查。
> 本文件只记进度与阻塞，不作产品决定；决定权在主控／用户。

## 当前状态（2026-11-05，P0 回单时）

**P0 未完全过：文档、导入、工作流已成，底本干净构建被外部 AAR 缺口阻塞，无 APK；按红线，P0 出口未过、主控未确认前不进 P1。**

| P0 项 | 状态 | 证据 |
|---|---|---|
| 底本定案（方案 C） | ✅ 已定 | FongMi/TV fongmi 分支 HEAD `d45b53ac58e76ffd84b26711b6d7cbb0cd23ee1f`（2026-11-04） |
| 底本快照导入 | ✅ 已入仓 | 提交 `c792feb`（1,361 文件；上游顶层 README 因同名冲突暂缓，另存为 `docs/upstream-README.md`） |
| 构建工作流 | ✅ 已建并跑到编译阶段 | `.github/workflows/build-base.yml`（当前 `eee353f`）；4 次运行，见下 |
| 底本干净构建出包 | ❌ 阻塞（产品输入缺口） | 第 4 跑 `41952970050` 倒在 `:app:compileMobileDebugJavaWithJavac`：94 个源码文件 import `androidx.media3.*`（含 `MpvLibrary`），但无 media3 依赖声明、仓内只有 hook／tvbus 两个 AAR；mpv／ffmpeg AAR 是作者本地 git-ignored 输入，云端无合法来源 |
| 改动盘点冻结 | ✅ 已冻结 | `P0-CHECKLIST.md`（19 项：第 0 项＋第 1–18 项） |
| 行为基线＋回归清单冻结 | ✅ 已冻结 | `REGRESSION.md`（37.24 基线＋§5 的 8 条；真机回归本身须用户手机实测，P0 只冻结清单） |
| 工具链钉死 | ✅ 已钉死 | `TOOLCHAIN.md`：JDK 21、Gradle wrapper 9.7.1、AGP 9.4.0、Chaquopy 17.2.0、SDK 37／37／24 |
| 签名方案 | ⏳ 建议已给、未定 | 倾向新建独立 key（新应用不受覆盖升级约束），由主控／用户定 |
| 新 vc 起点 | ⏳ 建议已给、未定 | 建议 vc 1（新线独立，不与 vc538 混淆），由主控／用户定 |

## 工作流运行记录

| run | 结论 | 倒在哪一步 |
|---|---|---|
| 41950471839 | failure | setup-android 默认装已下线 `tools` 包（工作流问题，已修） |
| 41951121296 | failure | runner 预装 cmdline-tools 无 `platforms;android-37`（工作流问题，已修） |
| 41952742706 | failure | 仓库无裸 `android-37`，只有 `android-37.0`／37.1／37.2（工作流问题，已修） |
| 41952970050 | failure，但已跑进 Gradle 编译 | SDK、签名配置全部 success；Gradle 2 分 48 秒、27 个任务后编译失败（产品输入问题，见上） |

另：即使编译通过，第二层关卡 `VerifyMpvNativeTask`（校验两个 AAR 内双 ABI 真实 ELF）仍在等 AAR；空壳或拼凑的 AAR 必然验不过。

## 待定／待解（按归属）

- **Blocker（P0 门）**：mpv／ffmpeg AAR 来源——路线二选一：① 等上游作者提供 AAR；② P1 另定 media3 替代方案（注意：从 Maven 补 stock media3 救不了，`MpvLibrary` 只存在于作者的 mpvplayer AAR 里）。定夺前工作流再跑也只会重复倒在同一编译错误，不再空跑。
- **P1 开工前须改写**：方案 §4 的 P1 出口口径（“骨架包与 37.24 同包名同签名”）与附补二（新包名、新版号线、签名不再受覆盖升级约束）冲突，P0 无权改方案，归主控改写。
- **P1 前置决定**：运行时分叉路线（拆 runtime APK vs 单体）未定；Python 3.10（上游）vs 3.11（MuseBD）未定；ijk 来源未核实；上游路由器对应类未定位；Task／线程池对应未核；第 9–12、16–18 项落点细节待 P3／P4 前核；非 Muse 命名改动规模未计数；MuseBD 自身 Gson 确切版本未钉死（以上游 Gson 2.14.0 实测为准）。
- **真机回归**：每阶段均须用户手机实测，沙箱与云端无法代验；底本包“可装机启动”亦同理——云端出包成功只证明编得过，不等于装机能启动。

## 依据文件

- 方案：`REFACTOR_PLAN.md`（本库根目录）
- 调查：工部上游调查（本地 `~/workspace/apkwork/musenbd_p0/UPSTREAM_SURVEY.md`）
- 冻结文档：`P0-CHECKLIST.md`、`REGRESSION.md`、`TOOLCHAIN.md`（本库根目录）
- 底本快照：提交 `c792feb`（来源 FongMi/TV fongmi HEAD `d45b53a…`，tarball 54,618,409B）

## P2 进展 — G6（2026-11-07，工部）

- 底本：p2-webhtv `3827b13`（G4 入库）；G5 CI run 42305309320 FAILURE，唯一错误 `MediaItemFactory.java:13: cannot find symbol — import androidx.media3.datasource.IsoUri`（121 错 → 1 错）。
- 本轨三件事（同批，不拆轮）：
  1. **IsoUri 手写类并入 mpv AAR**：G3 手写类 `work/g3/handwritten2/androidx/media3/datasource/IsoUri.java` 原文（825B，sha256 `96d668ef…`，仅 import `android.net.Uri`）编入 `lib-mpvplayer-release.aar`，classes.jar 201 → 202 类，其余 201 类逐字节不动，8 个 `.so` md5 不动。新 AAR 100,709,748B（+514B），sha256 `f8c3a24150884d56ca9caaeec3292b131ad3fd00c3c28aa9f61e8551438b719b`。不编 fork datasource AAR（fork 全树 0 命中），不改 app 引用，不另立小 AAR。`iso_edition_index` 编码假设未经真机验证，编译过 ≠ ISO 功能通。
  2. **T1 media3 exclusion**：6 个保留 stock 声明（dash／hls／rtsp／datasource／datasource-okhttp／session）各加 5 条 exclusion（common／exoplayer／ui／extractor／effect）。POM 实证（Google Maven 1.11.0）＋本地解包精算：无 exclusion 时 6 声明 transitive 带回 stock common／exoplayer／extractor 共 **1,741 个重复类**（同名全量 1,830）；exclusion 按模块收窄，不用 blanket group exclude，container／datasource／decoder／database 无 fork 替代品、继续走 stock Maven。
  3. **T2 ndkVersion**：`app/build.gradle` 的 `android{}` 内加 `ndkVersion "27.3.13750724"`；workflow 的 Pin NDK 步骤保留作 CI 侧断言。
- 提交信息：`G6: IsoUri into mpv AAR + media3 exclusions (T1) + ndkVersion 27.3.13750724 (T2)`。
- CI run id 与结论、出口 6 条逐条判定：见工部回单 `~/workspace/apkwork/musenbd_p2/work/g6/BUILD_G6.md`（不入库）。

## P2 进展 — G7（2026-11-07，工部）

- 底本：p2-webhtv `5dae317`（G6 入库）；G6 CI run 42311426170 FAILURE，新错误仅 1 条——`ExternalFont.java:379: IOException never thrown`（fork-exoplayer 的 `LibassFontFile.getFamilyName(File)` 不声明 throws IOException，javap 亲证全程无文件 I/O；G5 的 IsoUri attribution 错曾遮蔽此条）。
- 本轨三件事（同批，不拆轮）：
  1. **ExternalFont :379 改一行**：`app/src/main/java/com/muse/android/NBD/player/subtitle/ExternalFont.java:379`，`catch (IOException | RuntimeException e)` → `catch (RuntimeException e)`。`import java.io.IOException` 保留（同文件 14 处他处在用）；`:206 requireFamilyName` 调用点不动；RuntimeException 分支保留。不碰 fork AAR，不碰其它文件。编译过 ≠ ISO 功能通（`iso_edition_index` 编码假设未经真机验证，真机另验）。
  2. **D2 workflow 注释同步改**：`.github/workflows/build-base.yml` 的 Pin NDK 步骤注释以 `app/build.gradle:46` 为准改写——app 已在 G6/T2 声明 `ndkVersion "27.3.13750724"`（AGP 侧钉死点），workflow 步骤只是 belt and braces 的第二道保险，不再称“app 无 ndkVersion”“唯一钉死点”。
  3. **D3 归因收敛（文档层）**：NDK 28.2 浮动安装的归因收敛为“配置期发生的浮动安装，时序上紧跟 `:nodejs` 配置，请求方未证实”（G6 回单称“安装源是 `:nodejs` 子工程的配置期行为”只有时序证据）。D3 根治调查（查配置期 NDK 请求来源）另立调查项，不在本轨做。
- 提交信息：`G7: ExternalFont catch fix + workflow comment (D2) + NDK attribution convergence (D3)`。
- CI run id 与结论、出口 6 条逐条判定：见工部回单 `~/workspace/apkwork/musenbd_p2/work/g7/BUILD_G7.md`（不入库）。
