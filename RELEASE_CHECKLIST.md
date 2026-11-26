# museNBD Runtime 发版检查单

- 性质：runtime（mpv／python／nodejs／quickjs／thunder／bdj）每次发版时逐项打勾的检查单。
  发版人发版前逐项核对，任一项未过即不发版；发版后把本单随发版记录存档。
- 适用范围：只管 runtime APK 的发版；宿主 APK 的版号／vc 另走宿主发版流程，
  与本单的 runtime versionCode 不是同一个数字，不得混用（宿主新线 vc 起点见 `TOOLCHAIN.md` §7，
  那是宿主的 vc，不是 runtime 的 vc）。
- 依据：`NBD_PORT_PLAN_20261125.md` §2.3（版本号坑）、§3.1 路线 A、§4 P1-B。
  本单由 P1-B（2026-11-25）新建；后续改动须另记修订，不许悄悄改条目。

## 一、versionCode 铁律（每次发版必过）

- [ ] 本次发的 runtime，其 versionCode **严格大于**上一已发版的 versionCode（至少 +1）。
  等于上一版不算升版，只升 versionName 不算升版。
- [ ] 判定依据已核对：`app/src/main/java/com/fongmi/android/tv/model/ModuleViewModel.java:307`
  `boolean newer = asset != null && asset.optLong("versionCode") > code;`——
  客户端只在目录 versionCode **严格大于**已装 versionCode 时才认有更新；
  等于已装版时不提示、不更新。
- [ ] 新 versionCode 已写进构建参数（mpv 为 `-PtvMpvVersionCode=<新值>`，
  其余模块为 `-Ptv<模块>VersionCode=<新值>`，见 `runtime/build.gradle:22`），
  不是只改了 versionName、不是只改了代码没改参数。
- [ ] 新包 `assets/runtime.json` 里的 `versionCode` 与构建参数一致
  （解包亲核，不只看构建日志）。
- [ ] 两 ABI（arm64-v8a／armeabi-v7a）同一次发的 versionCode 相同。

## 二、目录同步（versionCode 写进目录才生效）

- [ ] `runtime-catalog.json` 里该模块条目的 `versionCode` 已改为本次新值，
  且与新包 `assets/runtime.json` 里的 `versionCode` 一字相同。
- [ ] 目录里该模块的 `size`／`sha256` 已按新包重填（与新包实测值一致），
  目录的 `versionName` 与新包一致。
- [ ] 目录更新后，客户端能拉到新目录（目录 URL 与 release 资产对应，
  见 `P0-CHECKLIST.md` 运行时分叉一节与方案 §1.5）。

## 三、发版后验证（已装旧版的机器必须收到更新）

- [ ] 在一台装有上一版 runtime 的机器上验证：打开模块检查能看到新版更新提示
  （只在新装机器上验通过不算过——新装机器没有“旧版收不到更新”这个问题）。
- [ ] 新版 runtime 安装后，`runtime.json` 哈希自洽（文件哈希与包内实测一致），
  播放／加载功能按该模块验收走一遍。

## 四、教训与实例（发版前重读一遍）

- 教训（2026-11-25 方案 §2.3）：11-07 旧 runtime 与 11-21 新 runtime 同为
  vc 1／versionName 1.0.0.0，内容完全不同（libmpv `g23836c1dd` vs 无哈希的 `f6f5610d`），
  但因 versionCode 相同，**已装旧版的机器收不到更新**。旧账无法追溯修正，只能向前升——
  此后任何一次发版都不得重用已发过的 versionCode。
- 实例（P1-A，执行中）：mpv runtime `tvMpvVersionCode` **1 → 2**，versionName 仍 1.0.0.0。
  这是本铁律的第一执行例：只换 libmpv.so 也必须升 versionCode，否则已装 vc 1 的机器推不下去。
- 注意（P1-A 施工时须同步改，见回单）：`.github/workflows/build-mpv-runtime.yml`
  目前把版本定死为 `tvMpvVersionCode=1`（:126、:131）并断言 `versionCode == 1`（:154）；
  每次升 versionCode 都须同步改这两处，否则工作流会把新版打回旧号或断言失败。
  本单不改工作流，改工作流是发版施工方的活。

## 五、本单的使用方法

1. 发版前：发版人按 §一、§二逐项打勾，勾完才能上传 release 资产与更新目录。
2. 发版后：按 §三在已装旧版的机器上验更新提示，验过才算发完；验不过即回滚目录，
   不许只改包不改目录、也不许只改目录不改包。
3. 下次发版：把 §一第一项的“上一已发版 versionCode”填成上一次实际发出的值再核对，
   不得凭印象写；§四的实例行在每次发版后追加一行（模块、旧值 → 新值、日期），
   旧实例行保留不动。
