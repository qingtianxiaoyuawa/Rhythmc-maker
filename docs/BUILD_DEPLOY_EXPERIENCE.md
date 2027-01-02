# Build and deployment experience

## 2026-12-05 · 2.4.116 · owo-lib removal

- Baseline: `60b2c0f467dc458f5c70e92a8f370cf306079b50` (`2.4.115`), isolated worktree `codex/about-imgui`; the main workspace had protected pre-existing edits and was not used for staging.
- Removed the obsolete owo-lib screens and their stale callers; removed the Wisp Forest repository, Gradle dependency/property, and Fabric `depends.owo` entry. Updated `README.md` and `.docs/agents/domain.md` to identify the ImGui screen entry points and WebGUI HUD boundary.
- Verification: `gradlew.bat deploy --build-cache --offline --console=plain` on JDK 25.0.1; `BUILD SUCCESSFUL` in 1m 40s; `check` and regression tasks passed. Runtime dependency report contains no owo-lib/Wisp Forest entries. Built JAR metadata has no owo dependency or owo nested jar; version `2.4.116`; size 28,603,461 bytes; SHA-256 `816BDC4BE33A1D944EB8399B5ED9039FE5C3211397B8D54F9C48DB1B079C0C58`.
- Local stale owo-lib remapped cache entries (five files under the isolated worktree's `.gradle` and `build` directories) were removed; user-level Gradle caches were left untouched. Managed source-directory paths were unchanged by the build.
- Deployment: backed up `2.4.115` (SHA-256 `72264EBBAF35FC9763EEEA94A661AEC5D67BC545C0D1792490B4080D73896E8D`) and installed `2.4.116` into the configured Rhythmc 3.0 instance mods directory; target SHA-256 matches the build artifact and only `2.4.116` remains. No `javaw` client process was running at deployment time; the latest instance log predates the current artifact, so next-launch runtime verification remains outstanding.
- Tool limitation: minecraft-modding MCP unavailable; local source, Gradle resolution, and packaged metadata were used. A historical `replace-2.4.5` marker says `done` but its old destination no longer exists; it was not modified because it is unrelated to this release.
- Git: commit and push are performed by the current release workflow; record the resulting commit identifier in the task release record after the Git step.

## 2.4.117 · 目录迁移

- 基线为 `91152e5`（2.4.116）。按本地分包迁移 GitHub 主线代码，保留主线功能与 owo-lib 清理。
- 两次候选构建分别发现根包声明漏改、源码扫描回归仍使用旧路径；两次均回退候选版本，改正后验证，不降低任何断言。
- JDK 25.0.1 执行 `gradlew.bat deploy --build-cache --offline --console=plain`，37 秒成功；完整 `check` 通过，受管理目录未被构建改变。校验入口点、Mixin 类、模组 ID 和嵌套依赖，产物不含旧包或 owo-lib。
- 2.4.117 JAR 28,612,604 字节，SHA-256 `B7CFC68E6A71DFE3E8A7B7915CA466A0C189F357F9E3D2515C71D7F49F8C9AB6`。旧版 2.4.116 已备份，示例运行实例仅保留 2.4.117，部署哈希匹配。未启动游戏进行实机验收。

## 2.4.118 · 起始 Beat 提示与谱面备份

- 基线 `93eae5e` / 2.4.117。新增服务端确认的起始 Beat HUD；备份管理复用谱面库的 ImGui 列表和导入进度窗。
- JDK 25.0.1 执行 `gradlew.bat chartBackupRegression --offline --build-cache --console=plain` 成功（25 秒）：ZIP 元数据、跨世界独立副本、分数拍草稿、歌曲、RMA 和场景草稿往返通过；拒绝非法条目及不完整谱面，失败未发布部分数据。
- 发布构建：`gradlew.bat deploy --offline --build-cache --console=plain` 成功（1 分 9 秒），全量 `check` 通过。源码目录未被构建改变。产物 28,635,172 字节，SHA-256 `1B9928B1E079F193FFB7C261D5C41E627E3D85852614DFCCAB00B516BA936F25`。
- 替换时旧版 JAR 被占用，已校验 2.4.117 备份并启动最多等待 2 小时的替换脚本；记录 `replace-2.4.118-20261205-141238.json`（当前状态 pending）。未在游戏内实测菜单与 HUD。

## 2.4.119 · 官方判定框颜色

- 基线：Maker `bd017ee` / 2.4.118；官方参考为本地 `RhythMC-Charter-V2` 0.5.3-beta.2（调色板、拍点折叠和运行时换块）。
- 2.4.118 延迟替换已完成：`replace-2.4.118-20261205-141238.json` 为 `done`；本轮在替换前复验实际 JAR。
- 首次执行 `gradlew.bat deploy --offline --build-cache --console=plain`（JDK 25）时 Java 编译成功；新增回归因夹具预先创建了空 RMA，触发 `saveAtomic` 的旧包校验。未部署，已回退版本并改为在临时目录内使用未创建的包路径。
- 再次执行同一发布命令：`BUILD SUCCESSFUL`（37 秒），完整 `check` 和新增 `JudgeFrameColorRegression` 通过。`2.4.119` 由发布任务递增；构建产物 28,641,079 字节，SHA-256 `AA6FBCCB82450A2A48B0A28D1955D8219944A82ADFE0F5F527E491A6F9276036`，JAR 文件名、Fabric 元数据和版本文件一致。
- 部署状态为 `pending replace`：实例日志显示运行 `2.4.118`，旧 JAR 被 Minecraft 占用，已备份并校验。替换任务 `deploy-tools/replace-2.4.119-20261205-143834.ps1`（同名 `.json` 和 `.log`）最多等待两小时；不要把构建通过或提交成功等同于运行实例生效。
- 本轮只接入正式播放舞台的方块换色，不修改滚动播放或特效编辑器的原世界轨道；游戏内换色、跳拍和异步换场未实机验收。

## 2.4.120 · RhythMC 账户入口与浏览器登录

- 基线：Maker `229642c` / 2.4.119；参考官方 Charter 0.5.3-beta.2 的授权码 + PKCE、本机回环和 `/api/creator/v1/me`。账户卡和关于页共享仅客户端、仅内存的会话，不请求发布或离线访问权限。官网授权预检返回 `invalid_client`，需站方登记 Maker 的公开客户端、回调和 scopes，未借用官方客户端身份。
- JDK 25 执行 `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（1 分 2 秒），完整 `check` 与新增 OAuth/回环/头像/标题屏布局回归通过，受管理目录集合未变。产物 28,666,938 字节，SHA-256 `212D7F3719850F7BBF44721D8D4983C0CECEEDBAAE56067D145FDD29FF1C42FB`，JAR 与版本文件均为 2.4.120。
- 复验上一轮 2.4.119 待替换标记为 `done`、目标哈希与版本一致；已备份该版本，替换为 2.4.120 并校验部署目标。未启动游戏实测标题屏渲染或完成真实账户授权；站方登记通过后再联调。

## 2.4.121 · RhythMC OAuth 权限对齐

- 基线 `3acd131` / 2.4.120。登录申请与官方 Charter 一致：`openid profile offline_access creator:read creator:publish`。只扩大请求的权限，不新增刷新令牌持久化、作品列表或发布操作；登录页如实说明。回归中的旧只读 scope 断言更新为精确权限集，保留公开客户端与其余测试。
- JDK 25 执行 `gradlew.bat deploy --offline --build-cache --console=plain`，`BUILD SUCCESSFUL`（1 分 10 秒）；完整 `check` 及账户测试通过。2.4.121 产物 28,667,085 字节，SHA-256 `760C5C22B958127AB09838E95AC1ADCACAE7A066830C3EABBF1BA0B2121A3B66`。
- 2.4.120 已备份，本机 Rhythmc 3.0 实例已部署 2.4.121，哈希和包内版本均已校验；站点公开元数据公布全部五项 scope，但按实际新 scope 预检仍返回 `invalid_client`。未进行真实账户授权。

## 2.4.122 · 标题屏账户卡排版

- 基线 `3c7b523` / 2.4.121（用户本轮截图所示标题屏），只调整标题菜单里的账户卡；沿用现有点击、键盘焦点、头像、账户名和登录状态/ID。侧卡按菜单对齐，设固定高度；窄窗退为入口，完整名称/状态可悬停查看。文本用 GUI 原生整数坐标、原字号、不叠加阴影；不改变 OAuth 或关于页。
- JDK 25.0.1 执行 `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（2 分 31 秒），完整 `check` 与账户布局回归通过；受管理目录集合未变化。2.4.122 产物 28,667,347 字节，SHA-256 `059250C7E84FBC6043D8A32F6A44ECC7C1889AD2D19C3FB8A07A59AD1BAEC410`。
- 2.4.121 已校验并备份，本机 Rhythmc 3.0 已替换为 2.4.122，部署文件哈希与包内版本一致。未切换正在使用的游戏会话；实机画面对比尚未验证。

## 2.4.123 · 暂停 RhythMC Net 登录

- 基线 `1b35a65` / 2.4.122；保留标题屏卡片、离线玩家身份与关于页入口，统一标为暂未接入。停用登录按钮及启动入口，保留 OAuth 源码和权限定义，README 同步标注本版不可用。
- JDK 25.0.1 执行 `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（1 分 1 秒），完整 `check` 与账户回归通过；受管理目录集合未变。首次 JAR 探针因 `javap` 输出编码未匹配中文，改用 `-J-Dstdout.encoding=UTF-8` 后确认发布包里的启动方法直接返回，界面保留禁用提示，无需重编。
- 本机 Rhythmc 3.0 已备份 2.4.122 并部署 2.4.123，文件大小 28,666,636 字节，SHA-256 `01210AB08974A43DAE3C9A58802790C224DAF251D13D01364B90A6230B607EEE`，版本与哈希均已核对。未启动游戏实机验收。

## 2.4.124 · 多轨道编辑与试听验证过程

- 基线 `e39cd3c` / 2.4.123。使用隔离发布工作树；无已验收窗口重排，播放菜单保留两个原有选择并新增第三项。
- JDK 25，离线 `compileJava`：首轮失败为重赋值局部变量进入 lambda、imgui-java 的 `calcTextSize(String)` 不是静态方法；修正后 `BUILD SUCCESSFUL`（16 秒）。
- 定向 `trackEditingRegression` 首次失败：纯 JVM 测试引用原版 `ChunkPos` 触发未引导的 registry。首次 `deploy` 试用原版 `Bootstrap` 后在 Loom 裸测试 classpath 触发 `RegistryEntry.Reference#setRegistryKey` 包访问错误；版本恢复为 2.4.123，未部署。改为纯数值 `ChunkCell` 索引，世界线程再转换为 `ChunkPos`，不改变正式的区块装载路径。不使用原版 bootstrap 或删减既有测试来绕过失败。
- 改正后离线 `trackEditingRegression`：`BUILD SUCCESSFUL`（16 秒），同位坐标隔离、远区块范围、恢复范围、事件校验、默认速度、入场时序与 Hold 分组回归通过。
- 最终离线 `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（59 秒），完整 `check` 通过，106 项受管理目录无变化。2.4.124 产物 28717076 字节，SHA-256 `85616DD5E9A7E1D2C203E039D10CFA4C9E468A7FC89D6A9C664B244E2B3714AE`。
- 本机 Rhythmc 3.0 已备份 2.4.123 并替换为 2.4.124，部署 JAR 哈希及包内版本与构建一致。多人服、圆盘画面和大谱面远区块切换耗时未做实机验收；正式运行服应同时更新客户端与服务端。旧 RMCC 导出不含 Maker 入场预设。

## 2.4.125 · 轨道编辑器时间轴、切轨及官方入场格式

- 基线 `3aecd234` / 2.4.124，使用隔离工作树。保留特效编辑器原界面和播放行为，以本地 Charter V2 `0.5.3-beta.2` 源码核对预设和 RMCC 字段。切轨索引复用全量音符脚印，最多同时请求 24 个区块，跳过暂未就绪的区块，完成后后台按自动保存周期持久化选轨；不削减远区块范围。
- JDK 25，`gradlew.bat compileJava --offline --build-cache --console=plain` 首轮 `BUILD SUCCESSFUL`（14 秒）；追加工具栏后定向编译失败（9 秒），原因是 imgui-java 的 `calcTextSize(String)` 不是静态入口，换为现有特效编辑器使用的 `calcTextSize(ImVec2, String)`。
- `gradlew.bat trackPresentationRegression --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（17 秒）；通过普通滚动分轨、Hold 头尾、特效预览全轨、官方四预设采样、单音符覆盖、谱面快照及 RMCC 导入导出回归。
- `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（1 分 14 秒），完整 `check` 通过，107 项受管理目录不变。发布包 `rhythmc-maker-2.4.125.jar` 为 28,737,083 字节，SHA-256 `C953CA13EA292B9726498003F02F78E7BE5636A4F3A38090300372BA07D923B9`，文件名、`gradle.properties` 和包内 `fabric.mod.json` 版本一致。
- Java 21 Loom 客户端初始化资源与音频成功，日志识别 `2.4.125`；未进谱验证界面，也未验证大谱切轨耗时或双客户端远程服。官方自定义关键帧可通过 RMCC 导入并使用，未新增整套自定义关键帧绘制界面。
- 本机 Rhythmc 3.0 的 `2.4.124` 正被游戏占用，备份已校验。已启动有限期替换助手 `replace-2.4.125-20261205-225847.ps1`（2 小时），现为待替换；释放后验证新版哈希和包内版本再移除旧 JAR，不结束游戏进程。历史 2.4.5 记录为已校验完成，已被后续版本替代，不影响本轮。

## 2.4.126 · 轨道编辑器布局、预览与 HUD 对齐

- 基线 `f1dabf1` / 2.4.125，在隔离工作树修改。复验上次自动替换已完成，2.4.125 成为 Rhythmc 3.0 的当前部署版本。图二原文件截断，缩小预览成功恢复有效区域，确认旧布局的露底缝隙和手持物重叠。
- JDK 25，`gradlew.bat trackWorkspaceRegression --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（26 秒），覆盖时间轴全览、鼠标锚定缩放、拖动边界与播放头追踪。
- `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（1 分 3 秒），完整 `check` 通过；107 项受管理目录不变。无头 Chromium 对 HUD 做 180/245/360 物理像素测试，长中英文轨道名保持单行省略，并检查了卡片竖向裁切和横向溢出。
- Rhythmc 3.0 旧 JAR 2.4.125 已备份校验、移除；已部署 2.4.126，文件名、包内版本及源版本一致，28,747,397 字节，SHA-256 `D0A0CE5962724F236893831928F5A7A8DEAFD119188E6F32750AA67F1B2AF7FE`。轨道分拍状态扩展了 Fabric 数据包，远程端应同步升级。未做游戏内宽窄窗口对照和多人远区块实测。

## 2.4.127 · 轨道编辑与预览修正

- 基线 `5e38e56` / 2.4.126，隔离工作树。JDK 25.0.1 执行 `gradlew.bat editorRefinementRegression trackWorkspaceRegression trackEditingRegression trackPresentationRegression effectEditorPresentationRegression hudEventQueueRegression --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（31 秒），定向编译、区间重叠、跨通道批量原子性、实际缓动采样、中心等比裁切和既有回归通过。
- 发布构建 `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`；版本由 2.4.126 自动递增为 2.4.127，完整 `check` 通过，107 项受管理目录不变。
- HUD 快照只标记待更新，不随百分比清空；预览在 ImGui 底层遮住整窗原始帧，依据当前停靠中心等比裁切，两个编辑器相机、白框和播放头共用帧拍点。尚未实机验收拖动停靠分隔线、播放白框、Shift 滑条交互或多人切轨。
- 发布 JAR 28,757,019 字节，SHA-256 `459C90CD26422E6E20838386F5772D4F1C90C26D10D6DC9E8CBD9F605E728846`，包内元数据及源版本一致。Rhythmc 3.0 的 2.4.126 已备份校验，仍被游戏占用。首个替换进程缺少 `Get-FileHash`，改用 .NET SHA-256 后已验证替换助手 `replace-2.4.127-20261206-002013.ps1` 在运行；最多等待两小时，释放后验证新包再移除旧包。本次记录时为待替换。历史 2.4.23/2.4.25 挂起标记与本轮无关，未重启。

## 2.4.128 · 轨道时间轴与音符动态预览

- 基线 fd22561 / 2.4.127。JDK 25.0.1，离线定向 trackWorkspaceRegression、editorRefinementRegression、trackPresentationRegression、hudEventQueueRegression 通过，24 秒。原来预览仅移动判定白框并响铃；正式播放已有轨道和入场采样。
- 新增 editorNotePoseRegression（14 秒通过）：检验未保存轨道与已保存谱面隔离、速度积分、位移/旋转/缩放叠加入场采样、倒拖和单音符禁用。
- 发布：deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 1m 2s，完整 check 通过。
- JAR：2.4.128，SHA-256 CEE5C4DEB19761713946E8D514999DFD62A810FFBE33E2743946C4428C030D4E。实例旧 JAR 已备份、被占用；后台替换助手 PID 15976，replace-2.4.128-20261206-005306.json，状态 pending，最长 2 小时。 源码、资源、测试、docs、tools 的构建前后目录一致；未做游戏内交互、Sodium 大谱或多人实测。

## 2.4.129 · 实际播放区域的入场与轨道变换

- 基线 a213d03 / 2.4.128。实例的正式播放谱面 BPM 220、流速 2×、rise 提前 4 拍持续 1 拍；首次 stageEntranceRegression 在 38.18 格的动画中间帧按预期失败，旧正式窗口只有 25 格。未改动用户存档。
- 首轮修正后，stageEntranceRegression、holdPlaybackRegression、editorNotePoseRegression 离线通过（23 秒）。
- 扩展至 Minecraft 展示实体后，普通 JavaExec 初始化注册表因 Yarn 跨包方法访问抛 IllegalAccessError（12 秒），需从 Fabric 的开发类加载器启动实体探针。
- Fabric Knot 开发类加载器（无窗口、无用户世界）初始化真实 BlockDisplayEntity 探针通过，35 秒：出生位置、播放区坐标、回拖、速度、旋转/缩放 DataTracker 更新及插值时长；不是客户端画面验收。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 1m 36s；完整 check 通过。
- JAR：2.4.129，SHA-256 8FEE2EC34E0D6F261B0E496B7D4CBB911504ED82E89BCE9204C004A62C813627。实例旧 JAR 已备份、被占用；替换助手 PID 28300，replace-2.4.129-20261206-013741.json，状态 pending，最长 2 小时。 构建前后受管理目录无变化；未做 PCL 客户端实景或多人验收。

## 2.4.130 · 编辑器恢复原始谱面预览

- 基线 26bfc98 / 2.4.129，仅回退 a213d03 中的编辑器动态预览。对比 fd22561（2.4.127），客户端初始化、特效 Screen 和音符显示 Mixin 三个文件一致，无草稿采样、世界遮罩、模型包装/替绘注册残留。时间轴独立修正和服务端实际播放代码未变。
- JDK 25.0.1，trackWorkspaceRegression、editorRefinementRegression、effectEditorPresentationRegression 离线通过。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 1m 17s；完整 check 通过，包括正式播放真实展示实体的入场和轨道变换回归。
- JAR 元数据、文件名、版本源一致；包内无 EditorNotePreview 和内部类，StageNoteFrame 仍在。SHA-256 9CD7308018BACDA840280550A908AF4DE4C604A226E14549915683C85A21588B。受管理目录无变化。部署串行等待 2.4.129 替换完成；首轮启动检查早于日志创建，复核同一助手 PID 27168 存活及首条日志，无重复启动。replace-2.4.130-20261206-014122.json 状态 pending，最长 2 小时。未实机验收编辑器。

## 2.4.131 · 播放流动与音符池预热

- 基线 a5b534b / 2.4.130。首次定向编译失败（9 秒），原因是误用 PlaybackRuntime.rate()、一个隐藏音符调用点仍用旧的 recycle 签名。发布版本尚未递增。
- 改为从当前播放时钟取两 tick 抬前量（暂停无抬前），修复遗漏的调用点。compileJava、chartEntryHandshakeRegression、playbackDisplayInterpolationRegression 离线通过。
- playbackFlowRegression 离线通过（31 秒）。Fabric 注册表内的真实 BlockDisplayEntity 逐一复用 64 个身份，8 批就绪；部分失败释放与退出清理通过。原版 PositionInterpolator 模拟一次位置包延迟：旧 Z -39/-39 停住，新 Z -39/-38 连续推进；不代表实机 FPS。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 1m 49s；完整 check 通过。逐帧复用分轨位姿及距离，懒缓存音符落点；进谱密度估算仅用于实体容量，不覆盖播放的最新谱面。
- 已复验上版 2.4.130 完成部署。2.4.131 SHA-256 70E655E7C5D8B31A1AC3D583D5DCD8B6302918598FE95A22D9B46F089838E2AD。实例旧 JAR 已备份并移除，新 JAR 哈希与包内版本一致。 构建前后受管理目录无变化。未做 PCL 实景 FPS 或多人压测，编辑器预览未改动。

## 2.4.132 · 轨道输入无需回车

- 基线 7d5c9d5 / 2.4.131，保留原控件、布局及服务端播放。事件和入场参数更新草稿；分拍与全局音高等外部操作只在结束编辑时应用。JDK 25.0.1，定向 trackEditingRegression、editorRefinementRegression、trackWorkspaceRegression 离线通过。
- 原生 ImGui 1.86.1 无窗口输入探针：全程不按 Enter，逐字输入 16 后点击别处只提交一次；音高 125 按 Tab 只提交一次；精确值 -12.5 连续输入不退出。首次探针重复点击已由 Tab 聚焦的字段，未选中原值，修正为从别处首次聚焦后通过。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 2m 1s；完整 check 通过。
- JAR 元数据、文件名、版本源已校验；SHA-256 0D960F852DB096AE97D3409CC5B0C69A218D7B8EDBA05FEC718F9888AE0700D6。实例 2.4.131 被占用、已备份。首次启动检查早于日志落盘，复核同一替换助手 PID 28268 和首条日志，无重复启动；replace-2.4.132-20261206-095839.json 状态 pending，最长 2 小时。受管理目录无变化；未做 PCL 游戏内实机输入验收。

## 2.4.133 · 飞行倍率快捷键和事件提示

- 基线 a30348f / 2.4.132。按当前映射核对 Keyboard.onKey(long,int,KeyInput)，仅在无界面的可飞行状态处理 Ctrl+1～4。改为按下提示、重复不提示、普通数字不拦截；沿用事件 HUD。JDK 25.0.1 定向 compileJava、hudEventQueueRegression 通过。
- 针对生产处理函数的隔离探针验证四档实际 flySpeed 0.05/0.10/0.20/0.40、提示文字一致，以及长按、松开、普通数字、输入界面和不可飞行情况。未实机按键。
- 发布：外层命令超时，但对应 Gradle daemon-25692 实际完成 deploy，BUILD SUCCESSFUL in 3m 57s；完整 check 通过。已核实新 JAR，不重复递增版本。
- 已复验 2.4.132 完成替换；2.4.133 包内含 KeyboardMixin 与配置，SHA-256 4B0983AD2797939F0D431D39F420610D6D024F2C3CEE6B233ED4A7EBBB78E901。实例旧 JAR 已备份并移除，新 JAR 哈希与包内版本一致。 构建前后受管理目录无变化。

## 2.4.134 · 时间轴多选拖动与右键操作

- 基线 dfbabe8 / 2.4.133。相对鼠标按下时的选区计算吸附偏移，校验全部通道后整组移动，多选侧栏只读，复制和删除集中在事件右键菜单。默认新事件长度两拍，仍受下一事件和拍点上限约束。JDK 25.0.1 定向 trackEditingRegression、editorRefinementRegression、trackWorkspaceRegression 离线通过。
- 原生 ImGui 无窗口鼠标探针复用本轮时间轴/右键菜单代码：跨 X/Y 通道框选、四分拍吸附、碰撞整组保留、反向拖动、整次手势只记录一次撤销、右键保留选择/复制/删除、新建 13→15 Beat 均通过。未做游戏内目测。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 3m 23s；完整 check 通过。
- 2.4.134 SHA-256 2BCC59FCF119F65D9D7FF13B260CC69D0D10F10D9E0CCB274FAFD75605F85AB1。实例旧 JAR 已备份并移除，新 JAR 哈希与包内版本一致。 构建前后受管理目录无变化。

## 2.4.135 · 音符编辑器

- 基线 b1ecfdf / 2.4.134，更多选项第 4 格新增 note_workspace；只读轨道列表放在右侧属性上方。JDK 25.0.1，compileJava --offline --build-cache 通过，15 秒。
- 分批区块投影：在编辑涉及的旧/新区块复用有时间预算和回滚的切轨任务；不改活动轨道 ID，全部区块更新成功才提交音符数据。第二轮 compileJava 通过（9 秒）。
- noteWorkspaceRegression、noteEditingRegression、noteEditingPerformanceRegression、trackWorkspaceRegression 全部通过（23 秒）。新回归覆盖五类音符、不同轨道隔离、真实首尾/填充去重、分数拍及入场覆盖、跨区块足迹、多选原子失败、整组拖动/删除；原生 ImGui 鼠标测试验证框选、分拍吸附拖动和点击 Hold 长条。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 2m 23s；完整 check 通过。右键入口复用新按下 use 的拦截，瞄准方块或实体时也优先打开菜单，不放置方块。
- 2.4.135 SHA-256 56ECF37728A2FDE6E8A27185CF134178FE5F3FE443DE17E32EAE5B17D603B436。实例旧 JAR 已备份并移除，新 JAR 哈希与包内版本一致。 包内音符盒模型与 Minecraft 1.21.11 原版引用一致，编辑器及双向数据包类存在。构建前后受管理目录无变化；未做 PCL 游戏内实景、多人或实体回滚故障实测。

## 2.4.136 · 音符编辑即时反馈与位置时间轴

- 基线 01bc3af / 2.4.135。旧路径整个请求周期锁住编辑器、经历区块任务、落盘后整轨回传。原布局回归通过（33 秒），服务端局部写入、客户端队列、实体代理三个定向编译分别通过（27、8、9 秒），noteWorkspaceRegression、trackEditingRegression、editorRefinementRegression 通过（16 秒）。
- instantNoteWorkspaceRegression 定向通过（14 秒）：6500 音符普通单选本地拖动计算 p95 0.111ms、提交+行索引 1.613ms，原生 ImGui 滚动轨道 CPU 绘制 0.769ms。测试不包含网络、GPU 或写盘。验证固定标尺滚动后仍可定位、接壤 Hold 同行、加法缩放和并发撤销保护。
- 增量编辑使用独立协议能力标记；完成内存修改后回执，短延迟合并持久化。快照深拷贝保持谱面/拍分数字段，相对 6500 音符旧快照 JSON 往返，新的服务端写盘前独立快照 p95 2.609ms；原生与 noteEditingRegression 再过（17 秒）。
- 轨道滑条原生 ImGui 鼠标/键盘探针：Shift 点击仍为普通拖动、按 0.1 吸附；Ctrl 点击输入并保留超出面板范围的 12.35。按 MC 1.21.11 WorldRenderer 源码/字节码核对实体状态 hasOutline 在 updateRenderState 后进入描边合成，未在 PCL 实景目测。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 1m 51s；完整 check 通过。
- 2.4.136 SHA-256 4E49BB3DE96132D5BA46462981E9013C0E35C7DCE9FBE42F355260E0B458FD8A。实例旧 JAR 已备份并移除，新 JAR 哈希与包内版本一致。 构建前后受管理目录无变化；最终回归 p95 拖动计算 0.142ms、提交+行索引 1.860ms、ImGui CPU 绘制 1.011ms。未实测 PCL 画面、多人往返或 GPU 帧时。

## 2.4.137 · 批量编辑崩溃、入场 To 和 HOLD 拉伸

- 基线 343cb6b / 2.4.136。附件在 11:27:23 报 ImGui 帧尾窗口栈断言。旧版九轴滑条的原生鼠标探针复现首轴松手时 submit→index 将 bounds 置空，后续轴访问产生 NPE；断言是未退出 inspector 后的次生错误。2.4.137 将释放提交移至整组绘制结束后并确保窗口/禁用范围配对。首轮 compileJava 离线通过（9 秒）。
- 接入首尾手柄后，noteWorkspaceRegression、instantNoteWorkspaceRegression、holdPlaybackRegression 定向通过（14 秒）。
- 新回归首次 compileTestJava 失败（12 秒），测试引用 AffineTransformation 私有 IDENTITY，切换到版本公开 identity() 访问器，不修改游戏类可见性。
- 第二次新回归运行失败（28 秒）：合成谱面没有 Track 0，正式流速积分为零，没有产生被测的 Hold 填充。补建标准轨道，保留对实际播放填充数量和覆盖值的断言。
- 补齐 Track 0 后新回归通过（27 秒）。验证相对滑条松手至索引失效不崩溃、批量入场 To 分字段与 Hold 中间段、真实 BlockDisplayEntityRenderState 满亮且仅选中时有轮廓、HOLD 左右手柄/整体移动及端点限制。
- 扩展至 Y 可用/禁用两种选区及连续三次拉伸反向撤销，noteWorkspaceRepairRegression 通过（30 秒）。未改动用户存档或世界照明，尚未 PCL 实景目测。
- deploy --offline --build-cache --console=plain，BUILD SUCCESSFUL in 2m 14s；完整 check 通过。
- 2.4.137 SHA-256 8B89613833D2715BA6F59C32540892B5E23544F1B372CCA793986E798F399E34。实例旧 JAR 已备份、被占用；替换助手 PID 30868，replace-2.4.137-20261206-114527.json，状态 pending，最长 2 小时。 构建前后受管理目录无变化。

## 2.4.138 · 双版本特效编辑器

- 基线 931b85d / 2.4.137。复用同一 EffectEditorImGuiView、Dock 节点与预览传输。compileJava --offline --build-cache --console=plain 通过（24 秒），无新增受管理目录。当前会话无 Minecraft MCP，参考项目内源码与 Yarn/Fabric 编译类路径。
- effectClipsRegression 首轮通过（24 秒），覆盖变 BPM 标题、全息配对、药水结束、时间跨午夜、TextDisplay 多属性与损坏 layout 回落、原生 ImGui 属性面板。
- 完整 Dock 像素坐标探针首次尝试失败（14 秒）：直接启动 Minecraft Bootstrap 缺少 Fabric 运行环境；改为项目已有的 client Knot 测试启动方式。
- Knot 下原生 ImGui 双版本窗口像素位置、宽高对比通过（1280×720、920×517，1 分 18 秒），中间留有视口且时间轴在下方。未在 PCL 手动目测。
2.4.138 deployment: pending, SHA-256 24BD0EBEFD9C3ADAD9F04EF3217D7F5A01A78AE35FF01409C9ABD816741F44F3; original 2.4.137 archived. Marker: replace-2.4.138-20261206-125126.json.
- 完整 deploy/check 成功（3 分 5 秒）。实例旧 2.4.137 被占用，已校验旧版备份与 2.4.138 暂存 JAR；替换助手 PID 8976，最多等待 2 小时，先移走旧包再换入新包，不结束游戏进程。
- 提交 f57e705 已推送 origin/main。首次后台替换助手 8976 在改动实例前因 Windows PowerShell 缺少 Get-FileHash 退出；改用 .NET SHA256、绝对 pwsh 路径重启，PID 34884，实测标记 done。

## 2.4.139 · 特效片段的显示与关键帧操作

- 以 b3de35e / 2.4.138 为基线。只重排 2.0 属性，不改 1.0 Dock 或官方文件表达。首次 compileJava 失败（13 秒）：版本卡局部 x/y 与 Screen.render 鼠标参数重名，改用 mouseX/mouseY。当前无 Minecraft MCP，依据本地源码、绑定类路径和原生 UI 回归校验。
- 定向回归首次 compileTestJava 失败（11 秒），新的关键帧测试与旧布局测试局部变量同名；重命名为 firstKey，保留原布局比较。
- effectClipsRegression 通过（36 秒）：内部非网格拍点、拒绝首尾/条外/重复、拖动与裁剪边界、真实 ImGui 右键命中且不改变播放头、旧版布局坐标与编译导出。
- 可选隐藏 OpenGL 窗口使用项目字体和真实 ImGui draw data 产出检查图；回归通过（39 秒）。查看图后，2.0 单轨类型去除重复分类标题，选中长条补充关键帧提示，保留多轨类型分组。
- 首次 deploy/check 通过（2 分 38 秒）。交付前追加「左方形图标＋右名称」要求，保留已经生成的候选 2.4.139，仅对最终代码重新验证、打包，不重复递增版本。
- 左侧条目图标最终 remapJar + check 通过（2 分 25 秒）。追加药水结束要求，2.0 新建入口与兼容读取分开：旧独立清除保持，新增只由药水条尾生成；复用同一候选版本。
- 上一追加要求 remapJar + check 通过（2 分 24 秒）。最终明确清除模式复用默认 31536000000 毫秒（头部及等级关键帧），自然模式维持按变 BPM 计算剩余时长，并兼容识别旧有限时长的显式清除分组。
- 最终 remapJar + check 通过（2 分 24 秒），清除头部/关键帧时长、条尾选择目标、切回自然结束、旧 2.4.138 显式清除兼容和外部编辑回退验证通过。JAR SHA-256 E66DCDED66E38B6C84C621E241E049901CC815F3F04E0F60B711B4AA46012D69；部署 pending，替换助手 PID 29140，标记 replace-2.4.139-20261206-132124.json，旧版已备份。

## 2.4.140 · 共享效果的结束时机

- 基线 ba81808 / 2.4.139；示例实例起始仍锁住 2.4.138。先运行 effectClipsRegression，在实际保存路径复现相同药水第 6 拍提前清除，而另一条到第 9 拍。红灯（14 秒）。
- 药水重叠首轮修复定向通过（34 秒）；合并其他共享目标和长条内多属性关键帧后 compileJava 通过（11 秒）。
- 合并测试初轮失败（35 秒）：UI 鼠标探针的标题关键帧落在淡出段内，命中既有标题保护；缩短该测试夹具的淡出至 100ms，保留约束和断言。新增 2.0 六种单轨模型/迁移/禁复制回归。
- 针对药水/标题/时间/文字/隐藏范围/全局状态/脉冲、外部编辑回退、多属性关键帧白框命中与整帧拖动、六种单轨合并和 1.0 隔离的 effectClipsRegression 通过（36 秒）。
- deploy/check 完整通过（3 分 6 秒）。执行期间上次 2.4.139 替换已完成，复核哈希一致。2.4.140 构建 SHA-256 4ACFCD0FA174B1BAFB13970C1138F4576F9834D566B12C8D1823AFA1C5C7E9B8；部署 pending，助手 PID 33004，标记 replace-2.4.140-20261206-133600.json，2.4.139 已备份。真实绘制截图已确认菱形白边、长条没有同时选中、右侧同时显示同拍主标题和副标题。未启动用户 PCL 会话实测。

## 2.4.141 · 分隔行、初始属性与官方曲线

- 基线 78219bc / 2.4.140。核对工程内官方 StudioClip.Channel/Curve、Easings/EasingUtils 与 TimeFade。无 Minecraft MCP，使用本地源码与绑定类路径。首次 compileJava 失败（20 秒）：视图新增能力检查缺少 EffectClipFrames import，已补齐。
- effectClipsRegression 通过（38 秒）：新增隐藏轨道合并后仍保留实际全局掩码，禁止创建和拖动药水关键帧但可往返旧等级变化；核对 34 种官方曲线、同属性相邻区间及二次缓入中点。原生 UI 探针按新增分类行的实际高度命中。
- deploy/check 完整通过（2 分 47 秒）。原生绘制截图确认单轨也有分类行、点长条直接显示初始文本和淡入淡出分组。旧 2.4.140 已验证并备份；2.4.141 构建 SHA-256 C4D0EE8EBBB14E2EC979BFCD896806A5899748BB473DA43094709BD4DAEDF6BD；部署 pending，助手 PID 34108，标记 replace-2.4.141-20261206-135601.json。未在用户 PCL 会话目测。

## 2.4.142 · 设置中的制谱帮助

- 基线 0e6a9e7 / 2.4.141。依据当前注册命令、世界与编辑器输入处理及 EffectTextFormatter 撰写速查内容。初版 compileJava 通过（24 秒），根据用户明确更正，仅接入已有「设置 → 帮助」，保留原设置输入说明，谱面菜单无改动。
- settingsHelpRegression 定向通过（15 秒）：逐条比对示例命令名和服务端注册入口；16 个 & 代码与运行时文本解析器一致，验证样式重置例句；原生 ImGui 在 220/720 宽度绘制四个主题。确认 ChartMenuScreen 没有 diff。
- deploy/check 完整通过（2 分 30 秒）；构建产物 SHA-256 5FEC16F9182620EF5545C6004C2CE368E436CD39F346E86EAFC506DBFF9E3EDF，元数据版本 2.4.142，包含 SettingsHelpPage。2.4.141 已备份并校验；新包部署 done，替换助手 PID 36628，标记 replace-2.4.142-20261206-141554.json。未在用户 PCL 会话实机试用。

## 播放预加载需求统计优化

- 使用独立 worktree，从已发布的 68aa65c / 2.4.142 起步；另一个 worktree 的未提交 2.4.143 时间轴/BPM 性能候选已有独立构建，不能覆盖或直接纳入本次提交。当前没有 Minecraft Modding MCP；使用本地源码、Fabric/Yarn 编译类路径与 JDK 25.0.1。预加载和未借用预生成池的正式播放均调用 PlaybackDemandProfile.from。
- playbackDemandRegression --offline --build-cache --console=plain，旧版探针红灯：10 万音符＋2 万特效，顺序 10.738ms / 4,416,976B，乱序 72.159ms / 4,996,368B。预热 5 次、9 次取中位数；不等于进谱总时间或 FPS。新 worktree 首次生成 Loom 缓存，WorldEdit 源码映射提示缺少 Nullable，项目编译正常；预期失败来自分配回归。
- 精确替换预检发现原文件 EOF 无换行，第一次未写入源码，原探针仍红灯（7 秒）；核对原文件行数/方法后重新应用。
- 替换为有序双游标／乱序原始 double 数组后，playbackDemandRegression + playbackFlowRegression 通过（25 秒）。同一夹具：顺序 7.185ms / 160B，乱序 17.508ms / 960,256B；峰值仍为音符 33、特效 17。150 组随机差分、闭区间边界、ArrayList/LinkedList、无效拍点、原列表不重排以及 64 个实体分 8 次预热均有覆盖。
- 单独再次验证通过（12 秒），补充只含无效拍点与末尾逆序的退化用例。为避免两个 2.4.143 的不同 JAR，另外在本轮隔离目录复制已核对的 2.4.143 性能源码作组合 QA；没有修改、暂存或提交其原工作区。
- 组合 QA 构建（2.4.143 → 2.4.144，deploy --offline --build-cache --console=plain）包含 remapJar、check，全通过（2 分 18 秒），产物 SHA-256 687143040D530F1761656C7E93B6E4343DF9E77BA71E8DD757A2B15B7E237896。预加载同夹具顺序 5.914ms / 160B，乱序 15.958ms / 960,256B；已有时间轴/BPM 候选独立复核：2 万长条末段视口 410.93µs/帧，256 BPM 时长查询 1.53µs/次，2048 键与 0 键空闲面板分配都为 10,848B/帧。75 个受管理目录未变。组合包包含原工作区既有未提交源码，未代为发布这些源码或安装组合包；只提交本轮独立实现的预加载代码、用例和记录。

## 2.4.145 · 将独立导出物品并入谱面菜单

- 基线为已发布主分支 9cb70a4，界面基线取其 ChartMenuScreen、ExportChartScreen。使用独立 chart-export-menu worktree，Minecraft 1.21.11 / Fabric / Yarn；无 Minecraft MCP，依据本地源码、Knot 与 ImGui 原生探针验证。2.4.143 和 2.4.144 的不同候选产物已存在、未获合并确认，保留这两个版本与工作树；本轮使用下一未占用补丁号 2.4.145，不包含未提交性能草稿。
- 首次 chartMenuExportRegression：编译与旧物品定向处理、完整快照写 RMCC 检查均执行；原生 UI 探针在无 MinecraftClient 的 Knot/Fabric 测试环境构造 vanilla Screen 时 NPE（2 分 3 秒）。改为核对两种导航共用的 PAGE_LABELS 并在原生 ImGui 宿主中直接绘制导出页，不更改游戏 Screen 构造逻辑。
- chartMenuExportRegression 与 settingsHelpRegression 定向通过（28 秒）：仅清理旧 ID 的物品、更多工具栏原位留空且其他工具位置不动、完整快照写 RMCC、无谱面/有谱面/保存中状态原生 ImGui 绘制。导出整合不修改 Rhythmc3Exporter 或导出的目录/格式。
- deploy -Pmod_version=2.4.144 --offline --build-cache --console=plain 完整通过（2 分 27 秒），补充点击时校验谱面 ID 和维度不匹配即拒绝。唯一来源 gradle.properties 与 JAR 文件名、内嵌版本均为 2.4.145，75 个受管理目录未变。SHA-256 37429AB012F4A932125BE5B43177E2507CA508DC4A046F26D5404227DB552F4C；2.4.142 已备份，部署 done，替换助手 PID 35692，标记 replace-2.4.145-20261206-150756.json。未在用户 PCL 会话实机点按。

## 2.4.146 · 轨道速度空档及全谱 BPM 编辑

- 基线 59dc242 / 2.4.145。官方参考 TimingScreen、EditorSession.editTimingBpm、EditorChart 与 BpmRetime：新增点按网格吸附并保持后续秒数，覆盖同拍点不迁移拍位，删除至少保留一个点。无 Minecraft MCP，依据本地源码和现有 Fabric/Yarn 编译环境。速度最小复现 trackTempoRegression 红灯（9 秒）：120 BPM 下 2–4 拍 2×，第 4→5 拍实际移动 0 格、应为 10 格。
- 速度回归转绿（16 秒），保留原始导入轨道的官方零空档语义，只给 Maker 已编辑流速的轨道补 1×。首次接入 BPM 宿主 compileJava 失败（11 秒），未导入 ArrayList，改用该文件惯用的 java.util.ArrayList。
- 前一轮 UI/服务端定向编译与轨道回归通过（15 秒）。新覆盖测试首次在编辑器 Z 坐标断言失败（15 秒）：夹具错误地比实际 CHART_ORIGIN_Z 再偏半格，改为检查实际投影 -67。按用户追加要求，首拍隐藏基准取 chart.bpm，允许删完全部显式事件，首拍显式覆盖单独记录但不改元数据 BPM。
- 隐藏默认点及新增/覆盖/删除、2.0 特效归属、正式速度边界和 RMCC 重导定向通过（33 秒）。补充侧挂记录：首拍显式覆盖保持谱面 BPM；官方速度补段验证与 RMCC 内容完全一致才恢复为可编辑稀疏条。定向编译通过（13 秒）。
- 包含隐藏基准本地保存、首拍覆盖有/无 layout 的 RMCC 往返、外部修改回退、速度补段可逆和实际 ImGui 鼠标删除最后可见 BPM 的定向探针通过（11 秒）。BPM 重投影完成前阻止旧世界展示实体回写拍位；已打开音符窗口按节奏版本刷新。
- 完整回归首次失败（2 分 8 秒）：Java 格式化器扩展到未改动的命令注册 lambda，已有帮助注册断言依赖原声明格式。恢复字面量/注释/词法单元完全相同的原语句排版，不改既有回归；失败候选版本恢复到 2.4.145 再重新验证。
- 恢复无关排版后，settingsHelpRegression 与 trackTempoRegression 同跑通过（15 秒），既有帮助断言保持不变。发布前复核基线版本 2.4.145 和受管理目录。
- JDK 25.0.1 执行 `gradlew.bat deploy --offline --build-cache --console=plain`：完整 check 与打包通过（2 分 8 秒）；自动递增 2.4.145 → 2.4.146，75 个受管理目录前后一致。JAR 文件名、Fabric 元数据以及 BPM、速度实现类校验通过；28979657 字节，SHA-256 `FABDFA21ECDBC7FA98024C30AC1FBE132BDE0ACFDD267D8159D9031D071FDF96`。
- 示例实例未占用旧包。已将 2.4.145 备份并校验，部署到实例的 2.4.146 JAR 与构建包 SHA-256、大小、内嵌版本均一致。原生 ImGui 点击与谱面数据往返已有自动回归；未手动启动 PCL 检查画面，未进行多人联机验收。

## 2.4.147 · 编辑器与播放预加载性能优化合并部署

- 基线为已发布主线 6caa0bd / 2.4.146。实例旧 JAR 已包含双游标/原始数组预加载优化，但无编辑器区间索引。2.4.143 原稿与 2.4.144 组合 QA 的 7 份性能源码/测试逐文件 SHA-256 相同。仅合入这些变更；对与全谱 BPM 重叠的 EffectClips 校验除 millis 外与 2.4.146 完全相同，未复制旧版本号或旧 JAR。
- JDK 25.0.1 定向 `effectClipsRegression trackTempoRegression playbackDemandRegression playbackFlowRegression --offline --build-cache --console=plain`：BUILD SUCCESSFUL in 47s；含原生 ImGui 末段视口、关键帧与撤销、BPM 缓存失效、新全谱 BPM 与显式 0×、预加载/播放回归。
- 同机预热样本（不是游戏 FPS）：MAKER-PERF duration-256-bpm median_us=1.59 median_bytes=0；MAKER-PERF late-viewport-20000-clips median_us=461.14 median_bytes=9120；MAKER-PERF idle-inspector-0-keys median_us=399.14 median_bytes=10896；MAKER-PERF idle-inspector-2048-keys median_us=378.65 median_bytes=10896；PRELOAD-DEMAND sorted 100000 notes + 20000 effects median_ms=5.533 median_bytes=160；PRELOAD-DEMAND shuffled 100000 notes + 20000 effects median_ms=23.800 median_bytes=992248。
- 完整发布任务 `gradlew.bat deploy --offline --build-cache --console=plain`：BUILD SUCCESSFUL in 2m 8s，全量 check 与 remapJar 通过，2.4.146 → 2.4.147。75 个受管目录不变。构建包 28981971 字节，SHA-256 `D7688C3EB38ED9A4302591D05F76527DF6B8F41865AF7D2FA0E37B88F3380042`。
- 2.4.146 旧包未占用，已备份并校验；实例 mods 内按 Fabric ID 扫描只发现 2.4.147，安装包 SHA-256 与上方构建产物相同。旧包的 504 个文件条目全部保留，20 个嵌套依赖内容未变。对照 2.4.144 组合 QA：5 个类族共 18 个 class 文件逐字节一致；另用 javap 核对 EffectClips.millis 和调用链，并确认 2.4.146 的全谱 BPM / 速度修复保留。
- 以实例 JAR 为唯一 Maker 生产类路径（不含 build/classes/java/main），实跑 BPM 失效、长条跨视口、预加载差分与分配回归通过。原生 ImGui 性能是自动化夹具，不等于 PCL 游戏 FPS。

## 2.4.148 · 特效 2.0／轨道编辑器播放区域视角

- 基线 f2c9947 / 2.4.147，保留原俯视预览、播放区域正式音符/特效管线和原编辑器布局。Minecraft Modding MCP 不可用，以 Fabric 1.21.11、Yarn build.6 本地源码和 JAR 核对相机及 HUD；InGameHud 的 renderTitleAndSubtitle 签名已 javap 核对。JDK 25.0.1 定向 compileJava 通过（8 秒），版本未递增。
- 基于 Knot 的 editorStageViewRegression、stageEntranceRegression、effectEditorPresentationRegression 通过（35 秒）：完整轨道与 1.0/2.0 草稿快照、隔离失败、分数拍及回执编解码、显示实体姿态和原始预览窗口门禁。临时 Gradle 启动配置起初在 projectsEvaluated 才注册任务而找不到，改为 beforeProject / withPlugin 后可取得已缓存的 Fabric Client GameTest 类路径。
- 首次隔离 Fabric Client GameTest 启动成功，虚拟世界/谱面已创建，但等待进入完整编辑器的前置谓词超时，尚未验证 B。第二次探针分别记录客户端维度、服务端活动谱面与预览准备状态，缩小超时范围。
- 第二次 GameTest 证实：Arcade 在客户端报告共享 charter 维度，服务端处于真正的 chart_<id>，握手已完成，但旧的仅查动态维度名的门禁拒绝轨道状态和播放视角回执。共用匹配逻辑现在仅在共享维度且 COMPLETE 握手确认同一谱面时放行；普通世界／旧谱包不放行。
- 隔离的 Fabric Client GameTest 已实际按 B／空格：特效 1.0 忽略 B；2.0 在 4.25 拍暂停切换，中央第一人称站位与标题、全息文字、音符实体均可用，播放中再按 B 不停音频；轨道编辑器 5.5 拍切换、拖到 2.5 拍再切回，长按不连跳，关闭后角色位置和临时文字均恢复。测试使用新建临时世界，未触碰 PCL 用户存档。
- 第二套成功实机夹具（1 分 8 秒）：导入带自定义初始站位的 RMA，等待客户端区块/实体可见，核对玩家站位与方块、标题草稿 B-DRAFT 和全息文字，轨道位移草稿只出现在正式预览快照，落盘仍为原谱。再次验证切回、停止与关闭清理；实机截图保存在隔离构建目录，不进入运行 JAR。
- 补齐共享/真实/失效维度回归后，editorStageViewRegression、effectClipsRegression、trackTempoRegression、settingsHelpRegression 全部通过（BUILD SUCCESSFUL in 45s）；既有时间轴/面板性能门禁和全谱 BPM 回归保持不变。
- 完整发布任务 `gradlew.bat deploy --offline --build-cache --console=plain`：BUILD SUCCESSFUL in 2m 43s，全量 check 与 remapJar 通过，2.4.147 → 2.4.148；75 个受管目录不变，JAR 28998786 字节，SHA-256 `2B2856671B888D6436381967288C6557FD6C4A51C24525470BF3585D88C56844`。
- 2.4.147 已备份并校验，2.4.148 已安装到 PCL 示例实例；安装 JAR 的 SHA-256、大小、Fabric 模组 ID / 版本与构建产物一致，新摄像机/请求处理类存在，旧包所有文件条目与 20 个嵌套依赖保留。只在独立的 Minecraft 客户端世界做实机回归，未进入用户实际存档或多人场地。

## 2.4.149 · 全界面文字清晰度与 BPM HUD 收尾

- 基线 dc7628d / 2.4.148，17 个 Screen 均进入 ImGuiRuntime；另核对原版字体提供器、两个 WebGUI 页面、时间轴自绘文字和各上下文菜单。构建前原版 effectClipsRegression / 隐藏 GL 绘制截图通过（22 秒）。Minecraft Modding MCP 不可用，以当前 Fabric/Yarn 与 ImGui 1.86.1 Java 绑定和本地像素截图为依据。
- 定向回放真实 HUD 路由（保留旧判断后以 javac/java 运行）：busy/0 → busy/100 已保存 → idle/100 空消息，旧版明确失败 saved BPM remained at 99；修正优先处理有消息的终态，空闲同步只收已有卡片，空消息忙碌快照不创建卡片。相同测试已转绿，含失败、编辑器内抑制及其他任务不受影响。
- 四项定向回归通过（32 秒）；原/新字体 Unicode BMP 映射均为 29,369 个，未丢原有字形。首次独立 Fabric 客户端 UI 像素巡检实际截取 27 个交换缓冲区画面，覆盖全部 17 个 Screen 类；右上角回放 100% 后退出。发现缩窗后的谱面菜单沿用旧坐标、字体协议大写文件名不符合资源路径，已补齐可见位置约束并改为全小写。
- 第二轮右键实测夹具首跑失败：仅在测试模组使用的 NoteGrid 探针未区分重载 draw，未命中目标；改为精确 JVM 描述符，不修改生产 Mixin。WebGUI 用固定大小 iframe 校验 180–360 像素 HUD 的六种组合，文字均在卡片边界内；直接用 Edge 外窗大小代替网页视口会产生假裁剪结论。
- 更正测试专用 revision 反射读取的 Long 类型后重跑右键夹具（原 ClassCastException 不在模组内）。最终版 uiReadabilityRegression、trackHudFeedbackRegression 与原 hudEventQueueRegression 定向通过（34 秒），九种共享控件底色对正文对比度均不低于 4.5:1。
- 用户要求回退字体后，在原版 MiSans Bold 默认提供器及 ImGui 字体上重跑 uiReadabilityRegression、trackHudFeedbackRegression、hudEventQueueRegression、editorStageViewRegression、effectEditorPresentationRegression、effectClipsRegression、trackTempoRegression 和 settingsHelpRegression：BUILD SUCCESSFUL in 1m 8s；原字体字形覆盖、对比主题、99% 收尾及播放/BPM门禁通过。
- 2.4.149：按要求恢复 MiSans 候选后执行 gradlew.bat deploy --offline --build-cache --console=plain；BUILD SUCCESSFUL in 2m 33s，包括 uiReadability、BPM HUD 99%、HUD 队列和其余全量 check。75 个受管目录不变；JAR 29000738 字节，SHA-256 `B4C5FAC6F6B028E00BBE1DCE4D7B6AA95019B9DEC25B78BB07289F63DA28EE63`。
- 2.4.148 已备份校验；2.4.149 已安装到 PCL 示例实例。包内 original default.json、misans-bold.ttf、editor.ttf 与 2.4.148 字节相同，MiSans 试验许可不在产物内，BPM HUD helper 存在。目标哈希 B4C5FAC6F6B028E00BBE1DCE4D7B6AA95019B9DEC25B78BB07289F63DA28EE63。未操作用户谱面或真实存档。
- 字体回退并保留 99% HUD 修复：实现提交 6653871。字体资源逐字节恢复为 2.4.148；进度条回归为 100% 完成并自动退出。
- 字体恢复后的 2.4.149 已部署校验；实现提交 6653871 与部署记录提交 03ea260 已快进推送。远端 refs/heads/main 曾以 ls-remote 校验到 03ea260e7062e2403261811b3ec82f287a5b3e38；本次字体回退发布记录正在追加至主线。

## 2.4.150 · 时间轴传输图标消除抗锯齿边缘模糊

- 基线 e894f00 / 2.4.149，目标是截图中的共用播放、停止、上一拍、下一拍图标。在准确 ImGui Java 1.86.1 绑定的隐藏 GLFW/OpenGL 像素夹具中，原版实际复现 previous glyph 5 个覆盖颜色；直角形 play/stop 原为 1 个颜色。表明问题只在小三角填充边缘，非全局 framebuffer 缩放模糊。
- 修复限制在共享时间轴控件：清晰的帧缓冲像素网格对齐，绘制小型填充 glyph 时临时屏蔽 AntiAliasedFill，并用 finally 恢复 DrawList 原 flags；background 和其余圆角/曲线/圆点 AA 完全不变。四个编辑器由同一控件覆盖；另外同类的小型版本选择箭头及轨道播放头尖端也走锐利像素绘制。
- 已先复现基线回归失败（小 previous icon 5 raster colors），修复后 pixel regression 通过：四个传输符号和额外 chevron 每个仅一个前景颜色；比例 1/1.25/1.5/2 的几何对齐正确；ImDrawList flags 保持原值。截图位于隔离构建目录。
- Release deploy --offline --build-cache: BUILD SUCCESSFUL in 2m 9s; complete check/remapJar including the new raster test passed. 2.4.149 -> 2.4.150; 75 directories stable; JAR 29001922 bytes SHA256 `DB6CC98AEFC5A2A5096C551AEF40CE5EA2F0C292175A6C36CEA49FAE54645BA6`.
- 示例实例中 2.4.149 未占用，已备份校验并替换为 2.4.150。部署文件 29001922 字节，与 build/libs 产物哈希一致；Fabric ID/version 与新增 glyph class 均通过实包校验。
- 像素级锐利图标源代码提交 8ac961f，测试在部署构建前先红后绿。


## 2.4.151 · 轨道修改与载入重复扫描优化（进行中）

- 基线 2.4.150 / `40ea12065105afe394ddb140d6180736821c7229`，隔离工作树 `chart-export-menu`，开工状态干净。源码确认：轨道尺寸修改时旧方块占用检查为每个旧位置扫描整份音符；音符显示刷新每个音符再线性查找 ID；显示清理每个区块重复构建全谱有效标签集合；轨道重建固定 32 列/tick，但相同列工作已有 `EditorTrackBuildPolicy` 分档预算。
- 首次定向命令 `gradlew.bat editorNoteIndexRegression editorTrackBuildRegression --offline --build-cache --console=plain` 因 Gradle Daemon 使用旧 Java 17 失败（Loom 1.18.4 要求 Java 25），不是源码错误。修正为 `JAVA_HOME=%APPDATA%\.minecraft\runtime\java-runtime-epsilon` / OpenJDK 25.0.1 后继续。
- 定向回归 `editorNoteIndexRegression editorTrackBuildRegression trackEditingRegression noteEditingPerformanceRegression chartEntryHandshakeRegression`：`BUILD SUCCESSFUL`（23 秒）；120k 音符索引 334ms、150k 轨道生成估算 14.65 秒、轨道编辑/音符性能/进入谱面握手回归通过。修改包括复用已有分档轨道生成预算、用集合索引替代平方级占用和 ID 查询，并按谱面缓存版本复用显示清理有效标签。
- 完整发布构建 `gradlew.bat deploy --offline --build-cache --console=plain`：退出码 0，`deploy` 自动递增 2.4.150 → 2.4.151，完整 `build/check` 与所有回归通过；84 个受管目录路径构建前后完全一致。JAR `build/libs/rhythmc-maker-2.4.151.jar`，大小 29,005,209 字节，SHA-256 `6AAD79173B0901748C20072D6CE8C880C2D670BE5A3A45376DDDA76975E17EB7`。
- 首次定向构建误用旧 Java 17 Daemon（Loom 需 25）已在上文记录并切换 JDK 25；之后定向回归与发布构建成功。
- 即时替换发现旧包占用后已备份并暂存新版。目标释放后旧脚本因其 PowerShell 环境缺少 `Get-FileHash` 而失败；失败前已将 2.4.151 内容写入旧文件名 `rhythmc-maker-2.4.150.jar`。2026-12-12 用户确认重部署后，上述误命名产物和 `.151.pending` 均移入 `deploy-tools` 的带时间戳备份；失败标记保留为 `.json.resolved` 归档。旧版原始 2.4.150 备份未改动。
- 源码实现提交 `8366fb57f056bf6fef8e9331e83c2b3738e5b6e4` 与发布记录提交 `26bd3c2c10145910064fa85abd9336c570d74ded` 已推送，远端 main 已核验一致；这不代表部署完成。

## 2.4.151 · UI 调整（源码待发布）

- 基线 `26bd3c2c10145910064fa85abd9336c570d74ded`。统一时间轴播放控件命中区至 26px、修正播放三角视觉居中并将 Pause 纳入单色像素回归；特效 1.0/2.0 关闭确认提供“保存并退出 / 丢弃并退出 / 继续编辑”，保存采用异步完成后关闭；轨道编辑器统一丢弃按钮文案。音符编辑器每次编辑本身即提交保存并在待确认请求结束后关闭，没有可丢弃的未保存草稿，因此保留现有等待同步行为。
- 3.0 一键导入改为系统原生文件选择器选择 `.rmcc` 后自动识别同目录资源。场景列表/信息栏改显示可确认的“本地 / 本地·已修改”，不再把游戏内 `playerVisible` 字段误称为线上发布状态；当前工程没有审核/已发布/上传状态数据源或发布 API，未伪造这些线上状态。
- JDK 25.0.1 定向 `compileJava editorTimelineControlsRegression effectEditorPresentationRegression trackWorkspaceRegression chartImportRegression scenePackageRegression uiReadabilityRegression --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（20 秒）；六项定向回归通过，播放/暂停/停止/前后分拍及 chevron 均保持单色像素覆盖。随后新增 draftRecoveryRequired 状态检查，单独 `compileJava` 再次通过（7 秒）。
- 本轮没有运行 `deploy`：上一条 2.4.151 替换状态为 `failed`，按规则等待用户确认，不重复修改实例目录。UI 源码提交 `1bbd50a8d0097b09a6b6c5beb55cf8abe118a8f6` 已推送至 `origin/main` 并以 `ls-remote` 核验；源码尚未部署或实机验收。


## 2.4.152 · 重部署上一轮失败的实例替换（进行中）

- 用户于 2026-12-12 明确授权重试部署。基线 `a340472c7f86b618846871a89fdc7117815e5d51`，工作树干净。重新审计到上一轮失败标记：实例目录的 `rhythmc-maker-2.4.150.jar` 与 `.151.jar.pending` 实际都含 2.4.151；失败脚本只在校验阶段因后台 PowerShell 缺少 `Get-FileHash` 而退出。原 2.4.150 备份仍保留并校验。
- JDK 25.0.1 执行 `gradlew.bat deploy --offline --build-cache --console=plain`：`BUILD SUCCESSFUL`（约 3 分 26 秒），全量 check 与 remapJar 回归通过；版本 2.4.151 → 2.4.152。84 个受管目录构建前后相同。产物 `build/libs/rhythmc-maker-2.4.152.jar`，29,005,516 字节，SHA-256 `60CC397ACCC4F516AEED23D710ACFC27AACF0B080D84A18AFDC64AA1822DB735`，Fabric ID `rhythmc_maker`、内嵌版本 2.4.152，新增/改动类检查通过。
- 部署前对目标文件作一次独占打开检查，结果为可替换。以 .NET `SHA256` 计算并核验：构建与部署 JAR 均为 29,005,516 字节、SHA-256 `60CC397ACCC4F516AEED23D710ACFC27AACF0B080D84A18AFDC64AA1822DB735`；实例内元数据 `rhythmc_maker` / 2.4.152 与构建产物一致，mods 中 Maker `.jar` 仅此一个。部署路径 `F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.152.jar`。损坏命名包备份 `rhythmc-maker-2.4.151-before-2.4.152-20261212-210753.jar`，重复 pending 包备份 `rhythmc-maker-2.4.151-pending-before-2.4.152-20261212-210753.jar`；84 个受管目录路径不变。2.4.152 包含前轮轨道性能和时间轴 UI/导入改动。待提交/推送本轮版本与发布记录；未手动启动 PCL 实例。

## 2.4.153 · 2026-12-13 时间轴、导入与轨道重建

- 基线：0e8110a / 2.4.152（上轮部署的时间轴与导入界面）。调整时间轴按钮图形和反馈，补充音符未提交草稿的退出确认，修正特效保存退出时机。3.0 导入沿用系统文件选择器，支持已选位置并异步扫描同目录资源。场景发布设置提供状态说明；无发布回执时只显示本地实际状态。
- 轨道：去掉重建后逐区块强制加载清理，未加载区块在自然加载时清理。减少重复方块读写；批量刷新按位置索引音符，进度分别计入方块重建、实体同步。
- JDK 25.0.1，定向回归 editorTimelineControlsRegression、effectEditorPresentationRegression、trackWorkspaceRegression、chartImportRegression、scenePackageRegression、editorTrackBuildRegression、editorNoteIndexRegression、noteWorkspaceRegression、instantNoteWorkspaceRegression 通过。gradlew.bat deploy --offline --build-cache --console=plain 自动递增 2.4.152 → 2.4.153；完整 build/check/remapJar 通过，约 213 秒。
- 首次备份路径误按 linked worktree 解析而不存在，未替换旧包；改用主工程根 backups/releases 及终止式错误处理，先校验备份再替换。备份 rhythmc-maker-2.4.152-before-2.4.153-20261213-012032.jar，SHA-256 60CC397ACCC4F516AEED23D710ACFC27AACF0B080D84A18AFDC64AA1822DB735；已复核保留清单 10 项。
- PCL 部署已校验：F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.153.jar ，29,008,990 字节，SHA-256 B856EF424ED8A249F7365698C551F0C15C3B48019149090571521A691784FCE8 ，内嵌 rhythmc_maker 2.4.153 与构建及版本文件一致。
- 本地代码提交 55e9068c8e4d93b80a5d8df9ba784b3657be0127 。未推送：origin/main 的 SSH 公钥认证失败，HTTPS 查询连接重置。未使用工程内私钥。
- 未实机验收：各比例图标与退出交互、Windows 文件对话框、场景界面、实际大谱初始化和 99% 阶段耗时、区块重载后的清理效果。未接入线上场景回执。

## 2.4.154 · 时间轴重绘、3.0 原生选择、轨道收尾
- 基线 7610588 / 2.4.153；上一版真实加载日志为 2.4.153。离线 Java 夹具复现 420 组、4280 个含填充音符重复收尾模型计算约 4889.6ms；300 组 3800 个约 2294.1ms（不含 MC 实体/方块）。新增 EditorTrackBuildRegression 使用原 build/classes/java/main 运行，320 组计到原列表 324 遍，预期不超过 3 遍，按预期失败。
- JDK 25.0.1 gradlew.bat editorTrackBuildRegression editorNoteIndexRegression noteEditingRegression holdPlaybackRegression trackEditingRegression chartEntryHandshakeRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat editorTimelineControlsRegression uiReadabilityRegression trackPresentationRegression trackWorkspaceRegression trackHudFeedbackRegression effectEditorPresentationRegression instantNoteWorkspaceRegression noteWorkspaceRegression chartImportRegression scenePackageRegression trackTempoRegression --offline --build-cache --console=plain ：失败，退出码 1。
- JDK 25.0.1 gradlew.bat instantNoteWorkspaceRegression --offline --build-cache --console=plain ：失败，退出码 1。
- JDK 25.0.1 gradlew.bat editorTimelineControlsRegression uiReadabilityRegression trackPresentationRegression trackWorkspaceRegression trackHudFeedbackRegression effectEditorPresentationRegression instantNoteWorkspaceRegression noteWorkspaceRegression chartImportRegression scenePackageRegression trackTempoRegression editorTrackBuildRegression editorNoteIndexRegression noteEditingRegression holdPlaybackRegression trackEditingRegression chartEntryHandshakeRegression --offline --build-cache --console=plain ：通过。
- 两次 instantNoteWorkspaceRegression 失败根因相同：每点额外描边导致 6500 音符滚动样例超出 ImGui 单列表 16 位顶点上限；保留选中环、普通圆点改为一次填充。17 项定向回归重跑通过（29s），6500 音符分离快照 p95 2.137ms；OpenGL 五枚控制键及折叠箭头实绘各为单色。新 Hold 准备样例 420 组 69.1ms；1200 组 85.4ms。删除了重复的整谱逐组重算，而非缩短进度条。合成数据不包含 MC 方块、实体和区块等待。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.153 → 2.4.154。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.154.jar 已校验：版本、内嵌 rhythmc_maker 元数据和关键类均通过；29012729 字节，SHA256 6D2BF9AA2D55D96DE8056D0B107C78BEDA72BAD582E65F7BB83B5A2C20E70C2F。主工程 backups/releases/ 备份 rhythmc-maker-2.4.153-before-2.4.154-20261219-205127.jar 核验通过，已更新 10 份保留清单。
- 完整构建 BUILD SUCCESSFUL in 2m 14s，构建前后受管子目录集合相同（76 项，不含所列顶层根）。构建时有可选 Polymer Mixin 目标类缺失警告，未阻断回归。离屏预览用工程 EditorFontAtlas、样式与 NoteLaneTimeline，首次测试夹具反射枚举解析了不在独立类路径中的 MinecraftClient，改为按签名定位样式方法后成功。保留本机 .local-workspace/design/20261219-maker-154-note-timeline.png，不入库。
- 收尾分段排查：Editor track generation / Editor track rebuild 的 worldMs、finalMs、totalMs / Editor note sync 的 elapsedMs、cleanupMs；注意不要将数量配额估算当真实区块耗时。新分批阈值为方块 6ms、音符 4ms，在循环之间检查时间，单次慢区块读取仍可超时。
- 代码提交 20c94a553b7b3ee29418fbf5dd08b3fcadd9c79c。origin/main 非强推未成功：SSH 公钥认证被拒，备用 HTTPS push 失败且 ls-remote 连接重置或关闭。未使用工程内凭据。部署已校验，未实机验收 Windows 文件选择、全套界面、冷加载和实谱 5–10s 指标。

## 2.4.155 · 界面圆角统一与精简设置帮助
- 基线 ffa5614（2.4.154），由实例加载日志和发布记录确认。原生 ImGui 样式不覆盖自绘区域和原版物品底板，需要在两个渲染阶段共用半径和配色。
- JDK 25.0.1 gradlew.bat settingsHelpRegression uiReadabilityRegression editorTimelineControlsRegression effectEditorPresentationRegression trackWorkspaceRegression instantNoteWorkspaceRegression noteWorkspaceRegression scenePackageRegression chartMenuExportRegression rhythmcAccountRegression --offline --build-cache --console=plain ：通过。
- 10 项定向回归通过（63s）。使用项目字体、SettingsHelpPage 及实际侧栏组件的离屏 ImGui/OpenGL 夹具成功生成并检查 768×378 预览；只保留 /hub 和复制操作。HUD 两个 HTML 面板原本均为 9px 圆角，未改。未接管桌面。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- 发布构建自动递增 2.4.154 → 2.4.155；完整构建 192s 通过，目录集合无变化。非致命的可选 Polymer Mixin 目标类缺失警告。无新增编译故障。版本、元数据、帮助页常量与关键类核验通过。F:\b晴天小雨awa\project\Rhythmc maker\.ai_generated_util_file\worktrees\chart-export-menu\build\libs\rhythmc-maker-2.4.155.jar；SHA-256 A54249B27429BD88A0AE958AA28635A2FA69CEAFDA06662A8D7ED7D7CA2ADEB4。
- 即时替换时 2.4.154 独占检测失败。已在主根唯一备份目录校验备份并维护 10 份清单。目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.155.jar；pending replace；旧包被占用，尚未完成部署。 按规则启动 F:\b晴天小雨awa\project\Rhythmc maker\tools\deployment\replace-2.4.155-20261219-230905.ps1（PID 23136，等待上限 7200 秒；同名 .json 和 .log），2 秒内确认进程、标记及首次日志。未强杀游戏。下轮复核状态与实例哈希。
- 本地代码提交 4c793150727a306cc707f69fd71451b4060ada87，origin/main 推送失败（SSH 公钥被拒，HTTPS 连接断开）。未实机验收多比例缩放、物品层和全部窗口。

## 2.4.156 · 轨道事件点与曲线
- 上次待替换在 23:11:57 完成；已复验实例 JAR 2.4.155 哈希、ID 及版本，删除 done 标记，不改写历史记录。基线 1ea6868，按 Q1–25（禁止跨行）执行；受管子目录 76 项。
- JDK 25.0.1 gradlew.bat trackEditingRegression trackTempoRegression trackPresentationRegression trackWorkspaceRegression editorTimelineControlsRegression effectEditorPresentationRegression settingsHelpRegression chartImportRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat trackEditingRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat trackEditingRegression trackTempoRegression trackPresentationRegression trackWorkspaceRegression editorTimelineControlsRegression effectEditorPresentationRegression settingsHelpRegression chartImportRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat trackEditingRegression editorTimelineControlsRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：失败，退出码 1。
- 首次 deploy 80s 在 effectClipsRegression 失败：特效 2.0 全轴内缩导致长片段右击 3.25 拍的坐标偏移。已恢复 2.4.155，未部署；改为保持原标尺坐标，仅为离散点留出文字与命中空间。
- JDK 25.0.1 gradlew.bat effectClipsRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- 可复用经验：共用圆点外观，不要改变已有片段坐标系；除表现回归外必须跑 effectClipsRegression 的原生右键命中检查。导入时逐通道重新展开比对，外部已改数据优先，不能直接以 layout 覆盖官方段。
- JDK 25.0.1，定向回归覆盖全部 34 种缓动、冲突原子性、旧谱及新版往返、单通道外部修改、离屏圆点像素。首次构建定位到特效时间轴横向内缩影响长条右击拍点，恢复原轴坐标；effectClipsRegression 独立通过后，gradlew.bat deploy --offline --build-cache --console=plain 自动递增 2.4.155 → 2.4.156，完整构建 165s 通过。可选 Polymer 类加载警告不影响结果。受管子目录 76 项未变。
- 新包 29,032,707 字节，SHA-256 25C634D2B5646B101EEFF28086ADA4B58B0AEC8B8A01864B38DEE29FB3A5358F，内嵌 rhythmc_maker 2.4.156、关键类及帮助内容通过。实例旧包为 2.4.155，最新日志未抽取到明确加载版本；独占检测失败，未强制删除。备份 backups/releases/rhythmc-maker-2.4.155-before-2.4.156-20261220-001208.jar，SHA-256 A54249B27429BD88A0AE958AA28635A2FA69CEAFDA06662A8D7ED7D7CA2ADEB4 已核，保留 10 份并更新清单。
- 源：F:\b晴天小雨awa\project\Rhythmc maker\.ai_generated_util_file\worktrees\chart-export-menu\build\libs\rhythmc-maker-2.4.156.jar
- 目标：F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.156.jar
- 部署待替换（pending replace），进程 8384，00:12:24 启动，限 2 小时。脚本 F:\b晴天小雨awa\project\Rhythmc maker\tools\deployment\replace-2.4.156-20261220-001208.ps1；同目录标记 replace-2.4.156-20261220-001208.json、日志 replace-2.4.156-20261220-001208.log。下次复验目标哈希和元数据。
- 代码提交 c4d9ad2d5342e8d4799c1c233d6c385c7f9ce203。推送 origin/main 未完成：SSH 公钥被拒，HTTPS 无可用身份验证；未强推。未实机验证游戏内拖动、曲线选择、不同 GUI 缩放、B 键预览或官方客户端加载。

## 2.4.157 · 时间轴快捷键、剪贴板和舞台预览
- 基线 603e87c，2.4.156 于 00:21:41 完成实例替换；已校验唯一 JAR、哈希与内嵌版本，清除 done 标记。主工程旧迁移不改动。
- JDK 25.0.1 gradlew.bat compileJava --offline --build-cache --console=plain ：失败，退出码 1。
- compileJava 首次失败因 1.21.11 Camera 没有 getPos；用 javap 核对命名 JAR 后改用 getCameraPos。原生准心使用同版本 InGameHud 的 hud/crosshair 与 RenderPipelines.CROSSHAIR。
- JDK 25.0.1 gradlew.bat trackEditingRegression editorStageViewRegression effectClipsRegression editorTimelineControlsRegression settingsHelpRegression noteWorkspaceRegression noteWorkspaceRepairRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：失败，退出码 1。
- noteWorkspaceRepairRegression 失败：给音符时间轴整体加留白破坏了原 Hold 两端的命中。恢复原标尺和滚动条坐标，只扩大圆点绘制与命中；密集网格使用一次上传的圆点图集。
- JDK 25.0.1 gradlew.bat noteWorkspaceRepairRegression noteWorkspaceRegression instantNoteWorkspaceRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat trackEditingRegression editorStageViewRegression effectClipsRegression editorTimelineControlsRegression settingsHelpRegression noteWorkspaceRegression noteWorkspaceRepairRegression effectEditorPresentationRegression instantNoteWorkspaceRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat editorStageViewRegression effectClipsRegression editorTimelineControlsRegression settingsHelpRegression noteWorkspaceRepairRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.156 → 2.4.157。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.157.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29064682 字节，SHA256 D0382FF17FAD31C559BDC1BAA4D11C5800572653D171639881F40BBE4D91D2C4。主工程 backups/releases/ 备份 rhythmc-maker-2.4.156-before-2.4.157-20261220-014057.jar 核验通过，已更新 10 份保留清单。
- 时间轴图集按 4 倍分辨率一次上传，选中圆点最后绘制。不要挪动 Hold 左右端坐标来给圆点留白。捕获期间暂停 ImGui 光标形状切换，滚轮先于窗口处理。轨道禁跨通道，两个版本的特效及轨道剪贴板独立；音符编辑器不新增 R 或剪贴板，BPM 不改。
- 舞台草稿按修订号合并、在途限流；只更新运行中播放内容，不重建音符和音频时钟。运行中用上个已处理样本重建特效索引，避免漏掉两 tick 间的瞬时特效。暂停按冻结时间采样。
- 完整 deploy 用时 150 秒，定向及完整检查通过，含新增剪贴板冲突、关键帧整组、时间采样、无音符草稿刷新、播放游标及 OpenGL 音符圆点像素测试。Polymer 可选类警告未阻断构建。受管子目录 76 项未变化。静态方法计数初次 PowerShell 嵌套数组拼接丢失模式参数，改文件路径映射后关键方法各 1 处。
- 代码提交 917b51f6b4e1dd118305a630233323e5729cd3e4。推送 origin/main 未完成：SSH 拒绝公钥，HTTPS 无可用认证；未强推。未启动 PCL，未实机验收 GUI 缩放、各编辑器快捷键、左键捕获与原生准心、视角跟随、长谱帧率和热刷新延迟。
- JDK 25.0.1 gradlew.bat trackTempoRegression noteWorkspaceRepairRegression effectClipsRegression --offline --build-cache --console=plain ：失败，退出码 1。
## 2.4.158 · 第一批：基线 dbd03df。首次增量编译因抽取共用重算方法后 div 不在作用域，改从目标谱面取分拍。
- JDK 25.0.1 gradlew.bat trackTempoRegression noteWorkspaceRepairRegression effectClipsRegression --offline --build-cache --console=plain ：失败，退出码 1。
- 新增 BPM 回归的 global 与既有测试局部变量同名，限定新增断言作用域，原用例未改。
- JDK 25.0.1 gradlew.bat trackTempoRegression noteWorkspaceRepairRegression effectClipsRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.157 → 2.4.158。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.158.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29086059 字节，SHA256 25CADECA7A997CD5A930B7AB6A16150AE0D2520BC14E508EF90F05F537EBAC8A。主工程 backups/releases/ 备份 rhythmc-maker-2.4.157-before-2.4.158-20261220-024307.jar 核验通过，已更新 10 份保留清单。
- 以 dbd03df 为基线。JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain 递增 2.4.157 → 2.4.158，完整构建、回归通过，Polymer 可选类警告未阻断。受管目录 76 项未改变。
- 新增全表事务，保留旧协议。首点固定，BPM 锚点不随其他点移动；入场时长共用轨道参数，保起点并用最短时长。编译回归验证跨 BPM 音符和轨道、关键帧时间。WebGUI 2.7.1 仅重试页面，运行库失败需重启。未实机验证新设备、快捷键和 BPM 标签。
- 产物 build/libs/rhythmc-maker-2.4.158.jar，目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.158.jar。已部署，元数据、关键类、字节数 29086059 和 SHA-256 25CADECA7A997CD5A930B7AB6A16150AE0D2520BC14E508EF90F05F537EBAC8A 一致。备份 F:\b晴天小雨awa\project\Rhythmc maker\backups\releases\rhythmc-maker-2.4.157-before-2.4.158-20261220-024307.jar（D0382FF17FAD31C559BDC1BAA4D11C5800572653D171639881F40BBE4D91D2C4）；保留 10 份含禁用包。
- 本地代码 07899d9bb37e00cd79a618d2cc7317691de9fb8e，推送 origin/main：SSH 公钥被拒，HTTPS 无可用认证，未推送。未启动 PCL，未实机验证游戏交互、长谱帧率、外部官方播放器。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.158 → 2.4.159。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.159.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29105133 字节，SHA256 62776C7FB2BD0C8017F412BDAE108B3E34D0EC9BF192CEDCA1866CE1D7E5518F。主工程 backups/releases/ 备份 rhythmc-maker-2.4.158-before-2.4.159-20261220-025341.jar 核验通过，已更新 10 份保留清单。
- 以 8380bef 为基线。JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain 递增 2.4.158 → 2.4.159，完整构建、回归通过，Polymer 可选类警告未阻断。受管目录 76 项未改变。
- 2.0 片段剪辑与关键帧分层。剪辑保留隐藏帧，按 Shift 拉伸、M 磁吸、组合、快速复制、同轨波纹删除；Ctrl+B 对可处理片段切分，遇不明确的初始时间、跨界插值等拒绝；还原仅支持未编辑的原切分对。Ctrl 多选关键帧限同一长条，属性子轨从轨道右键展开。新增裁剪恢复、切分、曲线前值、磁吸、分属性移动回归及 ImGui 交互回归通过。
- 产物 build/libs/rhythmc-maker-2.4.159.jar，目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.159.jar。已部署，元数据、关键类、字节数 29105133 和 SHA-256 62776C7FB2BD0C8017F412BDAE108B3E34D0EC9BF192CEDCA1866CE1D7E5518F 一致。备份 F:\b晴天小雨awa\project\Rhythmc maker\backups\releases\rhythmc-maker-2.4.158-before-2.4.159-20261220-025341.jar（25CADECA7A997CD5A930B7AB6A16150AE0D2520BC14E508EF90F05F537EBAC8A）；保留 10 份含禁用包。
- 本地代码 3a04de8a7612cfe635ec8920476e266ac92a2be1，推送 origin/main：SSH 公钥被拒，HTTPS 无可用认证，未推送。未启动 PCL，未实机验证游戏交互、长谱帧率、外部官方播放器。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression settingsHelpRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression settingsHelpRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.159 → 2.4.160。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.160.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29140113 字节，SHA256 CA549421AF5357DCB12D9B5456924AE7A2F990D58EB35D4C6ED8D1931B2622A8。主工程 backups/releases/ 备份 rhythmc-maker-2.4.159-before-2.4.160-20261220-030510.jar 核验通过，已更新 10 份保留清单。
- 以 2546a30 为基线。JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain 递增 2.4.159 → 2.4.160，完整构建、回归通过，Polymer 可选类警告未阻断。受管目录 76 项未改变。
- 2.0 文本展示自定义曲线与三轴独立插值仅存 layout，按误差和长度采样成官方事件。轨道锁定、别名、行高、展开状态随 layout 保存；独奏静音只改预览草稿。预设在首次打开时加载，导入拒绝异常值，插入前先验证轨道和绑定；唯一轨需先手建。增强原生 ImGui 帧、跨 BPM 秒数、预设、切分再打开、曲线展平和布局持久化回归。脚本曾遇重复菜单文本，精确匹配上下文后再修改，无盲替换。完整 deploy 117 秒，无新增编译错误。未验证原生文件选择器交互。
- 产物 build/libs/rhythmc-maker-2.4.160.jar，目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.160.jar。已部署，元数据、关键类、字节数 29140113 和 SHA-256 CA549421AF5357DCB12D9B5456924AE7A2F990D58EB35D4C6ED8D1931B2622A8 一致。备份 F:\b晴天小雨awa\project\Rhythmc maker\backups\releases\rhythmc-maker-2.4.159-before-2.4.160-20261220-030510.jar（62776C7FB2BD0C8017F412BDAE108B3E34D0EC9BF192CEDCA1866CE1D7E5518F）；保留 10 份含禁用包。
- 本地代码 3e53e7f674054fd933b626453319ff9bd029dd49，推送 origin/main：SSH 公钥被拒，HTTPS 无可用认证，未推送。未启动 PCL，未实机验证游戏交互、长谱帧率、外部官方播放器。
- JDK 25.0.1 gradlew.bat effectClipsRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression trackWorkspaceRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression trackTempoRegression trackWorkspaceRegression noteWorkspaceRegression settingsHelpRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression trackTempoRegression trackWorkspaceRegression noteWorkspaceRegression settingsHelpRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression trackTempoRegression trackWorkspaceRegression noteWorkspaceRegression settingsHelpRegression editorTrackBuildRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression trackTempoRegression trackWorkspaceRegression noteWorkspaceRegression settingsHelpRegression editorTimelineControlsRegression --offline --build-cache --console=plain ：通过。

## 2026-12-20 · 2.4.161 工作区核对
- 上述 6 轮定向验证覆盖裁剪插值、XYZ 分轴、同拍选择、批量原子修改、预设引用与按秒还原、跟随切点、初始透明度、BPM 精确播放起点和原生 ImGui 控件。末次 24s，轨道构建独立回归报告 7.35s，并非世界内操作用时。
- 2.4.160 的 M 共用量化逻辑，分轴属性被向量白名单拦截，裁剪丢失跨界段，初始透明度字段未对应播放端，BPM 默认播放起点反复取整。本轮拆开吸附开关，按基础属性验证分轴，用窗口外控制帧保留可见段，生成正式外观操作，Maker 另存精确播放拍位。
- 首次发布预检只读末行，追加原因说明后未命中，未运行构建或升版；回查上方末轮指令，发布前定向回归：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.160 → 2.4.161。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.161.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29170409 字节，SHA256 587833C5A84A8DE84048D2D118A97C9A99CFC71E5677CA058F9F047589225130。主工程 backups/releases/ 备份 rhythmc-maker-2.4.160-before-2.4.161-20261220-041156.jar 核验通过，已更新 10 份保留清单。
- 部署预检发现两个 2.4.151 文件同一时间戳。原先升序首项与降序末项在并列时间下并非同一路径，替换前安全中止。核对完整路径及 SHA-256 确认 pending 与正式备份逐字节一致后按统一降序清理 pending，保留正式版本。后续应对同时间戳指定固定次序。
- 以 405a0f8 为基线。JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain 递增 2.4.160 → 2.4.161，完整构建、回归通过，Polymer 可选类警告未阻断。受管目录 76 项未改变。
- Q1–Q78 明细见 joint_maker/audit+20261220-2.4.161-studio.md。完整构建 2m11s，12 万音符索引回归 201ms；非实机耗时。官方同轨共用入场时长限制仍在；精确播放起点仅存于 Maker。未改构建脚本、官方事件格式、模组 ID 或网络协议。
- 产物 build/libs/rhythmc-maker-2.4.161.jar，目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.161.jar。已部署，元数据、关键类、字节数 29170409 和 SHA-256 587833C5A84A8DE84048D2D118A97C9A99CFC71E5677CA058F9F047589225130 一致。备份 F:\b晴天小雨awa\project\Rhythmc maker\backups\releases\rhythmc-maker-2.4.160-before-2.4.161-20261220-041156.jar（CA549421AF5357DCB12D9B5456924AE7A2F990D58EB35D4C6ED8D1931B2622A8）；保留 10 份含禁用包。
- 本地代码 1893864b51bdc914262fac9034a8ad57b0ca300d，推送 origin/main：SSH 公钥被拒，HTTPS 连接中断，代码首次推送未成功。未启动 PCL，未实机验证游戏交互、长谱帧率、外部官方播放器。
- JDK 25.0.1 gradlew.bat effectClipsRegression --offline --build-cache --console=plain ：失败，退出码 1。

## 2026-12-20 · 2.4.161 实机检查准备 / 原生交互回归
- 新增的原生 ImGui 交互断言首次失败 context menu dropped selected keys：右键进入事件菜单前调用 select 清除了 Inspector，每次又按单个拍位重新 focus；快照也只保留拍位，不能精确还原跨拍分轴多选。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression --offline --build-cache --console=plain ：失败，退出码 1。
- 原生 ImGui 曲线测试复现 handle click rewrote curve without dragging：按下即写入默认贝塞尔并入栈。改为超过拖动阈值、第一次实际写入前才记历史，单击保持原曲线。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.161 → 2.4.162。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.162.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29172836 字节，SHA256 B9B0C0F5619788032A24113BCE912FA040B4BF33EC5602D565023F915626C6D5。主工程 backups/releases/ 备份 rhythmc-maker-2.4.161-before-2.4.162-20261220-043742.jar 核验通过，已更新 10 份保留清单。
- 以 8e47404 为基线。JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain 递增 2.4.161 → 2.4.162，完整构建、回归通过，Polymer 可选类警告未阻断。受管目录 76 项未改变。
- 回归链 EffectClipsRegression → StudioEditingRegression → StudioWorkspaceRegression → StudioAuditRegression；另从 ImGui 上下文调用新增 StudioInteractionRegression。以下都是自动检查，未替代实例内验收。未修改官方谱面格式、协议或原有布局。
- UI：1280×720 和 920×517 对照 1.0/2.0 三窗几何及中部留白；不是游戏截图比对。
- 第一阶段：裁剪、复原、伸缩、磁吸优先级、自由拖移模型。靠边滚动、吸附线和长条可读性待实机。
- 第二阶段：原生点击、拖动和右键；修复关键帧右键丢失多选、撤销快照丢失分轴信息、粘贴误选同拍其他属性。验证快照还原及删除粘贴帧不破坏原帧。
- 第三阶段：TextDisplay 分割前后采样、绑定/解绑、世界时间瞬切、标题合并回读；修正 Ctrl 增减选时编组成员选择不一致。编组拖动与分割点画面连续性待实机。
- 第四阶段：原生 ImGui 控制柄单击、连续拖动、历史计数、曲线编译；修复单击误写曲线。验证分轴、自适应采样及官方事件展开，曲线叠加可读性待实机。
- 第五阶段：检查锁定、行高、别名和展开状态回读、预览过滤不污染谱面；隐藏/独奏切换的实际舞台表现待验。
- 第六阶段：逐个放置 16 个内置预设，保存并调用官方格式导出编码、回读确认 2.0 归属；非外部播放器回放。分类卡片、映射弹窗、拖放冲突反馈待实机。
- 播放：TextDisplay 跳转状态、天气时间策略与播放时钟为逻辑回归；尚未在游戏中观测 B 舞台和正常播放、暂停、跳转、淡入淡出及实体残留。
- 产物 build/libs/rhythmc-maker-2.4.162.jar，目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.162.jar。已部署，元数据、关键类、字节数 29172836 和 SHA-256 B9B0C0F5619788032A24113BCE912FA040B4BF33EC5602D565023F915626C6D5 一致。备份 F:\b晴天小雨awa\project\Rhythmc maker\backups\releases\rhythmc-maker-2.4.161-before-2.4.162-20261220-043742.jar（587833C5A84A8DE84048D2D118A97C9A99CFC71E5677CA058F9F047589225130）；保留 10 份含禁用包。
- 本地代码 e6181d78848bfba11534423a6b572b958ce98070，推送 origin/main：SSH 公钥被拒，HTTPS 无可用认证，未推送。PCL 已还原、选中 Rhythmc 3.0，检测到用户输入后暂停，启动点击未派发，未实机验证游戏交互、长谱帧率、外部官方播放器。
- JDK 25.0.1 gradlew.bat effectClipsRegression --offline --build-cache --console=plain ：失败，退出码 1。
## 2026-12-20 2.4.162 实机检查：854×480 默认底栏无可操作行，原生回归复现画布仅 65px；标尺点击误清除关键帧选区导致 Ctrl+V 误走事件粘贴，右键提示盖住菜单，曲线和拍点输入沿用零基而标尺是一基。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat effectClipsRegression effectEditorPresentationRegression --offline --build-cache --console=plain ：通过。
- JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain ：通过。
- deploy 自动递增 2.4.162 → 2.4.163。实例 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.163.jar 已校验：版本、内嵌 rhythmc_maker 元数据、关键类及帮助页编译内容均通过；29173469 字节，SHA256 588FD5E33A43CF2B6F6D42585D467CA8F1DF902E755F199C915E07B35F8E21E0。主工程 backups/releases/ 备份 rhythmc-maker-2.4.162-before-2.4.163-20261220-050953.jar 核验通过，已更新 10 份保留清单。
- 以 2dd22c8 为基线。JDK 25.0.1 gradlew.bat deploy --offline --build-cache --console=plain 递增 2.4.162 → 2.4.163，完整构建、回归通过，Polymer 可选类警告未阻断。受管目录 76 项未改变。
- 实机基线为上一轮已部署的 2.4.162（2dd22c8，代码 e6181d7），PCL 实例日志与窗口确认 Minecraft 1.21.11。只新建 studioqa162 独立单人世界并通过原生 3.0 文件框导入 StudioQA161（24s / 120 BPM），未打开用户其他存档。未改动官方格式、标识或网络协议。
- 阶段一：实机展开片段子轨、Ctrl 滚轮缩放、拖动分区和标尺定位。修复 854×480 默认时间轴看不到事件行的问题，保留自定义浮窗；原生回归覆盖默认底栏和旧尺寸恢复，裁边、拉伸与吸附边界主要由自动回归验证。
- 阶段二：实机右键新增 Y 帧、Ctrl 多选、右键复制、播放头粘贴；标尺寻址原会清空粘贴目标，先重新选中片段验证粘贴后修复。右键菜单弹出时禁用遮挡首项的时间提示。
- 阶段三：实机 Ctrl+B 在第 6+3/12 拍分为 1.08 和 0.92 拍，经过切点采样未见重影，Ctrl+Z 回到 2 拍。未穷举编组、波纹删除和所有类型切分。
- 阶段四：实机贝塞尔首柄调到约 (0.20,1.30)，预估官方事件随之变化，Esc 返回时间轴。修复输入框和曲线横轴比标尺少一拍；仅显示与输入转换，内部拍点仍从零开始。
- 阶段五：实机隐藏后舞台文字消失，独奏后恢复，锁定拖动位置不变且右栏只读。新增原生按钮交互验证。
- 阶段六：实机拖入内置上浮，最近使用显示，展开/折叠分类，搜索 title 时全部折叠导致无结果。改为按名称、类型或分类独立显示结果，保留原折叠状态。其余内置预设由 16 项自动回归覆盖，未逐个实机播放；未改用户本地预设库。
- 保存实测：测试谱 2.0 布局一条、1.0 零条，4 个 position.Y 帧，chart.rmcc 中 75 个效果。1× 正式播放 F2 截图（实例 screenshots/2026-12-20_05.07.12.png、05.07.12_2、05.07.13）显示 2.44s 文字出现、2.89s 上移、3.79s 消失；重进 2.0 后 B 舞台暂停和继续截图 05.08.25、05.08.27。后期桌面采集曾返回旧帧，使用游戏 F2 和磁盘内容核验，F2 不包含 ImGui。测试后正常关闭，日志确认所有维度已保存。
- 产物 build/libs/rhythmc-maker-2.4.163.jar，目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.163.jar。已部署，元数据、关键类、字节数 29173469 和 SHA-256 588FD5E33A43CF2B6F6D42585D467CA8F1DF902E755F199C915E07B35F8E21E0 一致。备份 F:\b晴天小雨awa\project\Rhythmc maker\backups\releases\rhythmc-maker-2.4.162-before-2.4.163-20261220-050953.jar（B9B0C0F5619788032A24113BCE912FA040B4BF33EC5602D565023F915626C6D5）；保留 10 份含禁用包。
- 本地代码 93e86ac6ac8bded576ea6ed5b20b2cf5620fdfd5，推送 origin/main：SSH 公钥被拒，HTTPS 无可用认证，未推送。本轮修复版 2.4.163 完整构建用时 2m17s，原生交互和自动回归通过，未二次启动修复版做游戏内复测；未测长谱帧率与外部官方播放器。

### 2026-12-20 · 区域编辑器（基线 2.4.163 d0d3697）
- 当前 PCL 部署和干净的 chart-export-menu 工作树均为 2.4.163，保护 2.4.101 主工作树迁移。JDK 25.0.1，移除 WorldEdit，加入区域编辑器。受管目录基线 74 项。gradlew.bat compileJava --offline --build-cache --console=plain 成功（24 秒），仅有既有弃用提示。
- gradlew.bat regionEditorRegression noteWorkspaceRegression playbackHotbarRegression noteEditingRegression --offline --build-cache --console=plain 成功（11 秒）。实测枚举为 30 项排列、17 项曲线，生成、裁界、HOLD、复制与历史回归通过。
- 独立实机探针通过临时 Gradle 初始化脚本注册，首次在 projectsEvaluated 注册过晚，改为 beforeProject/afterEvaluate 后 gradlew.bat -I build/regionqa.gradle regionProbe --offline --build-cache --console=plain 成功（6 秒）。测试探针仅在 build 下，不进入产品。
- runClient 首次将测试目录放在 fabric.addMods 触发开发环境重映射失败（Provider jar not found）。改用测试 classpath 后实际进入客户端，测试世界的实验性提示因后台窗口坐标未命中返回标题，正常退出。改用受独立测试世界校验约束的按钮操作继续。
- 独立 runClient 真实世界首次进入，确认第 7 格、准星位置、A/B（0,67,-5 与 0,67,-9）和 ImGui 菜单。原测试谱 16–24 拍含 1 个撞位，G 实际拒绝整批修改。改用近处空白高度做正向测试。
- 第二次独立 runClient 实机通过，轨道第 7 格凭空 A/B、双模式菜单、G 在 1–9 拍 Y=2 生成 32 个音符（核对世界首音符），撤销后首音符恢复空气，越界 32 个全部拒绝。场景第 1/9 格与范围正确，3×2×2 填充、撤销和越界一格整批拒绝通过。发现刚换槽读取可延迟 15 秒，生成消息选集数仍为原值，准备修复。
- 新增预设图卡后 regionEditorRegression 编译失败：本地 imgui-java 1.86.1 不含 calcTextSizeX，改用当前工程已有测量接口。未部署本次失败产物。
- 改用 ImGui.calcTextSize(ImVec2,String) 后 gradlew.bat regionEditorRegression --offline --build-cache --console=plain 通过（9 秒）。补全玩家选区及建筑预设异步读写、分类图卡、分音网格和场景取消。实机前一轮退出时第三方 WebGUI CefClient.cleanupBrowser 出现 ConcurrentModificationException，所有维度保存完毕，Gradle 正常退出。
- regionEditorRegression 再次通过（8 秒），新增单点生成、平移、镜像、堆叠、吸附、预设复制、重新生成及越界拒绝验证。发布任务 deploy 候选 2.4.163 → 2.4.164，由 bumpPatchVersion 递增。
- gradlew.bat deploy --offline --build-cache --console=plain 完成（2 分 6 秒，42 个 Regression 任务，check、build、remapJar 及 deploy 成功），候选 2.4.164 生效。74 项目录登记核对通过，未发现失效路径。
- 发布物 build/libs/rhythmc-maker-2.4.164.jar 和 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.164.jar 的 Fabric 标识、内嵌版本、关键资源和 SHA-256 5DEE10D9C408999AAB9C7A4D603462916272AB9E66238B8DCFCD81632A63605F 一致，29,265,325 字节，无 WorldEdit 类或测试探针。上一份日志运行 2.4.162，部署前唯一文件为 2.4.163，已核对前轮哈希后备份至 backups/releases/rhythmc-maker-2.4.163-before-2.4.164-20261220-094721.jar。目录保留 10 个版本，维护 SHA256SUMS.txt。未变更 PCL 中独立安装的 WorldEdit。
- 2.4.164 最终实机：gradlew.bat -I build/regionqa.gradle runClient --offline --build-cache --console=plain，Minecraft 1.21.11 Fabric 独立客户端，无 WorldEdit。测试存档 regionqa164 为 studioqa162 副本。背景截图确认音符生成页、菜单、HUD 与物品位置；游戏内探针触发 G 生成、落点核对、音符预设保存载入 32 个、撤销、越界 32 个拒绝；场景 2 快捷栏、12 格填充、建筑预设保存载入、撤销、越界 1 格整批拒绝，REGION QA PASS。选集计数修正为 32，切场景未再等待 15 秒。退出时 WebGUI 的 CefClient.cleanupBrowser 仍有 ConcurrentModificationException，随后日志确认所有维度保存。未在 PCL 启动混合模组环境，未逐一实机测试全部预设、多人和大型场景。
- 本地功能提交 5e1aebec60fa314fe556ef139b85f880e73bfd20，逐项暂存 26 个文件且 git diff --cached --check 通过。git push origin HEAD:refs/heads/main 遇到 SSH 公钥拒绝。首次 HTTPS 包装命令的正则引号被字符串替换展开，改用拼接后同一 GitHub 目标的非交互 HTTPS 无可用认证。未推送，未强推。独立 runClient 退出码 0（1 分 12 秒）。

## 2026-12-20 · PCL 完整模组验收（基线 3dbbb54 / 2.4.164）
- 独立验收入口通过 build/pclqa.gradle 的 pclQaRemap 离线试编，正式源码无重编。PCL 已选 Rhythmc 3.0，待使用隔离副本验证。
- 完整验收用临时模组 pclQaRemap 成功，逐项断言包含选点、生成和双模式写入。已核对测试 JAR 哈希并武装一次性隔离世界入口。
- PCL 首次进入原 115 模组环境时测试包尚未就位。重启加载 116（含临时验收模组）后，2.4.164 的空气选点、调距、菜单、本地三类规则通过。G 生成中断，实际按键设置中交换副手和快速操作均使用 G，KeyBinding.onKeyPressed 通过 forAllKeyBinds 分发。已核对 Yarn 1.21.11 build.6 本地字节码，后续失败归因于手持物切换，待复测。
- 修正按键分发、互相覆盖的参数、异步预览抢占和场景路径后，compileJava regionEditorRegression noteWorkspaceRegression --offline --build-cache 通过（11 s），30 种排列、17 种插值和音符工作区回归通过。候选 2.4.164 → 2.4.165，deploy 负责构建前递增。
- 2.4.165 deploy --offline --build-cache --console=plain 完整构建通过，51 项任务，2m08s。新增用户要求的模型精修将单独构建验证。
- 2.4.165 已校验部署到 PCL Rhythmc 3.0，SHA-256 B1F81F21BB5080D3BBCB67B8329A5CE8EE9DC4B190EE1456A28E8307F5635AF7，保留 10 个备份，74 个目录无变化。验收入口改用游戏 Keyboard.onKey 分发并单独重映射通过。
- 35f98dc 已提交，SSH publickey 拒绝、HTTPS transport 128。PCL 2.4.165 复测，279 条通过、20 条需复核（模板区间原有音符，圆形撞位、批量计数 17 对 16；再次 SELECT 复用了旧选集）。确认 G、Ctrl 组合键、场景全部检查通过。发现轨道进度提示重复、前后镜像回执误称上下。
- 2.4.166 候选，修复多选复用、轨道切换误提示、前后镜像回执；重建原生区域编辑器模型。92 个部件、18 个纹理引用（含粒子）、8 个显示姿态通过本机 1.21.11 客户端 JAR 纹理与 JSON 面/UV 检查。compileJava regionEditorRegression trackHudFeedbackRegression processResources 离线通过（9s）。发布任务递增 2.4.165 → 2.4.166。
- 2.4.166 deploy --offline --build-cache --console=plain 通过，2m08s，51 项任务，含发布资源打包和完整回归。
- 已核对 Rhythmc 3.0 实例 2.4.166 内嵌版本、模型 92 个部件以及构建与部署 SHA-256 286653C88CDC03E382DA2F02A9783943E5D35216D4FEA4E866CCD1AC39E3432F。备份 10 个、目录 74 个。独立验收模组重映射通过。
- 1aed541 已提交，SSH 公钥和 HTTPS 非交互认证均未通过。PCL 2.4.166 空白测试副本 316 条执行断言通过，包含圆形插值、HOLD 组选中、连续粘贴与边界实块。额外逐项复核计数发现混合 HOLD 只有 6 个首尾，漏中间 9 个音符。为此在 build.gradle 加入独立 regionPatternRegression，修复前首次执行按预期失败于 HOLD_TAP；未发布失败构建。
- 改用分音步长生成混合 HOLD 内音符，默认间隔至少两个分音；regionPatternRegression regionEditorRegression 离线通过，7s。第一人称姿态调试期间收到用户要求，需要进一步区分背包与手持模型，待同轮构建。
- 按用户追加要求拆分 GUI 图标和手持模型，参考本机 1.21.11 原版 assets/minecraft/items/spyglass.json 的 display_context。增加 textures/item/，已更新 PROJECT_STRUCTURE 两处，目录基线仅增加该目录至 75；108 个手持构件、材质引用与独立 GUI 路径核对通过。编写图标时 .NET 相对路径基于进程目录导致首次保存失败，已改用工作树绝对路径。候选 2.4.166 → 2.4.167。
- 2.4.167 deploy --offline --build-cache --console=plain 全量验证通过，2m09s，52 项任务。src/docs/gradle 实际目录均有登记，未检出失效目录条目。
- 部署并核对 Rhythmc 3.0/mods/rhythmc-maker-2.4.167.jar，内嵌版本、模型与图标、SHA-256 B86F144FD66D95F70EB1732AC5E26F35E9E7A8BF4D552756D51A3001BA35EE39 一致，备份清单 10 项，目录 75 项，验收工具另行重映射通过。
- PCL 用户手动点击启动（WPF 自绘按钮无法后台触发），1.21.11 全部原有模组保留，含 WorldEdit 7.4.2，临时单次验收模组将加载项从 115 增至 116。使用 studioqa162 的隔离副本。2.4.167 最终 347 条断言全部通过，13 个菜单页进入，G 生成 32 个；30 排列逐种读回谱面，17 插值逐种预览、生成、撤销；HOLD 与 TAP/LOOK 各有 6 个首尾和 9 个对应中间音符。8 种填充、5 种几何、3 个旋转角度、2 个镜像、预览后立即确认、粘贴、预设、拒绝越界和跳过非法目标通过。写入 5120/16384 时取消，检查回执和首个已写位置恢复。第 9 格打开 SceneSettingsScreen。
- 854×480 实机截取快捷栏、选区、手持和临时放大物品栏视图。原生文件选择器、所有筛选组合、每个控件实体点击、左手与第三人称未单独实测。世界保存并退出后已校验清除测试 JAR、测试副本及测试预设，恢复 18 个常规模组文件。构建输出 build/regionPclQA16701.txt 和 build/region-{selected,gui,scene,editor,tools}.png 为本机证据，未提交。
- 功能提交 35f98dc、1aed541、5fc8db9，codex/chart-export-menu。推送 origin/main 未成功，SSH 公钥被拒，HTTPS 非交互认证不可用。

## 2026-12-20 · 2.4.168 区域编辑界面（基线 67279a0 / 2.4.167）
- 对齐官方本地 WorldEditCuiRenderer 的面网格与 A/B 颜色，仅参考视觉原则。合并至现有 WebSidebarHud，调整区域编辑器菜单及世界选框。compileJava processResources regionEditorRegression regionPatternRegression trackHudFeedbackRegression --offline --build-cache 通过，10s。
- 首轮 runClient 隔离存档，854×480 已见 WebGUI、ImGui 导航和底部操作、物品切换恢复。轨道墙面遮挡部分边缘线，菜单底部多出外滚动条。退出时检测到既有 WebGUI/JCEF CefClient.cleanupBrowser 的 ConcurrentModificationException，所有维度已保存，runClient 返回 0。
- WebGUI 2.7.1 本地依赖字节码确认 WebviewJoinHud 读取 WebviewServerConfig.autoHudOnJoin()；新增 Mixin 仅拦截默认 URL 且含教程原文的示例页，保留文件和定制内容。第二轮 runClient 重启保留原始示例文件，左上提示消失，右上选点、越界、预览、两模式菜单和遮挡网格可见，退出状态 0，仍出现之前的 CEF 退出警告。
- 第三轮 runClient 调低选框描边强度后复测，场景选区、轨道预设生成、越界、收起、切换物品及菜单均有实机截图，默认 WebGUI 示例仍未出现，所有维度已保存。准备执行 deploy --offline --build-cache --console=plain，版本由 2.4.167 自动递增至 2.4.168。
- Gradle deploy 完整构建与 check 回归通过，耗时 2m 10s，52 项任务，49 项执行、3 项已是最新。部署前核实 PCL 上次实际加载 2.4.167 和 WebGUI 2.7.1，本轮实机使用隔离 runClient，未重启 PCL。
- 已校验 PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.168.jar，版本文件、包名、内嵌版本一致，SHA-256 DEB0EDBE9E447D8CEC896B13C1ACB59A3131717EEC69B459C9412A1E7B6F332A。根目录 backups/releases 已备份 2.4.167 并更新 10 份清单，75 个目录不变。未更改实例配置。
- 本地功能提交 b7a20f5，codex/chart-export-menu；git push origin HEAD:refs/heads/main 被 SSH 公钥认证拒绝，同一 GitHub 仓库的 HTTPS 非交互认证也不可用，未推送。

## 2026-12-20 · GitHub 认证恢复与 2.4.168 积压提交同步
- 本机原 SSH 身份路径已失效。通过 Git Credential Manager 浏览器授权，将仓库 origin 切换至 HTTPS。直连 GitHub 超时，使用 Windows 已启用的本机代理后恢复，仅为该仓库的 origin 保存代理设置。若系统代理端口发生变化或停用，需要相应更新或移除 remote.origin.proxy。
- git push origin HEAD:refs/heads/main 快进推送 30 个提交，从 0e8110a 到 2953576。未设置临时代理重新执行 git ls-remote origin refs/heads/main、git push --dry-run origin HEAD:refs/heads/main 通过，GitHub 侧独立核对一致。无源码变更，构建、部署不适用。

## 2026-12-20 · 区域编辑器交互修订（3310c4d / 2.4.168）
- 首次 compileJava 失败。当前 imgui-java 的静态 calcTextSize 需要显式传 ImVec2，改为现有图卡使用的重载。
- 改用显式文本尺寸后 compileJava processResources regionEditorRegression regionPatternRegression trackHudFeedbackRegression --offline --build-cache 通过，12s，包括 30 种排列和 17 种曲线。
- 首轮隔离 runClient，真实 Keyboard.onKey 在轨道、连续粘贴、场景按 T 均打开区域菜单且聊天未入队，缩放窗口后仍居中。远端区块未在计数时保持加载，不能以生成前后均为 0 证明实体移除，改到附近区块再验。退出时出现既有 CEF 清理异常，Gradle 成功。
- 第二轮隔离测试编译通过，测试探针在地形加载阶段过早发送进入指令，停留大厅。正常关闭该隔离实例，改为等待世界可交互再执行。
- 第三轮隔离 runClient 成功并保存所有维度。通过测试专用 Mixin 模拟 GLFW 左右 Ctrl、左右 Shift，验证 Ctrl 双向调距，Shift 与无修饰键均放行；Keyboard.onKey 验证 T 在正常与连续粘贴时开菜单且无聊天。近处生成 15 个 HOLD/TAP 音符，48 个新增展示实体，另注入异位副本，剪切后新增实体及预览样本均为 0。实际窗口 854×480 与 1220×720 居中，模拟客户端失焦及恢复后同一菜单正常。未执行系统独占全屏 Alt+Tab。准备执行 deploy --offline --build-cache --console=plain，自动版本 2.4.168 → 2.4.169。
- 独立参数校验 RegionParameterCheck 通过，覆盖准星起点、A/B 同拍、异拍、手动范围，逐项比对 30 种排列的类型/节奏锁定与 17 种曲线的参数有效性。测试文件仅位于忽略的 build 目录。
- deploy --offline --build-cache --console=plain 完整 check 与发布构建通过，耗时 2m 14s，52 项任务，49 项执行、3 项已是最新。
- 43 项回归任务通过。PCL 旧包已释放，完成备份与直接替换。Rhythmc 3.0/mods/rhythmc-maker-2.4.169.jar 已校验版本和 SHA-256 D28F3543638FB5D698A986351E7B2D2A08220F49329FA9077CD0009D93D1CA31，75 个目录未变化，根目录保留 10 个备份。PCL 未另行重启。
- 本地功能提交 d6d402b，git push origin HEAD:refs/heads/main 成功，git ls-remote 已核对远端与本地一致。

## 2026-12-20 · 区域编辑器菜单与拍长（60eda54 / 2.4.169）
- 使用现有 KeyboardMixin 在手持状态消费 R，T 交还聊天。保留 Ctrl 调距。普通生成脱离拍点范围控件，载入旧规则时清除隐藏覆盖，堆叠来源独立。compileJava processResources regionEditorRegression regionPatternRegression trackHudFeedbackRegression --offline --build-cache 通过，10s，30 种排列与 17 种曲线。
- 隔离启动时测试模组 makerqa 缺少 Mixin 描述文件，确认 JavaCompile 清理了 doFirst 写入的测试资源。临时测试任务改为 doLast 写入，正式构建与模组配置不涉及。
- 修正测试资源后 runClient 通过并保存全部维度。真实 Keyboard.onKey 在轨道、粘贴、场景验证 R 优先于临时同键聊天，T 正常入队，Shift+右键不改变选区，Ctrl 调距正常。旧预设隐藏覆盖清零，堆叠默认 A/B 与批量选集独立。检查 854×480 和 1220×720 画面，9 项拍长输入模拟通过。准备执行 deploy --offline --build-cache --console=plain，自动递增 2.4.169 → 2.4.170。
- deploy --offline --build-cache --console=plain 成功，2m 21s，52 项任务中 49 项执行、3 项已是最新。
- 43 项回归任务通过。PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.170.jar 已验证文件名、内嵌版本、HUD 的 R 键提示及菜单控件，SHA-256 EB07A409F6CC4630CA52EB1BD6FC4ACAC755A032EEE27A375765BC59B74BAA27。75 个目录不变，备份 10 份。实测采用隔离实例，未另行重启 PCL。
- 功能提交 d90bff8 已通过 git push origin HEAD:refs/heads/main 推送，git ls-remote 确认 main 已同步。

### 2.4.171 官方播放时间域与制谱器流速倍率（基线 427d379，2.4.170）
- 对照本机 examples/RhythMC-Charter-V2 的 HostConfig.renderPlayerSpeed、EditorSession、ChartUtils.getDistanceTimeDomain、ChartUtilsTest 和 NoteObject。单位轨速 20 格/秒，按 BPM 分段积算后乘 playerSpeed。正式及单轨播放使用 25 格远端，保留编辑器长入场预览。旧的 15 秒预读会漏慢速轨道音符，按各轨位置后缀最小值定位候选终点，实测覆盖停速、反向和局部 Z 缩放。
- Microsoft JDK 25，gradlew.bat compileJava processResources playbackApproachRegression trackTempoRegression audioPlaybackSyncRegression stageEntranceRegression playbackFlowRegression playbackDemandRegression --offline --build-cache --console=plain 通过，含新回归与 Fabric Knot 展示实体测试。变 BPM 叠加线性轨速距离 85 格，1.5 倍为 127.5 格。未改谱面或音频时钟。
- gradlew.bat deploy --offline --build-cache --console=plain 自动递增 2.4.170 → 2.4.171，BUILD SUCCESSFUL，2m 57s，53 项任务中 50 项执行、3 项已是最新。
- 发布日志去重后 43 项 Regression 通过。已部署 PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.171.jar，文件名、版本属性、嵌入元数据、播放类与设置文案一致。构建及安装 SHA-256 C5637A59B949FA85635C77D12ED1E83E342B31DD68E23CD8617A0D1F43585C8B。备份 10 份，75 个受管理目录不变。未启动 PCL 目测变速播放、音符远端或设置界面。
- 功能提交 a807833 已通过 git push origin HEAD:refs/heads/main 推送，git ls-remote 核验远端 main 为 a807833529e4c3b3ec8cae3d8a412fe0a56929a9。

### 2.4.172 区域编辑器工具条、R 鼠标与状态卡
- 基线 4857010 / 2.4.171，区域界面最近版本 d90bff8。JDK 25 gradlew.bat compileJava processResources regionEditorRegression regionPatternRegression trackHudFeedbackRegression uiReadabilityRegression --offline --build-cache --console=plain 通过，36s。
- 首次 -I build/toolbar172.gradle runClient 在测试入口被隔离存档路径断言拦下（wrong test world），未进入游戏。检查启动目录与存档副本。
- Loom runs.client.runDir 指定独立工作目录后，第二次 runClient 成功（1m），隔离客户端真实 Keyboard.onKey 与 ImGui 内部点击通过，覆盖 R 释放/锁定、折叠、类型切换、齿轮两入口、粘贴 Esc 和场景。854×480 画面已核对，改变大小后测试截图行距失配，待重验 1220×720。
- 第三次隔离 runClient 成功，1m 12s，TOOLBAR QA PASS，1220×720 及复焦后截图清晰。捕获退场中间帧。日志另有既有 WebGUI 的 CefClient.cleanupBrowser 并发修改异常，随后全部维度保存完成。
- 调整齿轮菜单的列表样式，补上切物品立即按 R 的目标初始化。最终 gradlew.bat -I build/toolbar172.gradle runClient --offline --build-cache --console=plain 成功，1m 17s，隔离 Minecraft 1.21.11 再次 TOOLBAR QA PASS。确认输入框 R 不收起、退出输入后 R 收起及出现/退出动画中间帧。WebGUI 的 CefHost.close 在客户端关闭时再次报告相同异常，未改外部依赖。
- gradlew.bat deploy --offline --build-cache --console=plain 自动递增 2.4.171 → 2.4.172，BUILD SUCCESSFUL，2m 21s，53 项任务中 50 项执行、3 项已是最新。
- 43 项回归任务通过。PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.172.jar 已核对文件名、嵌入版本、工具条与 HUD，SHA-256 10ACBF2B80CDF89F7E1A655581B0B694FBC30AE9A244195ED1D0674158ADE8DF。75 个受管理目录不变，备份保留 10 份。实机采用隔离客户端，未启动 PCL 全模组环境，未实际切换独占全屏。
- 功能提交 9ea8ebe 已通过 git push origin HEAD:refs/heads/main 推送，git ls-remote 确认远端 main 为 9ea8ebed0fd9b81723d676fe51962bfe53f25a92。

### 2.4.173 · 官方 3.0 歌曲包与 Maker 分难度编辑器设置
- 基线 2.4.172 / a3b4306，导入面板沿用 07899d9 布局。对照本地上游 ExportFiles、ManifestWriter、RmccWriter、ArenaExportPlan。Microsoft JDK 25，gradlew.bat compileJava processResources --offline --build-cache --console=plain 通过。
- gradlew.bat makerProjectRegression chartImportRegression chartMenuExportRegression trackTempoRegression trackPresentationRegression effectClipsRegression scenePackageRegression --offline --build-cache --console=plain 通过，新增回归覆盖四个自动入口、手动补选、双编辑器、官方无 Maker 目录、多难度、错版/错路径、缺失文件及旧版拒绝。
- 在忽略目录用临时 Java 探针执行 gradlew.bat -I build/message173.gradle verifyMessage，真实单曲副本按四个入口和分步选择解析、重新导出并读回通过，缺少引用场景按预期拒绝。单曲内容、用户路径及临时工具不纳入 Git。
- 加入轨道名、当前轨道、下一编号和导入取消保护后，gradlew.bat -I build/message173.gradle makerProjectRegression verifyMessage --offline --build-cache --console=plain 通过。空白谱面同样生成控制点区段，避免首次导出缺项。
- 额外独立交叉校验首次 gradlew.bat -I build/official173.gradle checkOfficialChart 未通过。上游 RmccReadBack 间接依赖 Arena 引用的 WorldEdit Clipboard，临时校验类路径缺少该上游依赖，Maker 本身未引入。
- 临时探针仅在编译上游时加入本地缓存 worldedit-core 的 Clipboard 类型后编译通过，官方 RmccReadBack 初次读回发现四个 EFFECT 仍保留已移除的 duration。此类问题只检查数量无法发现。
- gradlew.bat -I build/message173.gradle -I build/official173.gradle makerProjectRegression verifyMessage checkOfficialChart --continue 通过。依官方 InitialState、EffectTiming 处理开场设置和拍长。跨 BPM 用时间轴换算，标题三段连续累进，格点仅在毫秒值可逆时吸附。迁移副本经上游回读零错误，四处时长可逆。
- 补充持续至清除的药水片段、特效 2.0 分组及残缺项目检测后，再跑 makerProjectRegression verifyMessage checkOfficialChart 通过，迁移副本与本版重新导出的 RMCC 都通过上游 RmccReadBack。临时交叉校验依赖未加入产品构建。
- gradlew.bat deploy --offline --build-cache --console=plain 3m 15s 成功，项目 deploy 的 bumpPatchVersion 按候选将 2.4.172 升至 2.4.173，check、build、deploy 均通过。
- 44 项回归通过，受管目录前后均为 75 个。PCL Rhythmc 3.0/mods 仅一个 rhythmc-maker-2.4.173.jar，构建 JAR 与安装件的 fabric.mod.json 版本、模组 ID、核心类和 SHA-256 AF61DDA3CE10749994FE91E78EBC90FD7512B00D18F127248C657F17AFF723D8 均已核对。旧版已备份并维护最近 10 个版本的校验清单。没有启动 PCL，本轮没有在游戏内点选原生文件对话框。
- 仅替换用户指定的一份歌曲包，先归档原始数据并核对摘要，再做同目录切换。以 -PverifyInstalledMessage verifyMessage checkOfficialChart 从实际路径读回通过，官方 RmccReadBack 同时验证迁移副本、新版导出和实际目标。上游场景发布另有社区编号要求，本地场景仍保留稳定 ID。
- 功能、回归及格式说明仅暂存本轮 16 个文件，提交 ef80b86 已推送至 origin/main 并核对远端。未提交任何歌曲包、临时校验脚本、依赖缓存或用户数据。

### 2.4.174 · 区域编辑器独立设置和常驻详情
- 基线 d496c19，区域界面沿用 9ea8ebe。首次 gradlew.bat compileTestJava --offline --build-cache --console=plain 失败。移除独立音符编辑器时发现轨道构建仍使用三参数 queueChartSave 的轻量快照，需保留共享保存路径。
- 保留轨道共用的保存入口，移除独立编辑器的物品注册、面板、网络和绘制钩子，历史回归用到的专用类型只编入测试源集。gradlew.bat regionEditorRegression regionPatternRegression chartMenuExportRegression noteWorkspaceRegression noteWorkspaceRepairRegression instantNoteWorkspaceRegression noteEditingRegression --offline --build-cache --console=plain 全部通过，旧快捷栏槽位为空。
- 首轮隔离 gradlew.bat -I build/toolbar174.gradle runClient 通过。屏幕提交后的帧已验证常驻、R 和 Esc、输入框、连续粘贴、空槽和物品未注册。1220×720 下旧版居中尺寸会遮挡 WebGUI 的一部分，继续为右侧预留实际宽度。
- 第二次隔离 runClient 通过，复测手持切换后 A/B 与音符数量一致。按 WebGUI 实际边界缩放独立设置，1220×720 单排四键、854×480 两行四键，右上角选中数均可见。两次退出时 WebGUI 的 CefClient.cleanupBrowser 均出现已有 ConcurrentModificationException，其后全部维度已保存，未改 WebGUI 关闭流程。
- JDK 25，gradlew.bat deploy --offline --build-cache --console=plain 运行 2m 41s 成功。deploy 的 bumpPatchVersion 按候选提升 2.4.173 → 2.4.174，44 项回归通过。已检查产物无独立音符编辑器的界面、物品文件、网络协议和测试夹具。
- PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.174.jar 已安装，版本及 SHA-256 ED4A45DABF937C29909A10A0518215092BBA1D647D9D9AC582C168ACC3A9B17F 与构建件一致。旧版已备份，保留最近 10 个版本和校验清单，受管目录前后 75 个。实机为隔离开发客户端，本次未启动 PCL。
- 功能提交 9588e9e 已推送并核验 origin/main。旧回归使用的 NOTE_WORKSPACE_ITEM 常量仅指向空气，未注册任何替代物品。未改动现有回归用例或其他工程数据。

### 2.4.175 区域编辑工具与手持模型
- 7b07153 干净起步，界面基线 9588e9e。JDK 25 离线 regionEditorRegression regionPatternRegression 成功（30 种排列、17 种曲线），29 秒。旧 Java 回归引用的退役操作仅允许查看原件，网络请求拒绝。
- 首轮隔离客户端 runClient -I build/toolbar175.gradle 成功，TOOLBAR QA PASS，已核对设置虚化及六轴控件提交画面。退出日志出现 CefClient.cleanupBrowser，世界保存及进程退出正常。小窗持斧偏大，继续调整。
- 增加 regionBatchRegression，和 regionEditorRegression、regionPatternRegression 一并通过（24 秒）。覆盖逐轴修改、未选轴保留、入场开关、数值越界、HOLD 限高、选区重算与中心互换。
- 第二轮隔离 runClient（77 秒）通过，TOOLBAR QA PASS。实测 G 复制、菜单内 G 属性、生成模式路由、缩放 X 与旋转 Y 联选、收起后保留左右镜像、切换物品、设置虚化。未复现首轮退出异常。原版 handheld 默认第一人称音叉靠右，继续校准。
- 第三轮隔离 runClient（84 秒）通过，TOOLBAR QA PASS。G 正式写入单个测试音符的 X 缩放及 Y 旋转，确认修改数和选中数均为 1。音叉第一人称位置已校正，退出存档正常。交互分组参考 https://axiomdocs.moulberry.com/editor/intro.html 的 Tool Options、复制与翻转。
- gradlew.bat deploy --offline --build-cache --console=plain（JDK 25）3m 48s 成功，45 项回归通过，bumpPatchVersion 将 2.4.174 递增到 2.4.175。build.gradle 仅登记新增回归，客户端 Mixin、语言和物品资源用于手持动画、应用键说明及模型。
- 2.4.175 产物 build/libs/rhythmc-maker-2.4.175.jar，版本、类、模型资源与 SHA-256 03C5FEAB42574AF7BA83C560DBC5DE60B5C2DCB6AFCD354AFAC98A32ABD0C4D9 校验通过。PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.174.jar 独占检测失败，旧包已备份并校验，留存 10 份及清单。部署 pending replace，主工程 tools/deployment/replace-2.4.175-20261226-231850.ps1，PID 4340 从 2026-12-26 23:19:27 +08:00 起限时两小时。PowerShell ChangeExtension 空后缀保留句点，按实际文件名 replace-2.4.175-20261226-231850..json 和 replace-2.4.175-20261226-231850..log 复查，已确认进程和首条等待日志。未终止游戏，后续核对标记和实例 JAR。
- 本地提交 b2ce9d5 已推送 origin/main，ls-remote 核对一致。复查 PID 4340、标记和日志正常，23:19:57 仍待旧包解除占用。
- 上轮 2.4.175 复验已生效。2026-12-26 23:25:53 后台完成替换，核对 PCL 目标元数据、资源、SHA-256 03C5FEAB42574AF7BA83C560DBC5DE60B5C2DCB6AFCD354AFAC98A32ABD0C4D9 一致，移除 done 标记。

### 2.4.176 区域定位与工具造型
- 以 a4fc3c8 干净工作树、b2ce9d5 的界面为基线。参考 https://axiomdocs.moulberry.com/builder/buildertools/move.html 的视向滚轮逐格移动和确认机制。
- 2.4.176 首轮 JDK 25 regionEditorRegression regionBatchRegression 通过（28 秒），选区复制保留原件，轨道纵向按分拍换算。
- 隔离 runClient -I build/toolbar176.gradle 首测 1m47s 成功，TOOLBAR QA PASS。实测按分拍推拉、转向换轴、R 保持偏移、G 复制一个音符和撤销、越界预览、右键移动和撤销、左键及 Esc 取消。客户端退出有并发修改异常，随后所有维度已保存。
- regionPlacementRegression、regionBatchRegression、regionEditorRegression 均通过（21 秒），覆盖视角轴向与反向、分拍换算、场景坐标、HOLD 复制分组、撞位和越界、独立撤销。
- 二轮隔离客户端成功（88 秒），新建测试场景，3 格复制和撤销、重叠移动一格、撤销、越界整批拒绝、删除均成功，未复现首轮 WebGUI 退出异常。截图发现窄面板场景定位按钮截掉了 G，继续修复。
- 三轮隔离客户端成功（96 秒），双模式复测和截图确认按钮完整。退出时再次出现 WebGUI CefClient.cleanupBrowser 并发修改异常，所有维度已保存，进程成功退出。滚轮由隔离测试入口注入位移，未接管物理键鼠。建模查阅 Tetra 与 Create: Pneumatic Tools 的工具分件与材料说明，原创像素网格与立体斧刃。
- JDK 25 gradlew.bat deploy --offline --build-cache --console=plain 成功（3 分 44 秒，46 项回归），bumpPatchVersion 仅递增一次至 2.4.176。build.gradle 仅登记新增的 regionPlacementRegression。源码、模型和 WebGUI 用于定位交互、校验与手持造型。
- 2.4.176 新版 build/libs/rhythmc-maker-2.4.176.jar 校验类文件、资源、元数据、版本和 SHA-256 92450069CF240535C31C1B32D1C72D64F9B0CD0E3EB41B38B8662723162F52EB 通过。PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.175.jar 正在占用。原版已备份（保留 10 份并更新清单）。部署 pending replace，主工程 tools/deployment/replace-2.4.176-20261227-001442.ps1，日志 .log 和标记 .json 同名。PID 26204 自 2026-12-27 00:14:50 +08:00 起等待 2 小时，首条等待记录和进程已核对。脚本使用 Substring 去掉 .ps1 后缀，避免双句点。
- 功能提交 15989dd 已推送 origin/main，ls-remote 复核一致。复查部署标记 pending，未终止游戏。
- 2.4.176 延迟部署 00:52:51 已生效，目标 SHA-256 92450069CF240535C31C1B32D1C72D64F9B0CD0E3EB41B38B8662723162F52EB、资源及版本均已复验，已删除完成标记。

### 2.4.177 三种音符生成方式
- 功能与 UI 基线 15989dd，工作树 000538e 初始干净。按用户要求先完成整批检查与实机，再集中修复复测。
- 第一轮 JDK 25 `gradlew.bat compileJava --offline --build-cache --console=plain` 成功（17 秒），尚未验收功能。
- 首轮 `gradlew.bat regionEditorRegression regionPatternRegression regionBatchRegression regionPlacementRegression regionGenerationRegression --continue --offline --build-cache --console=plain` 五组通过（39 秒）。
- 首轮 `gradlew.bat -I build/toolbar177.gradle runClient --offline --build-cache --console=plain` 成功退出，隔离客户端 33 步中 7 条断言未通过。测试选区已有 3/4 个音符，整段撞位拒绝后，读取、撤销及清理数量不符合夹具假设。蓝噪声 48 个与预览一致，替换为 36 个 HOLD 端点、撤销恢复通过。发现百分比符号缺失、配置预览位置偏低、自动随机刷新后旧预览易误导，统一处理后复测。
- 集中修改后复跑同一组五项区域回归（含新 RegionGenerationRegression），44 秒通过。
- 集中复测 `gradlew.bat -I build/toolbar177.gradle runClient --offline --build-cache --console=plain`（1 分 54 秒）隔离客户端 TOOLBAR QA PASS，保存退出成功。先核实临时测试段原有 8 个音符、撤销后还原 8 个。验证 R/G、8 个曲线音符、捕获及保存、改名/删除、JSON 文件导入导出处理、拖动旋转及滚轮缩放、点击应用自动切自定义、过短拒绝、镜像只放一段、随机结果一致、替换和历史。854×480、1220×720、1500×1000 截图，百分号及预览已核对。未操作真实系统文件对话框，未在 PCL 全模组实例测试。
- 补充覆盖 `gradlew.bat -I build/toolbar177x.gradle runClient -x compileJava -x processResources --offline --build-cache --console=plain` 复用已编译代码，1 分 40 秒 EXTRA QA PASS。17 条曲线和 16 张配置逐一请求真实服务器预览，核验 X/Y 尺寸、冲突计数、白噪声 DODGE、空网格、仅一个 XY、固定拍长 HOLD 与非法高度拒绝，世界保存完成。测试通过客户端内部探针设置参数，部分控件未逐一手动点击。复核 16 个交付文件、关键方法唯一、75 个目录无变化。
- `gradlew.bat deploy --offline --build-cache --console=plain` 2.4.176 → 2.4.177，3 分 22 秒 BUILD SUCCESSFUL，47 个回归任务，57 项任务中执行 54 项、3 项已最新。`build.gradle` 仅新增生成器回归任务及 check 依赖。
- 已核验 build/libs/rhythmc-maker-2.4.177.jar（29287947 字节，SHA-256 45EBF0C02992B631142B54CB1E166B6070B01093342EEE7F63C2D5FD13283F28）、元数据、生成器类与资源。PCL Rhythmc 3.0/mods 的 2.4.176 仍被占用，已备份并校验，保留 10 份及 SHA256SUMS.txt。部署 pending replace，tools/deployment/replace-2.4.177-20261227-011819.ps1、同名 .json 和 .log，PID 19252 自 2026-12-27 01:18:27 +08:00 最多等待两小时，已检查进程及日志。下次复验目标 JAR 与标记。
- 本地提交 862baec 已通过 Git HTTP/1.1 非强制推送；ls-remote 核实 origin/main 与 HEAD 一致。应用结果和实机截图在隔离环境中验证，PCL 部署仍为 pending replace。

- 2.4.177 于 2026-12-27 01:20:00 完成替换。已核实实例版本、资源和 SHA-256 45EBF0C02992B631142B54CB1E166B6070B01093342EEE7F63C2D5FD13283F28，移除 done 标记。

### 2.4.178 区域编辑器界面整理
- 初始工作树 8381c93 干净，沿用已实测的 862baec（2.4.177）。主目录已有 505 项改动保留。
- 首次 `gradlew.bat -I build/toolbar178.gradle runClient --offline --build-cache --console=plain` 编译失败，RegionScreen 841 行之前残留旧应用按钮条件，移除重复并复核方法数量。
- 修正后 `gradlew.bat -I build/toolbar178.gradle runClient --offline --build-cache --console=plain` 1 分 17 秒通过，TOOLBAR QA PASS。隔离客户端实际点击页签、展开 16 张图卡、选择、自定义读取、应用预设、收起展开、R 退出；检查 854×480 和 1220×720 提交画面。发现空自定义页留白多、提示跟随鼠标遮挡预览、分数栏右端未对齐，将统一调整后复测。
- 定向回归 `gradlew.bat regionEditorRegression regionPatternRegression regionBatchRegression regionPlacementRegression regionGenerationRegression --continue --offline --build-cache --console=plain` 25 秒通过。改动限定为 RegionScreen、PhraseView 与说明/经验文档，检查关键方法各 1 处、无重复、目录 75 个无变化。
- `gradlew.bat -I build/toolbar178.gradle runClient --offline --build-cache --console=plain` 第二轮实机复测通过（1 分 21 秒，TOOLBAR QA PASS），已核实配置预览拖动、网格点击/清空/反选及两种分辨率的 16 张图卡。使用隔离 Fabric 客户端输入探针及帧提交截图，未启动 PCL 完整实例。
- `gradlew.bat deploy --offline --build-cache --console=plain` 自动递增 2.4.177 → 2.4.178，2 分 32 秒 BUILD SUCCESSFUL，47 个回归任务通过，57 项任务中 54 项执行、3 项已最新。
- PCL Rhythmc 3.0/mods 已完成替换，build/libs/rhythmc-maker-2.4.178.jar 与部署产物版本、资源和 SHA-256 一致（29291784 字节，A228E89B24834BDF4AFA74C919C5FDFD16F36F36701F70D3900E91599378651A）。backups/releases 已备份 2.4.177，保留 10 个版本并更新 SHA256SUMS.txt。
- 本地提交 f9b8dae 已推送至 GitHub main。非强制 HTTP/1.1 push 成功，ls-remote 核实远端提交一致。

## 2.4.179 · HOLD、物品和首次加载，发布资源整理
- 基线 66ae157（2.4.178 界面 f9b8dae），独立工作树。JDK 25，gradlew.bat compileJava processResources holdPlaybackRegression uiReadabilityRegression --offline --build-cache 通过。TinyFD 由 1.21.11 客户端提供，无额外 implementation 也能编译。
- 首轮 runClient 使用全新游戏配置和测试世界副本，构建成功，平台标记、三套轨道和 HUD 通过。两条 HOLD 数量断言错误，间隔两格会自动补一个中间音符，待修正临时探针。发现 .wmc 仅为页面缓存，需另设 WMC_RUNTIME_DIR 检查首次下载。
- 隔离 runClient 第二轮（WMC_RUNTIME_DIR 指向全新 build/toolbar179-native，全新配置及存档副本）成功。记录 DOWNLOADING → READY，starterHud=false，自动下载并解压 libcef.dll。测试计入中间段后 HOLD 两条路径及三种轨道模板通过，平台首次安装标记存在。用户指定最终物品为矿车和钻石斧，下一轮核验。
- 最终 runClient 通过，原版矿车、钻石斧在快捷栏和第一人称均已截图核实。WebGUI 页面加载结束、纹理就绪、教学窗关闭、轨道模板和 HOLD 均通过。目录索引对照 73 个 src/docs/gradle 子目录，展开文档 Java 缩写后遗漏和失效路径均为 0。
- gradlew.bat deploy --offline --build-cache --console=plain 按任务规则递增 2.4.178 → 2.4.179，3 分 26 秒通过，47 个回归任务和新增 verifyMakerDistribution 通过，58 项任务中 56 项执行。发布比较应等待 remapJar 完成。3 NBT 与 4 MCA 按新路径逐字节比对、18 个保留依赖逐字节比对、ZIP 完整性和外部前置声明通过。
- build/libs/rhythmc-maker-2.4.179.jar 为 22965231 字节，SHA-256 F16795E9B52D8D9A9F06DADA64829A8BA69A9E7A9A3C11276C05FB8112715D8E。外部模组要求取自包内 Arcade 与 WebGUI 的 fabric.mod.json，本机 Fabric API 和 Fabric Language Kotlin 符合。PCL Rhythmc 3.0/mods 的 2.4.178 被占用，已校验旧包备份并保留最近 10 版，更新 SHA256SUMS.txt。pending replace，主工程 tools/deployment/replace-2.4.179-20261227-021112.ps1 和同名 .json/.log，PID 11136，从 02:11:27 起限时 2 小时。实机为隔离 Fabric 客户端，未在完整 PCL 重启验证。
- 本地实现提交 8e5ac7e 通过 HTTP/1.1 推送到 GitHub main，ls-remote 与 HEAD 一致。部署脚本和状态日志已核验，仍待旧实例释放文件，下次任务复验。
- 后续复验：2.4.179 已于 02:12:39 完成后台替换，已复验安装包版本和 SHA-256，清理 done 标记。

## 2.4.180 · 个性化与外观工坊
- 以 42cfa2d（2.4.179）为基线，在独立工作树编写工坊、声音与模板逻辑。JDK 25，gradlew.bat compileJava processResources --offline --build-cache 首轮通过。待完整验证。
- UI 联编发现 StyleScreen 跨包访问内部路径校验，改为由外观包导出方法本身拒绝覆盖内部库。
- gradlew.bat personalizationRegression editorTrackBuildRegression playbackFlowRegression --offline --build-cache 通过，1 分 47 秒。检查全部 75 结构、各源尺寸全量拉伸、手改保护、异常文件拒绝、文件往返与五档音效持久化。
- 首次 QA 命令的 -Pmod_version 参数未在 PowerShell 加引号，小数点被拆分为任务名；已整体引用。
- 2.4.180-qa.1 隔离存档 runClient 通过，7 张帧截图和服务端断言。外观工坊白色羊毛出现黑紫缺失纹理，原版定义指向 minecraft:block/white_wool。纳入集中修复。
- PCL Rhythmc 3.0 首轮 111 模组，隔离存档自动检查 STYLE QA PASS，1920×1080 帧图确认白色羊毛贴图异常。集中修复模型引用、取材和持续挖掘拦截、预览角度和面板高度、判定框材质恢复、拉伸边缘和外观包截断检测。QA.2 以独立 init 脚本执行 remapJar 通过。
- QA.2 的 PCL 全量复测完成，白羊毛与手持模型、拉伸预览、取材、起点和播放平台材质、离开恢复草稿等通过。新增的整拍世界方块断言失败一项。首拍有绿色起始拍标记，旧逻辑移开标记会写死红色混凝土，需按外观恢复后核对两列。
- 整拍标记改为按尺寸读取 BEAT 样板，移开时只恢复高亮覆盖的格子。QA.3 remapJar 通过，20 秒。
- QA.3 在 PCL Rhythmc 3.0（Minecraft 1.21.11、Fabric Loader 0.19.5，111 个模组）隔离存档跑完，STYLE QA PASS。共 58 项成功记录，含 8 张 1920×1080 帧图。两次移动标记均恢复自定义整拍材质，起点及播放平台真实方块、尺寸切换、菜单还原和草稿恢复通过。
- gradlew.bat deploy --offline --build-cache --console=plain 成功，3 分 2 秒，48 个回归、check、verifyMakerDistribution 全部通过。正式 JAR 的 CRC、18 个嵌套依赖、7 个经典模板资源与羊毛模型正常。512 个正式类中 511 个与 QA.3 字节一致，另一个类仅撤销测试配置路径重定向。正式包无测试入口，临时存档已移出实例。
- 已部署并核对 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.180.jar，SHA-256 09699B8D146B8020D76559839891BD7654E089CE2D48359C4B0F2FF8E2DC160A，仅留这一份 Maker。构建脚本仅登记新增回归，gradle.properties 由发布任务递增，新增物品模型描述用于白色羊毛，源码与输入混入用于接入外观及音效。实机自动检查使用隔离配置和存档，未逐一手点原生文件选择器、主观听辨音色或强制终止进程模拟崩溃。
- 实现提交 d714adc 已推送 GitHub main，使用 git -c http.version=HTTP/1.1 ls-remote 核对远端与本地一致。

## 2.4.181 · 外观工坊标注与材质预览
- 基线 cbf0a2a（2.4.180，工坊实现 d714adc），沿用独立工作树。通过本地 1.21.11 Yarn build.6 依赖确认 BakedQuad、Vector2f、AtlasManager 与 ImDrawList 接口。gradlew.bat compileJava processResources --offline --build-cache 通过，6 秒。
- 开发客户端首轮进入外观库后触发 ImGui 窗口栈断言。检查 1.21.11 的 AtlasManager 注册逻辑，Sprite 携带纹理 ID，AtlasManager.getAtlasTexture 要求定义 ID。改为从 TextureManager 按纹理 ID 获取当前图集并隔离预览异常。
- 隔离客户端第二轮 runClient 完成，STYLE QA PASS。纹理、WebGUI 目标与材质、五个标签、尺寸切换无重复和离开清理均通过。帧图发现预览尺寸控件偏出右边界、平台标注容易被屋顶遮住，继续调校并复测。
- 第三轮 runClient 构建通过，帧图中尺寸控件及两座平台标注可见。9×5 标签计数断言未通过，检查发现临时探针查询高度只到 Y=74，而抬升后最高标注位于 Y=75.75。扩大测试查询框并改为逐尺寸核对数量。
- 1330×768 开发客户端实机 runClient 成功，1 分 23 秒，STYLE QA PASS。79 条成功记录含 10 张帧图。15 种尺寸各有五个不随存档保存的标注，退出清空。对照 920×550 帧图复核实际材质和菜单、目标方块与保存状态。Node 检查脚本语法、工坊与大厅往返更新通过。退出时再次出现已有的 WebGUI CefClient.cleanupBrowser 并发修改异常，所有维度正常保存，客户端退出码 0。
- gradlew.bat deploy --offline --build-cache --console=plain 成功，3 分 14 秒。48 项回归与 verifyMakerDistribution 通过。正式包 CRC、18 项内置依赖、7 份模板、材质绘制入口、侧栏页面及无 QA 入口检查通过。发布任务更新 gradle.properties，源码与资源改动仅涉及工坊标注、管理与拉伸布局、预览和工坊侧栏。
- 已按工程规则备份 2.4.180 并维护最近十份备份，正式包已部署至 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.181.jar，SHA-256 EB238C6FB0E2C887CFDB41B88C675BE02033C514C56447D9F317C004D330D3AB。本轮使用 58 模组开发客户端和隔离存档实测，未重新启动完整 PCL 实例。
- 实现提交 dd64594 已推送 GitHub main，并通过 git -c http.version=HTTP/1.1 ls-remote 核实。

## 2.4.182 · PCL 外观工坊验收与 WebGUI 退出
- 以 3882d86（2.4.181）为基线，主目录原有 505 项改动，独立工作树起始干净。JDK 25 离线 remapJar 生成首轮 QA.1 通过，24 秒。业务代码尚未修改，测试仅重定向个性化配置、加载指定隔离存档、记录界面与 CefClient 清理回调。
- 首轮 PCL 111 模组，854×480，94 条成功记录含 17 张帧图。退出前 3 个浏览器先关闭 2 个，全局清理仅余 1 个，观察到同步回调移除自身，未抛异常。QA.2 额外打开两个本地空白 WebGUI 页面复现多视图关闭，remapJar 23 秒通过。
- QA.2 在同一 PCL 实例准确复现：CefClient.cleanupBrowser(-1) 在 AWT 线程遍历 HashMap.values，size=3；close(true) 同步回调 cleanupBrowser(1) 后 size=2；下一次 Iterator.next 触发 ConcurrentModificationException，未返回全局清理。游戏存档正常保存。
- 集中修改后 QA.3 remapJar 成功，20 秒。工坊 WebGUI 的 Node 状态切换、按键清理与显示通过。
- QA.3 工坊全项复测通过，含每种尺寸的无阴影标志检查。PCL 111 模组退出清理在 AWT 线程从 3 逐步降到 0 并返回，全维度保存成功。对照截图 9×5 斜视墙顶仍遮住文字末端，追加宽度补偿后再跑相同完整流程。
- 仅为宽轨增加标注高度补偿，QA.4 remapJar 通过，28 秒。
- QA.4 在 PCL Rhythmc 3.0 的 111 模组下再次完成全部 109 条成功记录（含 17 张截图），9×5 同角度复测说明已避开墙顶。复测两次 CEF 3→2→1→0，均完成全局清理，退出未见并发修改异常，所有维度已保存。
- gradlew.bat deploy --offline --build-cache --console=plain 通过，3 分 21 秒，48 项回归、check、verifyMakerDistribution 通过。正式包 CRC、18 个嵌套依赖、模板、WebGUI 页面及清理 Mixin 正常。与实测 QA.4 对比 516 个发布类仅 Personalization 的配置根路径不同，未打入探针、截图和退出跟踪入口。
- 已备份 2.4.181 并维护十份 SHA-256 清单，正式部署 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.182.jar，SHA-256 DA66143C4170ED3958936289A95937AFA497C5AB684D19B9E5AF79F6FDBA4434。部署目录仅一份 Maker，隔离存档已移出。工坊源码及 WebGUI 资源用于无底板、无阴影、常规字重标注和紧凑提示，客户端 Mixin 配置仅增加 JCEF 关闭遍历快照，发布任务更新版本。系统文件对话框未逐项手点，导入导出使用隔离文件。
- 实现提交 4f8037f 已推送 GitHub main，已使用 git ls-remote 验证远端完整提交号。

## 2.4.183 · 特效编辑器 2.0 参数与文字动画
- 基线 bd6706a，参数视图沿用 93e86ac。compileJava processResources 首次未通过，参数编辑器精确替换遇重复标签停止，尚未接入共用曲线视图。
- compileJava processResources 再次通过。曲线小图和 34 种缓动标签共用原检查器实现，色盘使用本地 ImGui 1.86.1 API。
- 隔离 runClient 第一轮（58 模组，1330×768）启动成功，测试谱创建 TextDisplay 并截取 6 张编辑器画面，待逐图复核。
- textMotionRegression 首次通过。复核实机内容、外观、入场、强调、关键帧与变换六页，发现分轴标签重复、外观字段排序不同、动画说明挤占可用高度，继续调整。
- 第二轮隔离 runClient 通过。进入 B 播放区视角，实机看到青紫渐变及带透明度的背景。通过测试窗口内的 ImGui 输入打开渐变和 RGBA 选色弹窗，检查 9 张截图。检测并修正动画说明、轴名和字段排序。官方示例 StudioFx、StudioOps、GradientSpec、EffectFactory、GpTextDisplay 确认参数与单位。
- textMotionRegression effectClipsRegression 联跑通过，涵盖保存重载、2.0 旧功能、跨 BPM 秒数预设、角度换算与新动画。目录核对 73 个目录，无遗漏和过期路径。
- 第三轮隔离 runClient 通过，窗口内点击添加色标、应用渐变、RGBA 改色、菱形打帧、动画禁用及恢复均写回，禁用期间手动帧保留。11 张截图。测试辅助入口只通过 build/ 下的临时 Gradle init 加载。
- gradlew.bat deploy --offline --build-cache --console=plain 正式构建 2.4.183 成功，耗时 2m 56s。49 项 Regression 与 verifyMakerDistribution 通过。build.gradle 只新增 textMotionRegression 并接入 check，gradle.properties 由发布任务递增一次。
- 发布包 23,090,202 字节，18 个内置依赖、CRC、版本、模板资源和临时探针排除检查通过。已备份 2.4.182 并维护最近 10 版 SHA-256 清单，部署 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.183.jar 并校验 SHA-256 0F88CA8E98152AC1BDDDA1C63C9A15640996F22E46C81787E584020828D81AA7。本轮未启动 PCL 整包，未逐一实机播放全部 30 种效果。
- 实现提交 74c6f8b，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 已确认 74c6f8b80c5d5f1c4a0f1ac78346ee3bede536d1。保持主工作目录已有改动不动，开发和发布使用 codex/chart-export-menu 独立工作树。

## 2.4.184 · 工坊空气、时间轴帮助和特效预览
- 1fce136 起步，设置帮助 9588e9e、工坊 4f8037f、轨道 1893864、特效 74c6f8b 为相应已发布基线。compileJava processResources 通过，使用本机 1.21.11 GUI 图集和 ImGui 字形 UV。
- 第一轮隔离 runClient（58 模组）通过，工坊白字、清空/撤销/重做/填回/重置/保存、四种时间轴与色表、三组动画和候选列表悬停均有截图。药水测试点到输入框下方，第二轮改为依据实机位置展开复查。
- workshopHelpRegression、settingsHelpRegression、personalizationRegression、effectEditorPresentationRegression 均通过。75 份含空气结构存档、整条清空后 15 尺寸拉伸、结构安全、33 个药水映射及 30 种只读悬停动画覆盖。
- 第二轮隔离 runClient 成功，18 张截图。用客户端准星对准已挖空的样板回填，确认未修改后方实心墙。通过工具条和 F1 打开时间轴帮助，Esc 返回，特效色表切页与药水条目选择成功。所有 33 个药水精灵均从 GUI 图集解析成功，悬停不新增动画或帧。
- gradlew.bat deploy --offline --build-cache --console=plain 正式构建 2.4.184 成功，耗时 3 分 4 秒。50 项回归及 verifyMakerDistribution 通过。build.gradle 仅新增 workshopHelpRegression 接入 check，gradle.properties 由发布任务自动递增。
- 正式包 23,104,093 字节，18 内置依赖、无临时测试入口、CRC 与版本一致，已部署 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.184.jar，SHA-256 C8049975410FD57EF00E908C1FAF7B0120E0BB72287843EDF0B51AF15EED37D1。已维护最近 10 版备份。实机使用 58 模组隔离客户端，本轮未启动 PCL 整包，未逐键操作全部快捷键或目视逐一检查所有 30 个预设。
- 实现提交 c3f0462，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 核对 c3f0462548f354a994d38b5936439421fa982770。工作树 codex/chart-export-menu 已隔离主目录原有改动。

## 2.4.185 · 外观工坊原版操作与平台联动
- 基线 8a034fd，工坊和管理界面 c3f0462、4f8037f、dd64594。使用本地 Yarn 1.21.11 build 6 映射、存档区域与 GUI 代码核对，原点中心 X=0.5，原有默认播放结构与 PLAY 存档高度固定。gradlew.bat compileJava processResources --offline --build-cache --console=plain 通过，12 秒。
- workshopPlatformRegression、personalizationRegression、workshopHelpRegression 通过，51 秒。逐格比对 15 种尺寸的经典播放结构、方向状态和存档。
- 隔离客户端 runClient（58 模组）首次通过，1 分 22 秒。795×480 实际帧验证入口、工坊、拉伸与缩放，原生 attackBlock 与 interactBlock 验证挖空、横向原木、撤销重做及只读平台保护。实际播放结构逐格比对 15 种尺寸均通过。
- 第二轮隔离 runClient 成功，1 分 6 秒。客户端确认 (-8.5,66,27.5) 朝向 180°，点击自动拉伸、预览、确认生效，左键拖动与滚轮缩放通过。同步更新设置操作说明、轨道调宽高时的默认舞台刷新和旧舞台清理高度。
- gradlew.bat deploy --offline --build-cache --console=plain 成功，耗时 3 分 55 秒，51 项回归及 verifyMakerDistribution 通过。build.gradle 注册工坊平台回归，gradle.properties 由发布任务更新版本。正式包 23,104,798 字节，CRC、18 个内置依赖、模板和测试代码隔离通过。
- 部署 pending replace。构建产物 build/libs/rhythmc-maker-2.4.185.jar，SHA-256 EFDE992E9BA1DF877835E5FAE782C4F4D53CF6FC825D6FBA3969E3DA8F1ABC38。目标 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods 下 2.4.184 被占用，已备份并维护最近 10 个版本及清单。主目录 tools/deployment/replace-2.4.185-20261227-090134.ps1、同名 .log 和 .json，进程 19852 已核对，最多 7200 秒，释放后校验替换。未通过 PCL 整包实测，未量化入口转动帧率，未逐一实测所有窗口比例与旧存档恢复。
- 实现提交 ac8c088，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 核对 ac8c0888ac8b9071ae9ed191b43c76a6c7141de4。开发和发布在 codex/chart-export-menu 工作树，主目录已有改动未提交。

## 2.4.186 · 特效编辑器 2.0 参数与播放预览
- 以 ec5386f 和 c3f0462、74c6f8b、1893864 的已发布界面为基线。上轮替换进程 19852 初查仍在运行。标题、动画时长、跟随、滑条与折叠首轮 compileJava processResources --offline --build-cache 通过，12 秒。
- 首次合并回归停在 compileJava，缺少三项集合导入且预设校验局部变量重名，未部署。
- 修正后 gradlew.bat effectClipsRegression textMotionRegression editorStageViewRegression textDisplayPlaybackRegression playbackDisplayInterpolationRegression effectEditorPresentationRegression editorTimelineControlsRegression --offline --build-cache 通过（50 秒）。
- 隔离 runClient 首轮进入初始化后以 NTSTATUS 0xC0000005 退出，尚未开始游戏内检查。
- 复启隔离 58 模组客户端成功。-120 下暂停实体复用、锁定药水及跳转结束正常，探针有 6 项失败，截图确认插入沿用了前一事件所在的行，未生成目标标题、隐藏音符，排查插入路径并复测。前次 2.4.185 已释放，核对实例哈希版本后清理完成标记。
- 建好两条专用行后 runClient 正常退出。隐藏 → 删除 → 新增 → 删除四次均核对实体及过滤器正确，标题已送达，药水列表探针点击了第二行却只检查速度，需改为按实际选中 ID 验证。
- 新增 studioPlaybackRegression，独立运行通过（26 秒），核验跨 BPM 换算、手输超滑条、保存、透明背景、入出场锚定、隐藏草稿更换/清空与隔离、药水顺序、组合动画。
- 最后一次 -I build/fx186.gradle runClient 通过，FX QA PASS。1/12 标题、七种优先药水、跟随与动画截图正常。offsetMillis=-120，冻结样本 0.255s 期间标题计时稳定，速度过自然时长仍有效，跳到末尾移除。检测隐藏、删除、重新新增、再删除及暂停实体身份、负时间 -0.12、恢复推进、真实音频启动与暂停（0.840 秒）。
- 2.4.186 正式 .\gradlew.bat deploy --offline --build-cache --console=plain 成功，52 项 Regression、verifyMakerDistribution、check、build 和 deploy 均通过，耗时 4 分 19 秒。build.gradle 仅新增回归注册，gradle.properties 按发布流程升版。
- 已部署到 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.186.jar，唯一 Maker 包，与 build/libs 对应版本及 SHA-256 4C8421DC3F143BE072458719A199A79F5CB8ADE300D5A07900FA00434A147C44 一致。CRC、18 个嵌套依赖、模板、Mixin、无测试探针及 73 个第一方目录核对通过。备份保留 10 版。测试为开发客户端，未在 PCL 完整整合包复测，未量化动画帧率。首次启动原生退出原因未确定，同配置后续启动正常。
- 实现提交 77d5cba，经 git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 核对 77d5cbaa1341c9df165505ada2c6c8878cc94a79。使用 codex/chart-export-menu 工作树，主工程已有改动均未提交。补充说明，首轮探针未先通过 addTrack 创建标题和隐藏音符的唯一轨道，修正后按实际先建轨再插入的流程验证。

## 2.4.187 · 轨道分拍重建和滑条步进
- 基线 f6c7a07（2.4.186），界面参考 c3f0462、6653871、931b85d、77d5cba。主目录 505 项已有变更隔离。Minecraft MCP 此会话不可用，用本地 1.21.11 Yarn JAR 与 javap 核对加载票、区块和写入标志。PCL 日志 7404 列、1004 音符重建用时 33463 / 28262ms。独立 QA 存档按同规模构造，原版代码 gradlew.bat -I build/grid187.gradle runClient 正常退出，计时 61691 / 66326ms，第三轮达到探针超时，旧逻辑分三段重复加载区块。
- 初版客户端 runClient 启动成功。测试探针在进谱异步初始化结束前替换数据，导致 FETCH 尚未到达即发分拍请求，未收到请求回执，超时。添加等待已加载、状态就绪、发送成功的条件。
- 独立测试 grid187c：速度上下限和三轴取整通过，已生成轨道 8→12 计 2459 ms，12→8 计 2621 ms。首轮把 48 Beat 存档直接扩成 617 Beat，未生成过的 7404 列含区块生成花费 22470ms。探针误将 TAP 当作红石块，实际为 TNT，需按真实 ID 复核。
- 最终 gradlew.bat -I build/grid187d.gradle runClient 成功，58 模组独立存档 GRID QA PASS。构造 120 BPM、617 拍、1004 音符（含旋转和非整数位置），从请求发出至收到完成状态，初始化 8 分 8657ms，扩至 12 分 8109ms，缩至 8 分 2357ms，复扩至 12 分 2194ms。四轮检查完成提示、轨道长度、860/445/860/445 个方块形态音符（TAP 为 TNT）、装饰抽样、末端与旧屏障清理，通过。速度区间与三轴取整逻辑检查通过。注册短时加载票 editor_grid，预取上限 48 对区块，服务端同一遍处理旧音符、轨道差异与新位置，仍等待实体清理再通知。
- 定向 gradlew.bat editorTrackBuildRegression trackHudFeedbackRegression noteEditingRegression effectClipsRegression studioPlaybackRegression editorTimelineControlsRegression --offline --build-cache 通过，47 秒。
- 正式 gradlew.bat deploy --offline --build-cache --console=plain 成功，52 项 Regression、verifyMakerDistribution、check、build、deploy 通过，4 分 57 秒。按发布任务自动升版 2.4.187。
- 发布包 build/libs/rhythmc-maker-2.4.187.jar 已安装至 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods，版本、唯一包及哈希 998BB6D9E17D99AC148D3E1EF1EACF6F4BB4299A61F140E6BFB469F680544345 一致，18 个嵌套依赖、CRC、模板、无测试探针及 73 个第一方目录核对通过，备份保留 10 版。以上耗时来自独立客户端，未在 PCL 原谱复测，不能外推至任意长度及机器。
- 实现提交 e9d4700，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 校验 e9d4700a85cd1200921bfa0e12c9f95ed96a169d。

## 2.4.188 · 文本动画贴边、滑条及首帧背景
- 从干净的 c9607a1（2.4.187）开始，界面依据 e9d4700、77d5cba 与用户截图，主目录 505 项已有修改隔离。本地 Yarn 1.21.11 javap 检查 TextDisplayEntity，默认背景 0x40000000，插值读取前一个背景。
- gradlew.bat textEdgesRegression textMotionRegression studioPlaybackRegression textDisplayPlaybackRegression effectClipsRegression --offline --build-cache 成功，1 分 23 秒。新增 textEdgesRegression，验证双端裁剪、缩放、短事件、禁用动画、编译播放和十分位取整。
- gradlew.bat -I build/fx188.gradle runClient 成功，1 分 46 秒，独立 58 模组客户端 FX QA PASS。检查实际帧缓冲的变换、强调、出场与舞台截图。中途定位、继续播放、同一实体换色及还原透明、从头播放，透明渲染数据 167 次，非零背景 0 次，有色 35 次。
- gradlew.bat -I build/fx188b.gradle runClient 成功，1 分 20 秒。FX QA PASS，1330×1061 实际帧缓冲缩放 X 两侧均为 2.88，缩放 Y 均为 2.9，检查打开后原始 2.8800001 未被覆盖。强调显示 0 至 6 拍，复用实体及从头播放通过，透明采样 182 次、异常 0 次，指定有色背景 35 次。
- 正式 gradlew.bat deploy --offline --build-cache --console=plain 成功，6 分 18 秒，53 项 Regression、check、build、deploy 通过。build.gradle 仅为新增回归任务变更，按发布任务自动从 2.4.187 升至 2.4.188。
- 日志与目标均为 2.4.187，完成发布备份和清单轮换至 10 版。build/libs/rhythmc-maker-2.4.188.jar 已部署 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods，唯一版本及 SHA-256 F30934429942545D5F8B387FA473E20BBE999A6F05A2477571287DA483D8DF6C 一致。CRC、18 个内置依赖、模板、无测试探针和 73 个目录通过。实机为独立 Fabric 客户端，未在 PCL 完整实例复测。
- 实现 f36d7bb，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 核对 f36d7bb8913cf55eecdb4d1ca8824b8f7a62622a。

## 2.4.189 · 正式播放音符出现距离
- 基线 b39127d（2.4.188），制谱器设置参考 d714adc 与流速实现 a807833。主目录 505 项已有修改隔离。
- 基线 gradlew.bat -I build/dist189.gradle runClient 成功 (1 分 40 秒)。独立正式播放 120 BPM、114 个音符，25 格，1× 时复用实体客户端从深度 -0.84 跳到 11.65，最低 11.403 格；新实体在 24～25 格。5× 最低 20.004 格。复用同刻的旧插值和离散采样跨过边界是两个独立问题。
- 初版 gradlew.bat -I build/dist189b.gradle runClient 构建成功，1 分 36 秒，探针有一组未通过。10 格 48 个、50 格 71 个、25 格 5× 42 个均准确；25 格 1× 最低 18.43 格，出现在同步截图附近。下一轮将截图和测量分离，同时记录服务端首次位置与客户端渲染帧间隔。
- gradlew.bat -I build/dist189c.gradle runClient 通过，1 分 28 秒。隔离 58 模组正式播放，客户端 25 格 1× 59 次、25 格 5× 41 次、10 格 1× 49 次、50 格 1× 71 次首帧采样，全部命中。服务端同步记录 60/43/50/72 次，偏差 0。设置页实际加减及设置持久化通过。此次在播放采样期间不执行同步截图，不能保证卡顿丢帧时所有帧都被渲染。
- 定向 gradlew.bat noteDistanceRegression playbackApproachRegression playbackFlowRegression stageEntranceRegression holdPlaybackRegression --offline --build-cache 通过，1 分 6 秒。新增回归覆盖整数上下限、四类音符、首次跨界、本地 Z、定位、实体复用间隔及清理。
- 正式 gradlew.bat deploy --offline --build-cache --console=plain 成功，6 分 5 秒。54 项 Regression 及 check、build、deploy 通过，发布任务自动升版 2.4.189。build.gradle 用于登记新增音符距离回归。
- 原实例日志与包版本 2.4.188。轮换 backups/releases 及校验清单，保留 10 版。部署 build/libs/rhythmc-maker-2.4.189.jar 到 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods，唯一包、版本、SHA-256 4E2A48D49AC6A077C41A4B12AAF91A497CC0C82CA72A64CC31218CF35AD2E5CC 一致，CRC、18 嵌套依赖、无 QA、73 个目录通过。实机为独立客户端，未重启 PCL。
- 实现 78f9187，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 确认 78f918786a3e8c0bda279b36bd389f69c92f33ff。

## 2.4.190 · 音符实际渲染轨迹
- 从 1693202（2.4.189）开始。此前首次实体坐标检查无法覆盖后续帧，新增独立客户端渲染层连续采样。主目录 505 项已有改动隔离。
- gradlew.bat -I build/motion190.gradle runClient 首次测试代码编译失败，临时探针换行符重复转义，改为按字符码追加。
- 基线 gradlew.bat -I build/motion190.gradle runClient 通过，2 分 6 秒。独立客户端同时记录 DisplayEntityRenderer.updateRenderState 返回的渲染深度、实体位置及传送插值时长。
- gradlew.bat -I build/motion190b.gradle runClient 成功，1 分 33 秒，正式播放首帧写入后提前设置下一次位移的两刻插值。
- 使用本地 Yarn 1.21.11 javap 核对 EntityTrackerEntry.tick 在通常的移动包之后同步追踪字段，以及 PositionInterpolator 在时长为 0 时直接传送。渲染探针按实体及连续可见段统计，检测入场前 300ms 且深度超过设定值 45% 的相邻帧，同一实体年龄中原始坐标突变超过 0.05 格且渲染位移超出耗时对应位移一个游戏刻以上。原版 216 段中 212 段发生，5× 见 11ms 内 25→8.152。修改后 25 格 1× / 5×、10 格和 50 格四组 58/41/47/70 段，跳变与缺帧段均为 0。214 条起始深度误差小于 0.01 格，其余 24.969 和 49.965 格。
- 定向 gradlew.bat noteMotionRegression noteDistanceRegression playbackApproachRegression playbackFlowRegression stageEntranceRegression holdPlaybackRegression --offline --build-cache 通过，1 分 46 秒。新增 noteMotionRegression 按原版位置包及插值参数的顺序验证首次移动中间帧和两刻后终点。
- 正式 gradlew.bat deploy --offline --build-cache --console=plain 成功，6 分 51 秒，55 项 Regression、check、build 和 deploy 通过，发布任务自动升到 2.4.190。build.gradle 仅为登记新增回归而改。
- PCL 实例日志和原包为 2.4.189。已备份旧包并更新清单，保留 10 版。部署 build/libs/rhythmc-maker-2.4.190.jar 到 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods，唯一包及 SHA-256 2E5FD0EE03C58D8D81C2D7893E370B67DBE4F60AB20C6234620F1E43BE9C595B 与产物一致。CRC、18 个嵌套依赖、无测试探针及 73 个目录通过。实机使用隔离的 58 模组 Fabric 客户端，未重启 PCL 完整实例。
- 实现 ab1c844，git -c http.version=HTTP/1.1 push origin HEAD:refs/heads/main 成功，ls-remote 确认 ab1c84403ea6c4c8cd1b13c25f8bbcbeb28451ad。

## 2026-12-27 · RhythMC 3.0 制谱技能

- 依据 2.4.190（ab1c844）实现整理文件、音符、轨道、入场动画、特效和场景规则。导出时长以 Rhythmc3EffectTiming 为准，不能直接照搬编辑器毫秒字段。仅明确生成 RhythMC 谱面时使用，关闭隐式调用。
- quick_validate.py、JSON/YAML、18 类特效与 10 个轨道通道覆盖通过。JDK 25 临时探针按 Windows 启动器本地编码传递类路径，ChartStorage 和 Rhythmc3Exporter 对示例回读导出一致，18 类默认参数导出通过。未实机试玩。
- 本机已同步发布源码并保留旧工作资料。定向 noteMotionRegression、noteDistanceRegression、makerProjectRegression 与 verifyMakerDistribution 通过。统一文本资源检出换行并等打包退出再校验后，主目录 remapJar 与已部署 2.4.190 的 SHA-256 一致。未再升版或重复部署。技能与文档在独立工作树提交，不带入本机迁移改动。

## 2026-12-31 · 2.4.191 特效编辑器 2.0 菜单、等比时长与内置组合
- 以 3d51f26（2.4.190，参数/动画基线 f36d7bb）在 chart-export-menu 工作树隔离主目录的 549 项既有变更。JDK 25.0.1，首次构建前 src、docs、gradle 的 73 个子目录与基线一致。参照本地 EffectPresetRules 相对拍点和 CapCut 桌面分割说明 https://www.capcut.com/features/how-to-split-a-video-capcut-workflow 。保留 Shift 拖边、Ctrl+B，增加右键入口，组合按共同起点缩放。
- gradlew.bat studioDurationRegression textEdgesRegression effectClipsRegression studioPlaybackRegression textMotionRegression --offline --build-cache --console=plain 首次编译通过，新增回归失败（39s）。组合在空时间轴插入时缺少另一条唯一轨道。限定预设在副本上补齐缺失类型，普通粘贴不改变规则。二次插入测试使用 restore 恢复位置。
- 同组定向复测 15s，唯一轨道已补齐，新增测试误把 Paste.events 的新增项当作全量列表而越界。按 applyPaste 合并新旧事件后再校验。
- 同组五项定向回归 BUILD SUCCESSFUL in 41s，覆盖标题变 BPM 淡化、动画周期与关键帧、组合边界/冲突、36 个预设和组合二次插入、回读与官方格式导出。
- 隔离 QA 首轮 gradlew.bat -I build/studio191.gradle runClient --offline --build-cache --console=plain BUILD SUCCESSFUL in 1m 8s。58 模组测试客户端通过 ImGui 输入命中组合、等比调整为 50%、撤销、取消组合和保存弹窗，交换缓冲前采集四张实际画面。继续核对弹窗的键盘和手输提交。
- 隔离 QA 同命令二次运行 BUILD SUCCESSFUL in 1m 8s，FX QA PASS。修正手输时仅按回车回写的风险及跨 ImGui 窗口判断弹窗状态问题。复测右键、多选组合、50%、撤销、解组、保存弹窗、Esc 留在编辑器，输入 9 拍点应用、再次减半并回车均通过。
- gradlew.bat deploy --offline --build-cache --console=plain BUILD SUCCESSFUL in 4m 3s，56 项 Regression、check、build、deploy 通过。build.gradle 仅挂接新回归；发布任务 bumpPatchVersion 自动递增为 2.4.191。ZIP CRC 通过，包内版本和 18 个内置依赖正确，无 QA 探针。
- 构建前后受管目录 73 项一致。核对 PCL 最近加载 2.4.190 后备份并替换，保留 10 份及 SHA256SUMS。build/libs/rhythmc-maker-2.4.191.jar 与 F:\b晴天小雨awa\程序\我的世界PCL\.minecraft\versions\Rhythmc 3.0\mods\rhythmc-maker-2.4.191.jar 的 SHA-256 均为 CC4473C083AEE3C25E47D69B1762D0340D246E7DC9309FC032A86A9064AA8DBB；主目录按基线同步 9 个文件并核对哈希。未启动 PCL 完整实例逐个试听或观看预设，未在用户预设库写入测试数据。
- 业务与回归提交 68f99e1，已推送 origin/main，git ls-remote 核验远端与本地一致。

## 2026-12-31 · 主目录与共享文档整理（2.4.191）

- 以 `092fb06` 为共同基线，保留远端的安装、使用及历史经验，合并本机的工程导航、工具入口和迁移检查表。原始文档和清单见本机 `.local-workspace/README.md`，制作稿独立保留。
- Git 状态按目录汇总时可能隐藏多份文件。用 `git status --short -uall` 展开后逐项归类。`.gitignore` 不能撤销已有跟踪，已移除对 `AGENTS.md` 的冲突规则。保留稀疏签出范围和已有历史文件。
- 默认 Java 启动器指向失效的旧运行时。仅在当前进程选择 JDK 25，执行 `.\gradlew.bat --offline --console=plain --dry-run runClient check`，任务解析通过。`node --check tools/hud-event-browser-regression.mjs` 和 `git fsck --connectivity-only --no-dangling --no-reflogs` 通过。仅修改文档和忽略规则，无需源码编译、升版或部署。
- 通过标准输入向 Git 传路径时，Windows 的 CRLF 会影响按行匹配。使用 `git check-ignore --no-index -z --stdin` 和 NUL 分隔的字节流，避免将回车识别为文件名的一部分。
- 整理提交 `478279c` 已推送并用 `git ls-remote` 核对 `origin/main`。暂存清单限 9 份说明与 `.gitignore`。目录清单、70 个相对链接与锚点、45 个忽略与保留用例通过。414 个工程输入文件的 SHA-256 未变，2.4.191 现有 JAR 完整性和 18 个内嵌依赖通过检查，实例与构建目录内 JAR 的 SHA-256 均为 `cc4473c083aee3c25e47d69b1762d0340d246e7dc9309fc032a86a9064aa8dbb`。

## 2026-12-31 · Windows CI 图形回归（保持 2.4.191）

- 基线 2121f9d。GitHub Team Compile 的 52942792103 和 52949411312 都在 EditorTimelineControlsRegression.java 第 57 行创建隐藏 GLFW 窗口时失败。Java 配置和检出均已通过。空窗口句柄后的非零退出码是 Gradle 任务失败的直接原因。
- 92f09fb 已推送 main。仅在托管运行器的 JDK bin 中安装 [Mesa 26.3.3 MSVC](https://github.com/pal1000/mesa-dist-win/releases/tag/26.3.3) 的 x64 opengl32.dll 和 libgallium_wgl.dll，先核对固定的发布包 SHA-256，构建时使用 llvmpipe。保留所有测试。仅 main 推送中列明的纯文档变更跳过编译，PR 和手动运行保留。
- 本机通过 SnakeYAML 和 PowerShell Parser 校验。用 7-Zip 解压，临时 Java 25 环境运行现有测试类，时间轴控件、标记点与音符图集像素回归通过。Windows tar 无法解码此包的 LZMA。临时环境已清理，未修改本机 JDK 或 PCL 实例。
- GitHub [Team Compile 52952600377](https://github.com/qingtianxiaoyuawa/Rhythmc-maker/actions/runs/52952600377) 运行 gradlew.bat build -x bumpPatchVersion --no-daemon 成功，用时 4 分 55 秒，66 个任务全部执行。日志确认 editorTimelineControlsRegression、verifyMakerDistribution、check、build 通过。仅 CI 环境与文档变更，无模组源码改动，本机未重新打包、升版或部署。

## 2026-12-31 · 区域编辑器单点配置与随机生成

- 起始 main 为 cd84057，工作区干净。以 f9b8dae（2.4.178，已有双分辨率实测）为生成面板基线。独立保存配置起拍与来源 A/B，轨道配置读取当前方块模型与图集。曲线和配置隐藏大框，生成统一支持跳过越界或撞位，删除需预览并校验谱面修订号。
- JDK 25 离线增量 compileJava 通过。新增 regionPlacementRulesRegression 接入 check，执行 regionEditorRegression、regionGenerationRegression、regionPatternRegression、regionBatchRegression、regionPlacementRegression 和新任务，六项通过。测试涵盖混合属性、替换、完整 HOLD、随机范围、逐位置概率和预览一致性。
- 隔离 runClient 首轮旧输入探针在第 4 步超时。为临时测试 Mixin 指定 beginFrame 的双参数描述符并在 GLFW 更新后注入，避免重载匹配错位。复测 TOOLBAR QA PASS，检查 854×480 和 1220×720 的帧提交截图，配置模型、HUD、取消大框和缩放有效。随后调整噪声图首屏和坐标轴标注，编译发现当前绑定不支持静态单参数 calcTextSize，改为 ImVec2 输出参数。
- 调整噪声排序与折叠分组后，再次用隔离 runClient 检查两种分辨率。图内滚轮只缩放，图外滚轮滚动参数。Delete 预览后取消、再次确认删除 1 个音符及撤销恢复通过，最终 TOOLBAR QA PASS。核对目录时发现新回归文件一度生成到主源集，已移到 src/test/java，并在发布校验中检查 JAR 排除该类。
- gradlew.bat deploy --offline --build-cache --console=plain --continue 自动递增 2.4.191 → 2.4.192，BUILD SUCCESSFUL，3 分 50 秒，59 项回归与 verifyMakerDistribution 通过。发布 JAR 内含 18 项依赖，通过 ZIP、元数据、WebGUI、测试类排除与版本一致性检查，SHA-256 为 B6E8F989187A0B048A36A06B48463693019418F41B9A35A11021F779547D8B21。
- 实例加载的 2.4.191 被占用，已保留 10 个回滚包并更新 SHA-256 清单。pending replace，目标 Rhythmc 3.0 实例 mods，源 build/libs/rhythmc-maker-2.4.192.jar。本机 .local-workspace/deployment/replace-2.4.192-20261231-193925.ps1，2 小时上限。PowerShell 的 ChangeExtension(path, $null) 产生了多一个点的基名，首次按单点文件名检查未命中。已通过实际的同名前缀 ..json、..log 和进程复核等待状态。
- 业务提交 72b8c81 已推送并核对 origin/main。[GitHub Team Compile 52958023948](https://github.com/qingtianxiaoyuawa/Rhythmc-maker/actions/runs/52958023948) 完成，结果 success。复验时替换进程仍存活，PCL 旧包尚未释放。未在完整 PCL 实例运行新版。
## 2.4.193 场景区域编辑器
- 基线 e406ed5，导入 ef80b86、物品选择器 4c79315、区域界面 72b8c81。2.4.192 替换进程已完成，SHA-256 B6E8F989187A0B048A36A06B48463693019418F41B9A35A11021F779547D8B21 与部署一致，已清理完成标记。首轮 compileJava 提示离屏结构世界缺少 BlockRenderView 光照接口，按 1.21.11 本地映射补全。
- 第二次 compileJava 定位 TestableWorld 的流体、方块条件测试，改为仅查询离屏方块。
- compileJava 随隔离 runClient 通过。首轮原版结构探测中 33/34 个完整结构与平原铁匠铺有有效方块，海底神殿受生物群系过滤，村庄在噪声地形采高耗时 0.9–2.2 秒。调整为平坦采高及原版神殿 Base 拼装。
- 第二次隔离 runClient 通过，34 种完整结构与平原铁匠铺均非空，海底神殿 105776 格。该探测仅检查离屏生成，另测写入及预览。
- 界面接入后 compileJava 提示当前 ImGui 的 calcTextSize(String) 非静态，改用项目已有 ImVec2 输出参数重载。
- 隔离场景首轮通过 G 填充、铁匠铺预览/放置/撤销、越界拒绝/裁边、67240 格填充/保存/回放、几何和替换。神殿写入时遇到方块变化，后续撤销断言未通过。对照 WorldChunk.setBlockState 的 onBlockAdded 回调，改用原版批量写入标志。sceneBuildingRegression 普通 JavaExec 引发注册表 IllegalAccessError，沿用项目现有 Knot 测试启动器。
- Knot 引导后 sceneBuildingRegression 与 6 项区域编辑器回归同轮通过。用户补充缩略图须真实模型与抗锯齿，初版地图色方案停止使用。
- 隔离客户端第二轮完整链路通过，神殿实际放置及单步撤销 105776 格、G、缩略图选村庄、A 点铁匠铺、局部越界、保存并回放大预设、滚动物品窗口、生成中取消均通过。后续替换图库渲染路径，另验最终画面。
- 真实模型路径 sceneBuildingRegression 通过，隔离客户端帧截图确认模型被提交到图库。检查发现远古城市对比度、主体占比仍需提高，继续调光、裁边和悬停大图。
- 首轮真实模型客户端 runClient 探测通过，已复核原版和子结构卡片。进一步采用视口自动裁边、多级纹理缩放和悬停大图。
- 悬停大图首次编译命中局部变量 t 重名，拆分为 top 与文字宽度变量。部署前确认实例实际加载 2.4.192，实例存在旧版仅使用哈希文件名的建筑，补充只读缩略图浏览。
- 包含旧版四元坐标预设缩略图与 131072 个格索引往返的 sceneBuildingRegression 已通过。
- 最终隔离 runClient 探针通过。6 页 34 个原版入口均产生缩略图数据，实测平原村庄进入部件列表、铁匠铺悬停大图及单点生成、模拟旧版阶梯与新版 67240 格预设缩略图、海底神殿实际放置及撤销、越界、取消、G 应用、854×480 滚动选择方块。未逐项放置每个部件。本轮实际测试为隔离 Fabric 客户端，未接管 PCL。
- `gradlew.bat deploy --offline --build-cache --console=plain --continue` 在 JDK 25 下成功（4m07s），自动增量 2.4.192 → 2.4.193，60 项回归、verifyMakerDistribution、build 均通过。JAR 校验 683 项文件，18 个内置依赖与模组版本一致，构建前后受管理目录集合一致。
- 已备份 2.4.192、保留 10 份回滚包并更新清单。Rhythmc 3.0 实例 mods 已替换为 rhythmc-maker-2.4.193.jar，版本和 SHA-256 7C6A7198FD363B99039AE94CF1D42A7A398F01155DC88210622D902786401B82 与构建一致。本轮 UI、模组业务源码和 HUD 资源按用户需求修改，build.gradle 仅登记新回归任务，版本由 deploy 维护。
- 功能提交 bbbbf3b 已推送 origin/main，git ls-remote 验证通过。GitHub Team Compile 运行 52965361722。经验：单独校验离屏拼装与场景实际放置，含水结构需要禁用写入回调；图库只传渲染数据，预设完整方块与属性另行持久化；旧文件无可逆原名，按短编号展示，仍可按原名载入。
## 2.4.194 音符示意图与同拍数量
- 工作区起点 6536aae，基线 72b8c81（2.4.192 音符模型及随机生成界面，2.4.193 未改动这两处）。用隔离 runClient 探针输入 0，旧版出现 55 次有效值切换；区分输入和显式加减，拒绝将无效中间态用于预览。
- 修改后同一隔离客户端流程 `gradlew.bat -I <本机探针> runClient --offline --build-cache --console=plain` 通过。输入 0 未造成有效数量切换，1 和 -1 的 +/- 步进正常，随机范围输入 0 保持展开，1220×720 与 854×480 下均可独立旋转、缩放。放大时帮助图标仍可能盖住模型，移至底栏再验。
- 底栏调整后隔离 runClient 再次通过，记录 zero transitions 0、minus=-1、plus=1、TOOLBAR QA PASS。最终帧检查确认放大后模型只在右侧视口内显示，帮助和拍长在底栏。
- `gradlew.bat deploy --offline --build-cache --console=plain --continue` 成功（4m14s，60 项回归、verifyMakerDistribution、build），自动递增 2.4.193 → 2.4.194。工作区目录集合未改变，发布包内版本和依赖校验通过。仅修改用户指定的 RegionScreen 同拍数量与 PhraseView 示意图。
- Rhythmc 3.0 上次启动日志为 2.4.192，部署前目录中只有经校验的 2.4.193，旧版未被占用。已备份 2.4.193 并维护 10 份清单，安装 2.4.194，实例与构建 SHA-256 均为 77E9FE208CA5130E7AA7E36668A202DAC3DE46EA5A3141B50E255180C2203A4E。未另启完整 PCL 模组环境。
- 功能提交 536e28a 已推送 origin/main，远端 SHA 核对一致。GitHub Team Compile 运行 52967619903。复用注意：不能依据上一帧值将输入中的零来回映射，预览参数只在有效值发生改变时更新。

## 2.4.195 建筑图库与 BPM 浮字
- 以 3760428 为起点，图库、音符参数与浮字分别沿用 bbbbf3b、536e28a、07899d9。JDK 25，首次 `gradlew.bat -I .local-workspace/tmp/gallery195/probe.gradle runClient --offline --build-cache --console=plain` 成功（2m01s）。隔离客户端进入谱面与场景，1370×824 验证滚动回看、村庄部件、带不同空白的同形预设、选择短名和填充面板。854×480 首行标题未完全露出，选中底色与图片底色不一，初始轨道视角未拍到 BPM，继续调整并复验。
- 第二次同命令 runClient 成功（1m32s），隔离探针通过，覆盖单行极薄图裁边、空白边界不影响构图、旧预设真实键保留。小窗结构标题完整，选中背景已统一。小窗预设仍有额外滚动，正面可见 BPM 220，侧向取景时测试角色下落，补充固定站位验证。
- 第三次同命令 runClient 成功（1m22s），隔离探针通过。854×480 结构及预设首行、两个生成选项与底栏均可见，1370×824 复验滚动和子部件。隔离世界固定两个站位，视线对准 (-4.5,68,-2.5)，正面、侧面截图中的 BPM 220 均以准星为中心。首开有静态占位，首屏模型随后逐项补全。
- `gradlew.bat deploy --offline --build-cache --console=plain --continue` 成功（4m01s），自动递增 2.4.194 → 2.4.195。记录到 59 个名称以 Regression 结尾的任务，区域编辑、生成、模式、放置等回归均通过。JAR 版本、18 个嵌套依赖与 ZIP CRC 正常，隔离探针未打包。
- 构建前后受管理目录差异为零。按需求调整区域编辑器 UI、图库请求及渲染源码、浮字定位，版本由 deploy 维护。Rhythmc 3.0 最近启动日志和旧包均为 2.4.194，备份并维护 10 份 SHA-256 清单，实例 mods 中仅有 2.4.195 的 Maker 包，版本和 SHA-256 C70FE40678B4425F7A3A9E0FF4958B47351854BFE61B98360204186A97F8B249 与构建一致。本轮未另启 PCL 完整模组环境。

## 制谱需求与四方面编排流程（本地制作稿）
- 开工时 main 在 3760428，已有另一轮 2.4.195 修改暂存，未操作其索引。规则核对时主目录已到 3edf168。用 rg 和 Get-Content 核对 EditorTrackLayout、MakerProject、StartChartWorkspaceScreen、Rhythmc3Exporter、Rhythmc3Files。宽高约束属于编辑布局，独立难度谱按局部坐标落点。固定轨道仍保留基础速度，静态初始场景可与空事件列表并存。
- 本地制作稿按音源与缺项询问、玩法提案、共用乐句表和交付核验衔接。python -B -X utf8 运行 skill-creator 的 quick_validate.py 通过。Python 静态核对 88 个相关链接，其中包内 67 个，10 段 JSON、显式触发策略与分支内容检查通过。维护手册列出 8 个对话用例，未执行真实生成对话或游戏试玩。
- 无新增工具错误。仅维护本机 Skill 与文档，未触碰仓库技能或稀疏签出。技能部署、模组编译发布、提交推送不适用。
- 功能提交 3edf168 已推送 origin/main 并核对 SHA。GitHub 连接器未返回结果，改用 GitHub Actions 公开 API 核对，Team Compile 53010100623 已成功。可复用做法是单独传目录、按可视行请求模型，用投影后的实际方块边界取景，保留完整原始放置数据。

## 2.4.196 进谱性能和起始 Beat 框
- ef5b17e，工坊采用 ac8c088 已验收布局。JDK 25，`gradlew.bat -I .local-workspace/tmp/entry196/probe.gradle runClient --offline --build-cache --console=plain` 首次仅临时探针编译缺少 java.util 和 ServerPlayerEntity 导入，补齐后重试。
- 同命令基线探针通过。独立世界 617 Beat、12 分、7404 列、1004 个音符，308.5 s 单声道静音 WAV。从命令到客户端确认就绪首次 65618 ms（铺轨 28607 ms、音符 30343 ms），同会话再次 5848 ms。
- entry196b 首次 runClient 编译失败。当前 1.21.11 MinecraftServer.isHost 参数为 PlayerConfigEntry，通过 javap 核对后改用 getPlayerConfigEntry()。
- entry196b 隔离 runClient 通过，首进 13940 ms（铺轨、音符同一遍 12552 ms），同会话再次 958 ms，冷启动仍高于 10 秒。
- entry196c 隔离探针通过，首次 10839 ms，复进 948 ms，切换自定义起始框后 2840 ms。完成工坊编辑、撤销重做、9×5 拉伸、外观包编解码和起始拍往返切换。冷启动继续优化。
- entry196c 完整退出并重启后读取原测试谱面，首进 1212 ms，样式签名命中，复核起始框材质、起拍移动、近端实体方块音符，通过。
- entry196d 隔离 runClient 通过，歌曲传输、解码与轨道并行，仍在服务器与客户端均完成后才就绪。初次 9870 ms，复进 946 ms，切换自定义 1489 ms。
- entry196e 双轨测试就绪 12466 ms、复进 955 ms、自定义 1648 ms。激活轨音符与另一轨的清理通过，冷启动仍需优化。
- entry196f 隔离 runClient 通过但将预取扩大到 144 对、边界退让 250 ms 的冷启动为 13307 ms，继续按逐刻耗时调优。
- entry196g 隔离客户端通过，缩小到 32 对会导致多次等到整批末尾，单轨 17105 ms，不采用该策略。
- entry196h 隔离 runClient 通过。96 对前向预取、保留后方区块避免生成期间反复卸载，首次 8098 ms、复进 951 ms、换外观 1639 ms。
- .\gradlew.bat startBeatStyleRegression --offline --build-cache --console=plain 通过。验证 15 种尺寸、框内保护、方向和空气、普通整拍隔离、外观包往返和签名失效。
- entry196i 双轨隔离客户端通过，首次 7244 ms，复进 951 ms，自定义外观 1604 ms。检查激活轨方块与非激活轨清理、工坊保存及起拍往返。
- entry196i 重启加载同一双轨世界，功能通过但耗时 27272 ms。旧分轨恢复每批仅 24 个带半径的区块，已建轨道仍需长时间等待，需单独改进。
- entry196i 同一世界再重启，密集分轨按列合并恢复并跳过相同装饰后 2801 ms 就绪，近端激活与非激活轨方块、起始框及移动正常。稀疏分轨保留按需加载。
- 2.4.196 `gradlew.bat deploy --continue --offline --build-cache --console=plain` 5m 7s 成功，61 项 Regression。为进谱与工坊修改主源码，build.gradle 注册起始框专项回归，gradle.properties 由 deploy 递增。无目录变更，JAR 版本、CRC、18 项内置和探针隔离检查通过。
- 2.4.196 已备份 2.4.195，保留 10 份，已更新 PCL 的 Rhythmc 3.0/mods/rhythmc-maker-2.4.196.jar，构建与部署 SHA-256 同为 69E65D69E6698AD43024382F2DB8273BF30A495AC7EC0EB1A34CFFDB96912A24。隔离客户端时间从发起命令到确认可编辑，未在 PCL 完整模组环境计时。
- 2.4.196 功能提交 4b8ac42 已推送 origin/main 并按 SHA 核验，Team Compile 53023043421 成功。按列合并装饰与音符，预取区块并限制保留窗口，歌曲解码与铺轨并行，仍等就绪确认。已清理 9 份隔离测试世界。

## 2.4.197 实机测试
- 1904cf2，谱面菜单沿用 07899d9。JDK 25 / 1.21.11 Yarn。gradlew.bat compileJava --offline --build-cache --console=plain 首次失败，新增的 saveActiveChart 调用缺少 player，按现有签名修正。
- 2.4.197 第二次 compileJava 确认服务端通过，PlayTestPanel 选中参数需要布尔值，已改为 tab == i。
- 2.4.197 gradlew.bat -I .local-workspace/tmp/play197/probe.gradle runClient --offline --build-cache --console=plain 主源码编译通过，临时探针沿用原有 case 5、6 与新流程重复，去掉临时脚本重复分支。
- 2.4.197 隔离 runClient 首次启动拍摄菜单、设置和历史页成功，探针第 10 步快捷栏未切换。现有 queueChartSave 对无脏数据或正在保存也返回 false，调整为按需排队并等待实际完成。
- 2.4.197 playTestRegression 首次通过，覆盖判定时窗、同拍跨轨与近邻不同拍、身体碰撞、连续镜头、成绩持久化与版本隔离。
- 2.4.197 隔离 runClient + playTestRegression 通过，TOOLBAR QA PASS。1120×700 实测菜单、设置、暂停恢复、第 5 格重开、第 9 格退出、完整 AUTO 8/8 100%，手动不瞄准 50% 且 4 条问题明细，独立存档和静音 WAV。
- 2.4.197 截图发现 ImGui 将百分号与 ACE 视作格式符，改用 textUnformatted。修正同拍 LOOK 优先、回正与转速限制、精确定位、临时物品保护、暂停尾段与评级条。gradlew.bat playTestRegression -I .local-workspace/tmp/play197/probe.gradle runClient --continue --offline --build-cache --console=plain 1m21s 通过，TOOLBAR QA PASS。复核 100.000% ACE、带时间的两条历史、四项判定明细、定位高亮和指定 Beat 1.5× 基础平台练习不计最佳。未实测 PCL 完整模组环境、长谱高密度极限和各音色听感。
- 2.4.197 发布构建 gradlew.bat deploy --continue --offline --build-cache --console=plain 成功，4m17s，62 个 Regression 任务通过，2.4.196 → 2.4.197。build.gradle 将本轮测试纳入 check，主源码及现有客户端 Mixin 接入测试模式、输入隔离和播放生命周期，未更改注册标识。
- 2.4.197 已部署到 PCL 的 Rhythmc 3.0 实例 mods/rhythmc-maker-2.4.197.jar。文件名、元数据、构建与部署 SHA-256 AA4390BCA68A3D26E301292EF24D46E57657BAB5760CB2D12E4B9E34D8348835 一致，18 个嵌套依赖、CRC、测试类隔离、受管理目录差异 0。旧 JAR 已备份，清单保留 10 份。
- 2.4.197 功能提交 0f65ca8 已推送并核对 origin/main，GitHub Team Compile 53034758361 成功。实机取证截图保留在 .local-workspace/tmp/play197/evidence，已清理隔离测试世界。保留本轮开始前七项工作区改动，未纳入本轮提交。

### 2.4.198 · RMCD 与导出优化（基线 e4b7b40）
- JDK 25.0.1，Gradle --offline --build-cache compileJava 首次失败，移植 InitialState 时缺双参数校验入口，恢复对应的严格校验。主工程现有七项改动不纳入发布。

RMCD 升级增量校验：补齐 EffectRules 重载后，JDK 25 离线 compileJava testClasses 成功（17s）。尚未验证实际谱面。

导出及备份定向回归初次执行失败，ChartBackupStorage 新的草稿路径正则 Java 转义不足，改为字符组匹配点。

离线 makerProjectRegression chartMenuExportRegression chartBackupRegression --continue 通过（27s），包括原生 ImGui 宽窄页、旧备份、工作区导入。9 份目标谱面已复制至工程外发排除的本机归档并逐文件比对 115 个 SHA-256。

checkLocalRmcd convert（隔离本机副本）通过，9 份谱面的完整 RMCD 序列化前后相同，逐份读取音频与 12 个关联 RMA 包，并进行二进制比对。

实际谱面副本标准档导出回读 7/9 通过，2 个大型谱面在现有 Rhythmc3EffectTiming.validate 被拒绝，需对历史时长字段做仅导出转换。

修正旧 TEXT_DISPLAY_EFFECT / TEXT_DISPLAY_REMOVE 的 duration=0 占位后，9 份原谱副本标准档导出与 Maker 回读通过。最大两份运行特效数从 102193、52768 分别降至 73064、21692，源码侧特效逐条相等。

checkLocalRmcd exportMAX 9/9 极限档导出、回读通过（26s），无档位回退。

rmcdRegression、checkLocalRmcd exportSAFE 通过（26s）。三档共 27 次实际数据导出回读全部通过，新回归覆盖重复音符开关、精确分数、v1 与 v2 导入、旧新备份恢复、损坏回退。

曲尾按官方 BeatMath 扣除 offset，服务端只捕获快照和路径，在 IO 线程打包。用正式导出入口对 9 个项目各跑 3 档并重新导入，同时逐个生成新 ZIP 并还原至隔离目录，checkLocalRmcd all 通过（1m10s）。实例现有 1 个 v1 ZIP 隔离还原到新版后校验成功（30s）。

增加自定义/默认路径、同名防覆盖、负偏移与摘要防覆盖回归。增量编译首次失败在 ImGui 单参数 calcTextSize，改用该绑定实际的静态 ImVec2 输出重载。

扩展 rmcdRegression 增量回归通过（16s）。发布前目录基线 310 项无变动，目标实例日志与现用 JAR 均为 2.4.197。

gradlew.bat --offline --build-cache --console=plain deploy --continue 通过（4m23s，72 个任务，69 执行）。部署任务自动递增 2.4.197 → 2.4.198。文件名、fabric.mod.json、gradle.properties 一致，SHA-256 AD3DA7BFE4110863F204FAF43116D908A068890D3E80748285575EFFAD777AC3。对比 310 项目录集合无差异。9 份迁移副本的原字段递归核查未见已有值改变，仅补全默认值和 null，有一份早期 sceneInitialized 已被原版 Maker 读取器忽略，旧文件逐字节保留。

部署状态 pending replace。旧版 2.4.197 在用，已备份并逐个验证保留的 10 个发布 JAR 与清单。临时脚本 .local-workspace/deployment/replace-2.4.198-20270101-130254.ps1（PID 12876），日志 replace-2.4.198-20270101-130254..log，标记 replace-2.4.198-20270101-130254..marker.json，最多等待 2 小时。PowerShell 更换扩展名时空扩展会保留点，日志与标记实际有连续两个点。三世界副本切换演练验证了 9 份工程、115 个原文件和索引哈希，独立迁移脚本 rmcd-2.4.198-20270101-130254.ps1（PID 23796）只在部署已校验、世界全解锁和全部原件哈希未变时切换，变更冲突则停止。

### 2.4.199 · TextDisplay 复合片段（基线 39616ce）

- JDK 25.0.1，`gradlew.bat --offline --build-cache --console=plain compileJava testClasses` 成功，18s。

- `gradlew.bat --offline --build-cache --console=plain compoundRegression` 成功，36s。Fabric Knot 下验证嵌套、裁剪、轨道解绑、十个预设、RMCD 重开、ImGui 局部时间轴保存与撤销重做。

- 复合片段复测 `gradlew.bat --offline --build-cache --console=plain compoundRegression studioDurationRegression --continue` 成功，32s。覆盖整体动画、预设跟随重映射、独立组合、损坏层级拒绝写入和隔离预览。复验上版 2.4.198 部署已生效，版本和 SHA-256 匹配，移除对应 done 替换标记。

- 复合片段最终专项 `gradlew.bat --offline --build-cache --console=plain compoundRegression` 成功，29s。密集关键帧采样改用索引，保留局部第 0 拍和裁剪窗口。

- 复合片段发布构建 `gradlew.bat --offline --build-cache --console=plain deploy --continue` 成功，5m 17s。由 deploy 自动递增 2.4.198 → 2.4.199。check 包含 62 项 Regression 任务，发行包检查通过。

- 复合片段部署校验 PCL Rhythmc 3.0 的 `mods/rhythmc-maker-2.4.199.jar` 与构建产物版本和 SHA-256 一致，`82DB1EB19CEC142826766314319C57EA3999A303976F94E90149502BA9D585D4`。旧版 2.4.198 已备份并移除，10 个回滚包及清单校验通过。受管目录前后一致。未启动游戏，未实机验收键鼠、界面和完整播放。

### 2.4.200 · 复合片段操作复查（基线 e47bda3）

- 复合片段操作复查 · JDK 25.0.1，`gradlew.bat --offline --build-cache --console=plain compoundOperationsRegression compoundRegression studioDurationRegression --continue` 成功，46s。新增原生 ImGui 探针覆盖嵌套保存确认、放弃与撤销、拖动取消、快捷键连按、分拍和裁剪后分轨。

- 复合片段操作复查 · `gradlew.bat --offline --build-cache --console=plain compoundOperationsRegression` 再测成功，21s。补充帮助与视角已消费 Esc 的长按保护，验证删除轨道确认弹窗关闭后仍在本层、保存失败保留修改、F2 实际聚焦输入框。

- 复合片段操作复查 · `gradlew.bat --offline --build-cache --console=plain deploy --continue` 成功，5m 1s。发布任务自动递增 2.4.199 → 2.4.200，74 个任务中 71 个执行，3 个已是最新。

- 复合片段操作复查 · 63 项回归通过，310 个受管目录无变化。`Rhythmc 3.0/mods/rhythmc-maker-2.4.200.jar` 唯一部署，构建、部署的版本和 SHA-256 均一致，`938FA91A637D54976746C34E048A135D1E6E513127CDF7C094DA57267A1FEEF0`。旧版 2.4.199 已备份，保留 10 份与清单。无运行中的游戏，未实机验收。编辑状态以保存成功回执更新，解除裁剪片段按文字实体 ID 恢复分轨与分拍。提交与推送见本机发布记录。

### 2.4.201 · 三维特效操作（基线 ffbc09b）

- 三维特效操作 · `gradlew.bat --offline --build-cache --console=plain compileJava` 增量编译成功，15s。B 预览复用现有 ImGui 提交及画面裁切，用独立可选消息同步场景判定中心。

- 三维特效操作 · `gradlew.bat --offline --build-cache --console=plain spatialRegression compoundOperationsRegression editorStageViewRegression --continue` 成功，44s。原生 ImGui 输入模拟通过多点烟花、平面移动、单轴拖动、播放保护、取消与撤销重做，另验证复合变换与编译结果、同拍分轴及场景原点协议。

- 三维特效操作 · `gradlew.bat --offline --build-cache --console=plain spatialRegression` 再测成功，20s。补测沿环转 90°、等比缩放、进入片段后反算父级变换、失焦回滚，以及烟花同一手势中一轴退回原值。圆环采用射线与旋转平面交点，近乎侧视时沿切线调整。

- 三维特效操作 · `gradlew.bat --offline --build-cache --console=plain deploy --continue` 成功，4m 54s，75 个任务中 72 个执行、3 个已是最新，发布任务自动递增 2.4.200 → 2.4.201。

- 三维特效操作 · 64 项回归通过，310 项受管目录一致。已备份旧版 2.4.200，保留 10 份与 SHA-256 清单。Rhythmc 3.0/mods/rhythmc-maker-2.4.201.jar 唯一部署，包内版本与构建产物一致，SHA-256 8D169BA74159799E28003A067FEA1BCF92CF5F27E711EC18B20A07791B7823BF。自动回归使用原生 ImGui 和模拟投影，未启动客户端实机验收。提交和推送见本机发布记录。

### 2.4.202 · 三维操作复查（基线 45fd777）

- 三维操作复查 · gradlew.bat --offline --build-cache --console=plain spatialConflictRegression spatialRegression compoundOperationsRegression editorStageViewRegression --continue，BUILD SUCCESSFUL in 1m 5s。新增 ImGui + OpenGL 像素读回核验手柄与松开帧，覆盖重叠发射点、精调切换、回退分轴键、裁剪曲线、跨拍保护、取消和窗口变化，原有三维、复合片段及正式预览回归通过。

- 三维操作复查 · gradlew.bat --offline --build-cache --console=plain spatialConflictRegression spatialRegression --continue，BUILD SUCCESSFUL in 35s。右键取消在 ImGui.newFrame 前处理，持续按住不会在时间轴或预设库再次触发。

- 三维操作复查 · gradlew.bat --offline --build-cache --console=plain deploy --continue，BUILD SUCCESSFUL in 5m 7s，deploy 自动递增 2.4.201 → 2.4.202。

- 三维操作复查 · 65 项回归通过，310 项受管目录集合不变。确认 blitToScreen 后提交绘制数据，隐藏窗口验证渲染。已备份旧版并部署 Rhythmc 3.0/mods/rhythmc-maker-2.4.202.jar，版本与 SHA-256 28BD64B1317324B55B6D5C4A3FCC9880F2E7B64707F686AAA96D51243B913431 一致。未进行 PCL 实机验收。

### 跨版复查 · 基线 2.4.202 d282a0b

- 跨版复查 · gradlew.bat --offline --build-cache --console=plain previewBoundaryRegression spatialRegression spatialConflictRegression compoundOperationsRegression editorStageViewRegression --continue，BUILD SUCCESSFUL in 1m 50s。

- 跨版复查 · 2.4.199 至 202 的交互回归，时间轴手势在预览按钮上释放时必须结束，且仅实际点击占用指针。裁剪片段修改枢轴须同步 trimBase，隐藏阶跃键不触发新的位置动画。退出预览后清除旧原点。原实例按 Fabric ID 只有一个 Maker。预检曾误将构建后才变更的版本文件列为必改项，已按阶段区分。

- 跨版复查 · gradlew.bat --offline --build-cache --console=plain deploy --continue，BUILD SUCCESSFUL in 6m 12s。

- 跨版复查 · 2.4.203 完整回归 66 项通过，310 项受管目录未变化，JAR 无重复类。备份 2.4.202 后部署到 Rhythmc 3.0/mods/rhythmc-maker-2.4.203.jar，版本和 SHA-256 3BA4C09C53BC01A71A8471AE9EAF38ADB157FF9A83259BAF5270B9E9AB5A4F0D 已校验。新增独立回归接入 check，保留原测试和界面布局。未启动 PCL 实机验收。

## 新制谱器大厅与开发者向导（基线 cc914af，2.4.203 → 候选 2.4.204）

- `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/hubqa/qa.gradle runClient` 首次 compileJava 通过，Fabric Loader 0.19.5 将 fabric.addMods 的临时测试目录当成 JAR 重映射，ProviderNotFoundException。改由开发 classpath 载入隔离探针。

- 大厅自检 · 第二次 runClient 启动测试模组成功，临时存档停在进世界之前，无截图，Gradle 返回成功不能代表已验收。

- 大厅自检 · 第三次 runClient 进入独立 HubStageQA 世界。成功抓取旧大厅画面，首次升级因赭黄蛙明灯轴向不同被安全检查拦下。从内置区域文件读取真实轴向后修正所有权校验。

- 大厅自检 · 第四次 runClient 的新大厅在旧存档升级成功，客户端实际显示了正版细臂皮肤，右键发出一条提示。初稿存在标识超出字形图集、入口重叠及出生视野裁字问题，按用户追加要求整体返工。

- 大厅自检 · 第五次 runClient 检出庭院的灯上地毯阻挡实体生成、模型贴图不在物品图集，以及池后沿漏水。分别改用齐平灯、item 纹理命名及完整池壁，改后使用新测试世界复验。

- 大厅自检 · 第六次 runClient 正确加载唱片、字标与细臂皮肤。已截图核对日夜、俯视、仅名称标签和聊天提示。再次检查重进、瞄准工坊及按键菜单冲突。

- 大厅自检 · 第七次 compileJava 未通过，当前 DFU 的 Codec 不提供 unit，使用明确的版本字段编解码存档安装标记。

- 大厅自检 · 第八次 runClient 通过，临时世界新建、NPC 点击、轨道外观管理、工坊 9×5 和退出回 (0.5,65,0.5) 均实测。发现包含 /hub 的聊天提示误触原有返回提示匹配，需隔离开发者消息。

- 大厅自检 · 更正上一条推断。RhythmcMakerClient 的返回通知只由 previousEditorDimension 变化触发，不读取聊天内容，因此不更改既有通知逻辑。

- 大厅自检 · 第九次 runClient 通过。出生点仅转向即可点到 NPC 和黄色羊毛，连续两次点击产生两条不同聊天提示。通过最终窗口帧核对 ImGui 与轨道预览，验证 9×5 工坊与返回传送。

- 大厅自检 · `gradlew.bat --offline --build-cache --console=plain hubGardenRegression workshopPlatformRegression --continue` 43 秒通过。检查 4,613 个方块、旧模板与冲突保护、池壁、离线皮肤配置、49 条不连续重复的提示和 15 种工坊尺寸。

- 大厅自检 · 第十次 runClient 重新加载同一存档，实测仅 1 名开发者和 3 个美术展示实体，再次交互成功。测试为本机 Fabric 1.21.11 开发客户端。原版映射取自 Yarn build 6，皮肤来自 Mojang 对 qingtianxiaoyu_1 的公开档案，内置当次细臂纹理快照。

- 大厅自检 · `gradlew.bat --offline --build-cache --console=plain deploy --continue` 7 分 4 秒通过。deploy 自动递增 2.4.203 → 2.4.204，67 项回归及 verifyMakerDistribution 通过，JAR 未包含测试探针。

- 大厅自检 · 已备份 2.4.203 并更新十版清单。Rhythmc 3.0/mods/rhythmc-maker-2.4.204.jar 与构建产物版本一致，SHA-256 66925043141330814D4BD782DB9E1ABBDC8F49C0A8512702C34FD52D2EF9B744。312 项受管目录在最终构建前后一致。实机使用独立的开发客户端，未启动 PCL 目标实例。提交和推送结果随本机任务状态一并记录。

### 2.4.205 · 正式预览选取与实机游玩反馈
- 基线 5c7b69e（2.4.204），对应反馈中的导出与特效 2.0 界面。JDK 25.0.1，首次 gradlew.bat --offline --build-cache --console=plain spatialRegression spatialConflictRegression playTestRegression previewBoundaryRegression --continue 编译通过，1m37s，后三项通过，复合片段切层后拖动 inverse parent transform 断言失败。收紧双击识别，切层、拖动清除上一文字记录，待定向复测。

- 预览复核 · gradlew.bat --offline --build-cache --console=plain spatialRegression stageInteractionRegression --continue，54s 成功。原复合片段逆变换拖动已恢复。新增回归覆盖矩阵投影、端视轴连续性、文字和烟花时间边界、文字选取与双击、空白释放、摄像机菜单连帧、HOLD 和 DODGE 反馈、同拍 TAP。

- 预览复核 · gradlew.bat --offline --build-cache --console=plain stageInteractionRegression playTestRegression --continue，1m04s 成功。Windows 原生 ImGui 验证 340/760 宽导出页均产生绘制数据、文字弹窗 Esc 关闭，复用 Personalization 的整套音色。准备 deploy，gradle.properties 2.4.204 → 候选 2.4.205。

- 预览复核 · 本地临时只读页面探针 gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/stage205.gradle stage205Capture，1m26s 成功。使用隐藏 GLFW 窗口、实际字体、ImGui GL3 提交与 glReadPixels 回读导出页面。

- 预览复核 · gradlew.bat --offline --build-cache --console=plain deploy --continue，10m39s 成功，执行 build、check、verifyMakerDistribution，补丁自动递增至 2.4.205。回读发现两栏说明末尾标点换行，复核 StudioEdit.resize 发现裁剪后隐藏文字键不应参与当前文字编辑。交付前只做对应增量重打包和复测。

- 预览复核 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/stage205.gradle stageInteractionRegression chartMenuExportRegression stage205Capture remapSourcesJar verifyMakerDistribution --continue，2m14s 成功，未重复递增版本。全量阶段共 68 个不同的 Regression 任务，增量阶段验证裁剪文字保留隐藏键、宽窄导出布局及最终 JAR。

- 预览复核 · 对照 RhythMC-Reborn 的 JudgeManager、Level、SoundGuidance、ItemParticleGuidance、DustParticleGuidance 和 1.21.11 Yarn 的 GameRenderer、DisplayEntityRenderer 实际调用。投影使用当帧矩阵，点选与文字边框共用渲染尺寸。离屏回读已核对高级设置展开及两种宽度的标准档。受管目录 312 项无变化。目标 Rhythmc 3.0 运行中仍加载 2.4.204，旧包已备份，build/libs/rhythmc-maker-2.4.205.jar SHA-256 6344420A4C209DBDEA064EA5BD08F4FC9CE8D36A39DBBC28227BADDB8DDFF876。待替换脚本 tools/deployment/replace-2.4.205-20270101-234909.ps1（同名 .marker.json 与 .log，PID 34340，最长 7200 秒）。未在游戏内验收。

### 2.4.206 · 旧版特效隔离、文字生命周期与成绩定位返回
- 206专项 · 基线 ef947a7（2.4.205），按现有两个版本的正式预览与成绩详情处理。复验上一轮替换 done，目标版本和 SHA-256 正确，205 已生效，清除已核验的临时标记。JDK 25.0.1，gradlew.bat --offline --build-cache --console=plain captionLifecycleRegression textDisplayPlaybackRegression stageInteractionRegression playTestRegression --continue，编译及原三项通过，新增测试失败，原因是测试读取外部 effectType，导入后实际为 eventType。已校正测试读取。

- 206专项 · captionLifecycleRegression 第二轮测试失败。离线实体没有 World，原版 setGlowing 调用 isGlowing 需要世界。测试替身隔离发光标记，实际正文、透明度、背景与隐藏标记继续使用原版实体。

- 206专项 · 第三轮 compileTestJava 拒绝覆盖 final setGlowing。将需世界的发光状态保留在正式场景初始化处，离线测试只执行文字样式写入，移除测试替身。

- 206专项 · 第四轮实体字形通过，过期用例错误地把同拍独立 TEXT 也当作过期对象。保留已有同拍重建语义，过期检查改在最后一次写字后、移除前。

- 206专项 · 第五轮真实 JSON 只读导入 52772 项，文字样式写入 31076 次、峰值 1331、末尾存活 0。独立菜单测试创建 Screen 需要客户端 textRenderer，改为测试实际消费的返回记录。

- 206专项 · gradlew.bat --offline --build-cache --console=plain captionLifecycleRegression 第六轮 23s 成功。Knot 测试确认旧版不会走空间输入/绘制、成绩返回限当前谱面且只消费一次、同拍与过期、透明背景和显式隐藏、复用还原。原谱只读输入，7160 创建、31076 写字、7160 移除，峰值 1331，末尾 0。候选 2.4.205 → 2.4.206。

- 206专项 · gradlew.bat --offline --build-cache --console=plain deploy --continue，8m16s 成功，69 项 Regression，check/build/deploy 通过，版本 2.4.206。构建仅新增生命周期专项任务并挂入 check。

- 206专项 · 受管目录 312 项无变化，关键方法无重复，verifyMakerDistribution 通过。build/libs/rhythmc-maker-2.4.206.jar SHA-256 0FDE13ABC1335A69E640C460D00C2C29423AB978CBE08F0523B58264DEC9A655，备份 205 并核对 10 份清单。Rhythmc 3.0/mods 目标占用，日志加载 2.4.205，pending replace。tools/deployment/replace-2.4.206-20270102-001906.ps1（同名 .marker.json 与 .log），已验证脚本、源包、备份及进程 36748，最长等待 7200 秒。未在游戏内验收经典预览、原谱播放或偏差定位。

### 2.4.207 · 文字内容自动关键帧与实机测试判定反馈
- 207专项 · 基线 78a8e18（2.4.206）的双击文字、实机测试。复验 206 已生效，标记 done、日志、安装包版本与 SHA-256 一致，清除该标记。JDK 25.0.1，gradlew.bat --offline --build-cache --console=plain captionJudgementRegression stageInteractionRegression playTestRegression --continue 编译及新增、游玩测试通过，stageInteractionRegression 暴露裁剪后首段文字初始值与插键冲突，保留原测试。

- 207专项 · gradlew.bat --offline --build-cache --console=plain captionJudgementRegression stageInteractionRegression --continue，43s 通过。双击默认按播放头插入，保留原段编辑，覆盖同拍复用、裁剪、复合子层和全息多行。Knot 回归以 20 格/秒检验红石块在判定前 100/50/10/1 ms 的位置、命中消失和碰撞待判。候选 2.4.206 → 2.4.207。

- 207专项 · gradlew.bat --offline --build-cache --console=plain deploy --continue，6m45s 成功，70 项 Regression 及 check/build/deploy 通过，版本 2.4.207。构建配置仅增加 captionJudgementRegression 和 check 依赖。

- 207专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/stage207.gradle stage207Capture，21s 成功。Knot + 隐藏 GLFW 窗口，通过 ImGuiRuntime.endFrame 和 renderPendingDrawData 绘制及回读文字弹窗，验证勾选切换。

- 207专项 · Charter V2 的 Level、HitSoundManager 和 Reborn 的 Level、SoundGuidance 均跳过无组号 HOLD，Maker 实机测试按普通单点命中补 PRESS，组规则不变。Reborn JudgeManager、NoteObject 和 DustParticleGuidance/ItemParticleGuidance 对照，按判定帧渲染 DODGE；PaperMC/Paper main 的 org/bukkit/Color.java 核实橙、蓝、绿、青 RGB。312 项受管目录不变，verifyMakerDistribution 通过。Rhythmc 3.0/mods 已部署唯一 Maker 2.4.207，SHA-256 7CA06E1C79DF8E3DBE0D7A44530A88A3C7AEAC7C22E28C7AD28BF270C494DBBE，备份 206 且清单 10 份。未启动新版本实机确认声音、移动、文字双击。

### 2.4.208 · Auto Play 镜头与自定义画面
- 208专项 · 基线 2a7ca66（2.4.207）。原有七项本地改动保留，312 个受管目录。工作台专用 MCP 未连接，使用本地 Fabric 1.21.11 Yarn build.6、JDK 25.0.1 javap 核对 MinecraftClient 在 tick、Mouse.tick 后调用 GameRenderer.render，调整试打采样。

- 208专项 · gradlew.bat --offline --build-cache --console=plain autoAimRegression playTestRegression captionJudgementRegression --continue，41s 成功。首轮连续直线 3.927–4.037 格/秒，移动眼位 30/60/144/240 fps × 0.5/1/1.5/2 倍速共 768 个 CRIT；相邻、分离、多种音符和停顿回正通过。

- 208专项 · `sharedSettingsRegression playTestRegression noteDistanceRegression --continue` 40s 通过。按版本实例根 `rhythmc maker` 统一设置，最新版可用旧设置首启迁入，100 次换世界及坏文件和预设删除后再启动测试通过。登记新增测试包 config 后目录 313。

- 208专项 · `pictureRegression compoundRegression compoundOperationsRegression --continue` 1m22s 通过。Yarn 1.21.11 TextDisplayEntityRenderer 与内置 font/include/space.json 确认原版背景宽度和锚点，Reborn GpTextDisplay、ColorUtils 确认 XYZ 和颜色。合成 8 个对象展开 127 个展示实体、383 条官方事件，RMCD 往返、动画、裁剪、跨版本隔离与嵌套保护通过。

- 208专项 · `compileTestJava --continue` 16s 通过。接入 2.0 画布输入、分类、选取、预设、粘贴、撤销与图层管理。

- 208专项 · 隔离 GLFW 隐藏窗口 `-I .local-workspace/tmp/stage208.gradle stage208Capture` 24s 通过。实际 ImGui 输入和 OpenGL 回读，绘制、确认弹窗、提交 6 个对象 149 个实体、重开和无修改取消正常。

- 208专项 · `testClasses stage208Capture pictureRegression --continue` 36s 通过。默认文字按落点背景选对比色，用户明确选色优先；合并填充边缘取消额外 AA；提高条带采样密度，等宽高菱形只需 1 个面。

- 208专项 · `compileTestJava` 11s 通过。按 Yarn 1.21.11 的 TextRenderer.GlyphDrawer / VertexConsumer 生成字形四角，OpenGL 4.3 内复制当前页面，RED8 按强度映射透明度。关闭后的下一帧或 Screen 释放时清理。

- 208专项 · 首次隔离 runClient 的临时测试模组编译成功，GLFW 隐藏窗口启动，单人世界未打开。Loom 实际游戏根目录取默认 run，未按任务 workingDir 加载沙箱存档，测试探针超时不能算通过。追加 --gameDir 与路径断言后再测。

- 208专项 · QA b 使用 --gameDir 进入独立世界，运行 1m20。读取另一世界较新的 12 分拍，3.997s 进入 30 音符测试谱，29 个特效读回一个画面，自动模式 CRIT 30/30，成绩 1 条，退出后画面实体归零。实拍发现空白载体在当前字体出现白色方框，预览走了模糊回退路径，继续修正。

- 208专项 · QA c 1m17，真实玩家横向位移 30/30 CRIT、成绩持久化、9 个画面实体按时清零。格式重置包裹空格消除了白字形。截图与运行时字宽显示两个空格为 5px 而非原版 8px，边框因此不闭合。GL 4.3 能力为 false，图集 RED8 256×256。计划使用无字形的背景与核心 3.2 兼容路径。

- 208专项 · QA d 1m14，3.3 上成功镜像 5 页实际字形，GL 错误为 0，文字清晰。仅颜色重置会被渲染成零行，导致背景高度为零。对照 1.21.11+build.6 的 TextDisplayEntityRenderer 字节码，验证改用两行零宽的 1×20 背景。移动 CRIT 30/30。

- 208专项 · QA e 1m14，格式重置包裹换行实测两行。1×20 背景播放截图中矩形边框闭合、无白色乱码，图集 5 页、GL 0、移动自动判定 30/30，退出清零。判定框外的线条受场地照明和墙体遮挡，继续检查。

- 208专项 · testClasses、临时 stage208Capture、pictureRegression、captionLifecycleRegression、stageInteractionRegression 1m13 通过。新增 PictureTrack 仅在播放/RMCC 合成轨道矩阵，验证变更轨道后能重算且不破坏 RMCD 分组。独立画面锚点、选择和工具切换已编译。

- 208专项 · QA f 隔离 runClient 1m11，2.619s 进谱。轨道平移与画面 9 个实体同播、玩家横移，30/30 CRIT、成绩写入且清场后实体 0、GL 0。确认边框闭合且线条恢复同场照明。参照 examples/RhythMC-Reborn 的 GpTextDisplay、TextDisplaySyncTrackEffect，将新画面的定位与相对变换分离，保持旧事件语义。

- 208专项 · autoAimRegression playTestRegression captionJudgementRegression 29s 通过。旋转几何中心、反向开场、倾斜轨道水平回正、分离 TAP 点击中心、零准度、同拍 20,000 LOOK 共 139ms，移动眼位 768/768 CRIT，匀速段 3.927–4.037 格/s。

- 208专项 · 初版全量回归 `gradlew.bat --offline --build-cache --console=plain check -x verifyMakerDistribution --continue` 成功 7m27s，73 个 Regression 任务通过。版本暂为 2.4.207，发行包校验留到唯一一次 deploy。后续代码性能与数据路径改动单独复验。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain rmcdRegression chartBackupRegression noteEditingRegression trackEditingRegression effectClipsRegression instantNoteWorkspaceRegression captionLifecycleRegression playTestRegression --continue` 成功 59s。全量快照合并、RMCD 流式校验读写、按修订排序的写入和静态字幕快速路径已通过这 8 项原有回归。

- 208专项 · `scoreFingerprintRegression noteEditingPerformanceRegression --continue` 离线增量成功 12s。历史成绩指纹逐字节兼容，3000 音符在当前线程分配量 19,700,056 → 4,283,144 字节，192 MiB 堆三次 12 万音符指纹耗时总计 1552ms，最后一个音符改变可区分。

- 208专项 · `projectIntegrityRegression --continue` 离线成功 15s。256 MiB 堆，10 万音符 33,538,827 字节，快照 17.3ms / 写盘 812.2ms / 读取 803.6ms。80 个交错修订、同 ID 双世界、删后迟到写、6 种文件损坏/缺失、两代同时损坏时拒写、错误拍分和尾随字节都通过。

- 208专项 · 第六轮隔离 Minecraft `-I .local-workspace/tmp/pictureqa208/qa.gradle runClient -PqaRun=g` 成功 1m21s。真实服务器连存 24 次后再改元数据，回读标题、BPM、30 音符与 47 事件正确，进谱 2859ms；暂停时间冻结、移动 Auto 30/30 CRIT、记录 1，9 实体归零、GL 0、中文路径 imgui.ini 已成功写出 930 字节。发现恢复倒计时按开场逻辑回看前一秒，继续修。

- 208专项 · 隔离 Minecraft 第七轮 `runClient -PqaRun=h` 成功 1m22s，读取上次写出的 ImGui 布局 930 字节。78 个实体包括离线固化字体、三角形和椭圆，进谱 3106ms，24+1 连存回读 392 事件，热栏 5 重开无半局成绩，暂停恢复倒计时视角漂移 0.0°，30/30 CRIT，1 条成绩、结束 0 展示、GL 0。

- 208专项 · `pictureRegression autoAimRegression playTestRegression rmcdRegression --continue` 19s 中画面新增导出检查失败，探针用内部 `eventType` 读官方 RMCC 的 `effectType`，已核对 RmccWriter。其余三项通过，含 768/768 CRIT，不发布本次中间结果。

- 208专项 · 补跑 `pictureRegression --continue` 12s 失败于检查探针逐条读初始颜色。官方 Reborn `EffectFactory.createTextDisplayEffect` 读取创建变换与文本，颜色由紧随的 `TEXT_DISPLAY_EFFECT/BACKGROUND_COLOR` 设置。将校验改为按同一显示 ID 跟踪创建、样式、运动和移除全周期。

- 208专项 · `pictureRegression rmcdRegression chartImportRegression --continue` 离线成功 20s。三档均实写 RMCC 3 个显示、104 事件并回读，RMCD 画布与跟随完整，压缩 RMCC 可读且拒绝截断帧。针对 Reborn EffectFactory 未实现 FRAME 子类型及透明底需单独设置，自定义画面免于合并、删首帧背景、缩短 ID。另测 768/769 展示、16384 采样点、1 万轨道键分配成 1628 个事件、5000 分离草稿按槽位复排。

- 208专项 · `regionEditorRegression regionPlacementRegression regionBatchRegression regionGenerationRegression regionPlacementRulesRegression sceneBuildingRegression regionPatternRegression compoundRegression compoundOperationsRegression --continue` 九项 1m04s 通过，覆盖分组、越界、批量、生成及场景和复合片段操作。

- 208专项 · 隔离 `runClient -PqaRun=i -PqaMods` 2m30s 结束，加载实例 16 个前置/第三方及开发中的 Maker。1440×810 设置、大厅列表、谱面菜单五页、轨道、R、特效 1/2、B 和画布均渲染，进谱 2674ms、重开横移 30/30 CRIT、暂停 0 漂移、78 展示回收。探针先走了重开分支，退出标签未作验收。Loom 开发时动态重映射出现 Lattice overwrite 和 CustomSkinLoader 资源方法递归，需用正式 intermediary 环境复核，离线更新请求拒绝不作产品问题。

- 208专项 · 非发布 `qaProdJar verifyMakerDistribution --continue` 25s 通过。隔离探针单独 remap，测试辅助类和 Mixin 不进入 Maker。使用当前未递增的开发验证包，正式版本由 deploy 唯一递增。

- 208专项 · 正式命名空间隔离 MC `leavej` 使用实例 1.21.11 / Loader 0.19.5、68 个游戏与库文件及 16 个配套 Mod、候选 Maker 和独立测试探针。1280×720 进谱 1700ms，24+1 保存、B、R，9 格退出无成绩且槽位恢复，78 显示归零、GL 0，进程 0。未复现开发重映射异常。新增 `regionScaleRegression` 首次 10s 在 nested HOLD interval 正确复现同列短 HOLD 遮蔽长区间的问题，10 万音符 400 次框选分配 9760 字节。

- 208专项 · `regionScaleRegression holdPlaybackRegression regionBatchRegression regionGenerationRegression regionPlacementRulesRegression noteEditingRegression --continue` 18s 通过。HOLD 区间按列维护并集，区域补帧上限在分配期间检查。160 MiB 堆覆盖 10 万音符 400 次动态框选 791.7ms / 9760 B 分配、属性/复制/删除/撤销、重叠 HOLD 以及 6 万拍超限原子拒绝。

- 208专项 · `qaProdJar verifyMakerDistribution --continue` 21s 通过。复核补帧限制修复后的包，测试用两世界只复制空白实验世界 level.dat，未带入任何项目。

- 208专项 · 实例同版独立 Fabric 三轮 `setk / getl / backm` 1440×810 → 1050×600 → 1920×1080。甲写每拍 16、43 格、1.2 倍、音乐和判定音量、打击套装与音高、侧栏、音符和特效预设。乙、甲重启后读回全部匹配，乙查不到甲的谱面、甲仍能回读先前 30 音符且查不到乙的谱面。进谱 3154/1455/2340ms，都经 24+1 连存、重开、暂停、横移，均 CRIT 30/30、GL 0、无残留，进程退出 0。

- 208专项 · `testClasses stage208Capture editorRefinementRegression trackEditingRegression trackPresentationRegression effectClipsRegression pictureRegression regionScaleRegression --continue` 1m11s 通过。基线 2a7ca66 轨道/特效缓动含编号 1/2/32 的原差异、NaN、无穷和越界，80180 次精确比对全同。1246 条 ImGui 前缀测量等价。画笔/图形/文本、Ctrl+D/Z/Shift+Z、删除、Ctrl+S、再打开六项对象 154 展示。

- 208专项 · `testClasses stage208Capture qaProdJar verifyMakerDistribution settingsHelpRegression --continue` 45s 通过。浮动 ImGui 单标签被自动放入 dock，普通 size constraint 并不限制其外框。仅收回超出屏幕的独立节点，1280×800 切换 760×420 实测 (8,8) 744×404，真正的时间轴 dockspace 不动。

- 208专项 · 正式 Fabric 隔离 `smalln / smallo` 都返回 0，实机 960×540 与 1280×720 分别进谱 1842/1596ms，设置/声音/显示/帮助、列表、导出、B 舞台读图、完整播放无越界，均 30/30 CRIT。早先 getl 新世界首次加载的轨道、手和画面整体偏暗，本次未复现，进一步采集实际动态维度而非对外伪装维度的两端光照。

- 208专项 · `qaProdJar verifyMakerDistribution projectIntegrityRegression effectClipsRegression compoundRegression compoundOperationsRegression pictureRegression --continue` 1m24s 通过。十万音符快照、写、读 20.2/883.2/804.8ms，80 次交错保存、6 种中断、复合片段及画面导出通过，下一步实机注入磁盘提交失败。

- 208专项 · `game208.py editp 1440 810 third` / `wideq 1152 648 fourth` 在两个全新隔离世界的正式映射客户端通过，16 个第三方模组。临时占用项目索引使提交失败，UI 仍 dirty，解除后重试回读图形 X +0.25，1.0 无画面；两轮 24+1 连存、重开、暂停恢复、横移 30/30 CRIT、78→0 展示，GL 0。服务器和客户端播放点天光14、方块光11，未复现先前一次初次进图发黑。

- 208专项 · `scoreFingerprintRegression playTestRegression autoAimRegression verifyMakerDistribution --continue` 35s 通过。192MiB 下 12 万条偏差流式写回读 1072ms、12 万音符指纹三次 1719ms，损坏与溢出记录跳过，平分取最早、最高连击独立。ImGui 1.86.1 本地 javap 确认列表裁剪回调签名，改为仅筛选变更时重排、只绘可见行，谱面音符数与最佳数据不再逐帧全扫。

- 208专项 · `qaProdJar verifyMakerDistribution --continue` 7s 通过。本机隔离测试增加 256 个图层、768 个展示、1 万行历史切换及重复编号拦截，不加入生产 JAR。

- 208专项 · `game208.py heavyR 1280 720 third` 和 `heavystaticS 1024 600 fourth` 均以 2720MiB 堆通过，实机静态/跟随轨道的 256 图形与 768 展示均出现，采样 75–89 FPS，重开暂停横移各 30/30 CRIT、恢复偏差 0、GL 0、退出 0 残留。重复 ID 启动被阻止。合成 1 万条历史当前版本 8888、全部版本 Auto 5000、最高连击 919，画面及两个筛选截图已检查。

- 208专项 · `chartMenuExportRegression projectIntegrityRegression noteEditingPerformanceRegression noteEditingRegression verifyMakerDistribution --continue` 59s，首项失败。菜单兼容快照改用 applyMetadata 时漏拷 ID（可编辑字段不包含 ID），ChartDimensionManager.key 正确拒绝。其余通过，10 万音符+1.5 万组的 100 次打开 6.35ms。复用完整的菜单元数据构造替代两处维护。

- 208专项 · `chartMenuExportRegression projectIntegrityRegression noteEditingPerformanceRegression verifyMakerDistribution --continue` 48s 通过。兼容菜单复用同一元数据副本，实例化只读缓存不绑定写盘目录，首次保存由服务端解析。10 万音符 + 1.5 万组时 100 次取单音符 6.8ms，导出使用完整谱面。

- 208专项 · `projectIntegrityRegression chartBackupRegression rmcdRegression chartMenuExportRegression makerProjectRegression scoreFingerprintRegression --continue` 57s 全通过。10 万音符缺失主索引，从完整上一代恢复、流式写 ZIP、解包副本校验共 4485.6ms，ZIP 1,123,316B，截断不发布、不动成功副本。摘要与单音符临时快照禁止作为完整缓存、备份和存档来源，瞬态标记不改变格式。

- 208专项 · `autoAimRegression playTestRegression captionJudgementRegression --continue` 24s 通过。大叠押改在线去重、保留最多 64 个不同几何选项，HOLD/DODGE 长序列只由轨道光标追踪方位。10 万 LOOK 同拍 106ms 全判，502 个分离位置取末尾相邻组、2500 个纯 HOLD 水平朝向、移动 768/768 CRIT、连续路径 3.927–4.037 格/s。

- 208专项 · `sharedSettingsRegression settingsHelpRegression personalizationRegression regionPatternRegression editorStageViewRegression noteDistanceRegression verifyMakerDistribution --continue` 1m15s，新增并发测试暴露 Windows 同文件并行 ATOMIC_MOVE 被拒，其他通过。保留临时文件分开写，串行化针对共享设置的最后一次检查和替换。

- 208专项 · `sharedSettingsRegression verifyMakerDistribution --continue` 24s 通过。60 次多线程提交同路径、100 次切换、损坏源保留、空与半成品拒绝。单项设置基于最近成功版本修改，落盘失败不发布 UI 草稿，避免大厅文字 UTF-16 截断 emoji。

- 208专项 · `scenePackageRegression judgeFrameColorRegression sceneVolumeRegression --continue`，编译成功，前两项通过，新场景压力回归在 21s 因截断 NBT 触发原生崩溃报告路径而失败。将读取异常统一转为含原始原因的 IOException，确保损坏的文件不会中止整个列表或保存流程。

- 208专项 · `sceneVolumeRegression scenePackageRegression judgeFrameColorRegression --continue`，BUILD SUCCESSFUL in 15s。384 MiB 堆内 256³ 稀疏与密集结构、16,384 帧坐标上限、跨字节 Palette、截断文件和旧包保留等用时 3213ms。列表核验复用完整 VarInt 解码检查，无须分配整个 int 方块数组。

- 208专项 · `qaProdJar verifyMakerDistribution --continue`（独立初始化脚本），BUILD SUCCESSFUL in 20s。测试模组新增实例设置交错编辑与文件占用模拟，不进正式包。

- 208专项 · `game208.py prefsT 1440 810 third`，隔离 Fabric 正式映射实机。交错改播放方式、距离和声音，锁定 settings.json 后拒写且内存原件完整，解锁重试、回读和恢复原值通过。进入 1544ms，30/30 CRIT，展示 78→0，GL 0，正常退出。

- 208专项 · `scenePackageRegression sceneVolumeRegression chartMenuExportRegression projectIntegrityRegression chartEntryHandshakeRegression --continue`，BUILD SUCCESSFUL in 50s。新增同次读取版本与内容一致、跨维度拒读、缺失集合无伪造值等验证。10 万音符快照/存/读 22.2/850.4/685.4ms，压缩恢复 3818ms。

- 208专项 · `qaProdJar verifyMakerDistribution --continue`，BUILD SUCCESSFUL in 25s。加入场景坐标判定、重置与退出读取探针，正式渲染由客户端 SceneEditorGuides 负责，清除了无调用的旧粒子代码。

- 208专项 · `game208.py sceneU 1440 810 third` 完成创建、保留旧包和重置至同 ID 第 2 版，搭建入口验证超时（进程正常退出，未出现 PASS，试验判失败）。补充客户端发送时机与服务端队列、坐标、快捷栏取证，后两例按顺序停止未运行。

- 208专项 · `qaProdJar`，BUILD SUCCESSFUL in 7s，调整隔离场景观测探针。

- 208专项 · `game208.py sceneX 1440 810 third`，尚未进世界时原生退出 0xC0000409。隔离实例 latest.log 留下了 Flashback `imgui.moulberry90.ImFontAtlas.nBuild → ReplayUI.initFonts` 的字形范围断言，Windows 应用事件 1000 记录 OpenAL.dll。没有本轮 hs_err 或 MC 崩溃报告，不能断定唯一根因，保留原模组集再次实测。

- 208专项 · `game208.py sceneY 1440 810 third` 原生异常未复现，场景测试时发送进入命令正值重置，服务端无等待请求。核对 `ClientPlayNetworkHandlerMixin` 确认为忙碌拦截，调整探针等场景重置完成，不绕过交互门禁。原文件正确更新到修订 2。

- 208专项 · `qaProdJar verifyMakerDistribution --continue`，BUILD SUCCESSFUL in 25s。限量预读场景接下来的 48 列，复用自动到期的区块票。探针等待正常交互可用。

- 208专项 · `game208.py sceneZ 1440 810 third`，实机重置 1883ms，六面内外 12 个哨兵和点击边界校验通过。玩家落在 X=600.5，快捷栏 1/9、R 切换、显式保存回轨道、再编辑后直接退出，保存至修订 4，重新读盘绿宝石块与钻石块在位，缓存清空。

- 208专项 · `game208.py scenequeueAA 1152 648 fourth` 实机通过。重置 2152ms，保存中检测到队列忙后立即退出，关服重新读盘修订 4，无重复保存，最后添加的标记、快捷栏与边界都正确。

- 208专项 · `game208.py scenefullAB 1440 810 third`，实机按六面极限坐标保存 256×256×256，关闭后逐址读盘通过。三个新进程场景测试均退出 0，17s 级关服墙钟包含 MC 多维度写区块，非纯保存耗时。

- 208专项 · `qaProdJar verifyMakerDistribution sceneVolumeRegression scenePackageRegression sceneBuildingRegression --continue`，BUILD SUCCESSFUL in 38s。场景预览按实例世界、谱面、场景和结构哈希分开，只处理可见项，已有 PNG 直接复用。满尺寸位图寻址、保存后失效写、已有图保护及删除后迟到写通过（384 MiB 堆，3928ms）。

- 208专项 · `-I .local-workspace/tmp/pictureqa208/qa.gradle qaProdJar` 7s 通过。隔离列表探针添加 87 个场景及关闭中断、删除 GL 纹理后重开校验。

- 208专项 · `game208.py thumbAC 1440 810 fourth`，87 个场景只生成可见 6 个，取消和缓存回读通过，但截图跨行且关服退出 0xC0000409，整轮失败。实际 FATAL 栈为新加的 ScenePreviewTextures.clear 在 Netty Local IO 的 DISCONNECT 回调调用 glDeleteTextures。Yarn GlCommandEncoder.copyTextureToBuffer 还会设置 GL_PACK_ROW_LENGTH=截图宽度并保留，800 的行宽影响后续截图。修复两处后复测。

- 208专项 · `qaProdJar verifyMakerDistribution --continue` BUILD SUCCESSFUL in 24s。断开连接回调改用客户端执行器，同步停止时先在渲染线程释放缓存。截图接口在命令返回后恢复 PACK_ROW_LENGTH，探针断言行宽。

- 208专项 · `game208.py thumbAD 1440 810 fourth` 同流程回归成功，87 项列表取消渲染再开后 2193ms 只生成 6 张可见卡片，72³ 完整渲染，首图 116349B。截图恢复完整，删除 GL 纹理并重开读回、旧图不被替换、进程退出 0。

- 208专项 · `autoAimRegression --continue` 14s。新增 3/4/5/9 连排及空心环实测，首个三连 LOOK 复现 x=-0.5（预期 0），原因是原算法只比较相交矩形子集。

- 208专项 · `game208.py thumbmaxAE 1152 648 third` 成功。256³ 密集结构途中关闭再开、87 项只生成可见 5 张、图像存取和释放通过，进程 0。白盒计时共 21536ms（含第一张密集结构），采样 83 FPS。下一步在后台剔除完全遮挡的模型。

- 208专项 · `autoAimRegression playTestRegression captionJudgementRegression --continue` 27s 成功。连通 LOOK 取可判定的整体几何中心，分组按运动路线，空洞选真实音符中心。3/4/5/9 连排、双岛、空心环、10 万同位 96ms、移动 768/768 和连续 3.927–4.037 通过。

- 208专项 · `qaProdJar verifyMakerDistribution sceneVolumeRegression sceneBuildingRegression --continue` BUILD SUCCESSFUL in 36s。使用客户端分批解析的方块不透明表在后台遍历外露部分，检查 256³ 透明材质和实心外壳两种表面。

- 208专项 · `game208.py thumbmaxAF 1152 648 third` 成功。相同 256³ 密集测试和 87 项列表，等待 5 张可见图 21536 → 4218ms，采样 86 FPS，关服 0。用 Pillow 解码各 RMA 的 800×450 preview.png 逐像素差异 0，五份字节也完全一致。

- 208专项 · `-I .local-workspace/tmp/stage208.gradle stage208Capture pictureRegression effectClipsRegression studioDurationRegression --continue` 59s 成功。500 次连续拖动、80 次撤销/重做、分割合并、普通文字与自定义画面混合预设、复合内筛选和分轨归属均通过。

- 208专项 · `qaProdJar verifyMakerDistribution  --continue` BUILD SUCCESSFUL in 18s。更新画布列表和属性栏的正式映射包通过分发检查。

- 208专项 · `game208.py heavyAG 1280 720 fourth` 成功退出 0。复核 256 对象的可见行列表、三角图形和 768 个展示实体，一万条成绩切换筛选 5000 条，暂停恢复漂移 0、结束清理 0 实体、GL 0。

- 208专项 · `sceneVolumeRegression pictureRegression compoundOperationsRegression --continue` 34s 部分失败。缺轨、误轨重建及普通文本与画面碰撞分轨通过。新增 RMA 尾部截断测试复现仅少最后一个字节仍被认作有效包，ZipInputStream 只验本地条目，不检查完整中央目录。改为读取时交叉验证目录和实际条目及 CRC，写入仍需完整复验。

- 208专项 · `scenePackageRegression sceneVolumeRegression sceneBuildingRegression pictureRegression compoundOperationsRegression --continue` BUILD SUCCESSFUL in 57s。RMA 文件尾截断 1/22/32/80 字节、中央目录 CRC 篡损均拒绝且保留原件。缩略图与修订更新后列表缓存失效，256³ 密集、稀疏场景共 3815ms。混合预设和分轨通过。

- 208专项 · `qaProdJar verifyMakerDistribution  --continue` BUILD SUCCESSFUL in 21s。隔离环境增加场景复制、单独导入、删除世界落点及元数据一致性实测。

- 208专项 · `opsAJ` 正式映射环境进程退出 0，但真实世界场景断言 FAIL。副本区域为空、边框/判定距离未继承，较早 ID 的场景导入后列表与方块错位，重复复制名称冲突。只在隔离世界复现，12 个断言异常，未触及用户世界。

- 208专项 · `qaProdJar verifyMakerDistribution sceneBuildingRegression sceneVolumeRegression scenePackageRegression --continue` BUILD SUCCESSFUL in 38s。复制场景、位置保留、分批安装及回退通过编译和场景回归。

- 208专项 · `game208.py opsAK 1280 720 fourth` 真实运行 PASS，退出 0。两次复制各有唯一编号，较早 ID 的导入及删除原场景后分别核对金块、钻石块、蓝框、判定距离 3、许可证。保留原世界物理位置，以 editor/scene-workspaces.txt 记录槽位，菜单仍按 TypeID；不写入通用场景包。

- 208专项 · `qaProdJar verifyMakerDistribution scenePackageRegression sceneVolumeRegression projectIntegrityRegression --continue` BUILD SUCCESSFUL in 34s。场景绑定保护、禁止覆盖、包和工程完整性验证。

- 208专项 · `game208.py recoverAL` 退出 0，PASS。新进程重开 opsAK 3 个场景，ID 绑定、原位方块和设置正确，占用场地拒绝、锁定项目索引回滚后重试、重复导入和过期删除拒绝，原 30 个音符保留。

- 208专项 · `sceneWorkspaceRegression sceneBuildingRegression scenePackageRegression sceneVolumeRegression --continue` BUILD SUCCESSFUL in 34s。新增槽位索引截断、重复位置、最长名称、代理对和覆盖保护回归。

- 208专项 · `qaProdJar verifyMakerDistribution -PmakerWindows=true sceneWorkspaceRegression scenePackageRegression sceneVolumeRegression pictureRegression --continue` BUILD SUCCESSFUL in 41s。Windows 包仅排除 Zstd 的异平台原生文件。场景缓存流式哈希和写入进度，RMCC 导出压缩回读及 RMA 体积压力通过。

- 208专项 · `game208.py recoverAN` 退出 0，PASS。Windows 精简包真实 Fabric 启动与原生压缩往返、二次重启场景占用与索引失败回退通过。

- 208专项 · Windows 定向包 `-PmakerWindows=true` 在实际 Loader 检查 Zstd 原生往返。保留通用构建方式。依据本机 Gradle 解析的 zstd-jni 1.5.7-6，完整依赖与精简包进行文件比对。

- 208专项 · `recoverAN` 日志原生压缩读取成功（55 B 压缩数据）。Windows 候选 JAR 17,656,406 B 对旧版 23,531,954 B，保留 Zstd 43 个文件，移除 15 个 .so/.dylib，其余 17 个嵌入依赖逐字节相同，5 处 PNG 解码 RGBA 一致。SHA-256 校验后读结构，场景导入复用不可变块数组，最大体积少分配 64 MiB。`git -c core.autocrlf=false diff --check` 把既有 CRLF 资料行读作行尾空白，按 Windows 工作树改为 `git -c core.whitespace=cr-at-eol diff --check -- build.gradle src` 通过。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain deploy -PmakerWindows=true` BUILD SUCCESSFUL in 7m 59s。79 个 Regression 任务。根据 build 依赖全量执行，Windows 平台包。

- 208专项 · 上条 79 为 Gradle 日志中匹配的任务行数，复核 `captionJudgementRegression` 在输出中出现两次，去重为 78 项通过。`check` 未接入 `audioFormatSupportRegression` 和 `playbackHotbarRegression`，单独定向补跑。正式包 17,656,405 B，SHA-256 8381491f6d8d99f329bf313a0d132214a560549e389fb060d02788fc266d3cf6。源目录前后 313 项，无变化。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain audioFormatSupportRegression playbackHotbarRegression --continue` BUILD SUCCESSFUL in 5s。2 个 Regression 任务。手动运行未接入 check 的音频与快捷栏。

- 208专项 · 实例历史 latest.log 对应 2.4.206，实际部署目录只有 2.4.207。将校验过的 2.4.207 备份到 backups/releases 并按清单移出最早 2.4.197，留 10 份。已部署至 Rhythmc 3.0/mods/rhythmc-maker-2.4.208.jar，17,656,405 B，版本、元数据和完整 SHA-256 与发行包一致，旧文件已移除。

- 208专项 · `game208.py editAQ 1280 720 third deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。画面修改、占用失败保持草稿、解除后重试，回读及 1.0 隔离，连存、重开、暂停、横移、成绩和显示清理实测。

- 208专项 · `game208.py thumbmaxAR 1152 648 third deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。256³ 密集场景及 87 项列表，取消、重新打开、纹理释放和预览读回均完成。

- 208专项 · `game208.py heavyAS 1280 720 fourth deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。256 对象，768 展示及一万条成绩筛选。横移试打、暂停恢复、收尾实体清理。

- 208专项 · `game208.py scenequeueAT 1152 648 fourth deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。场景重置，保存队列非空时退出服务器，回读边界和最后修改。

- 208专项 · `game208.py recoverAU 1280 720 fourth deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。跨进程复开，场地碰撞、索引锁定、回退、重试、重名 ID 和过期删除。

- 208专项 · `game208.py prefsAV 1440 810 third deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。设置写入冲突、恢复和保存、普通图形与文字、试打和成绩。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain audioFormatSupportRegression -PregressionMp3=.local-workspace/tmp/verify208silence.mp3 textDisplayPlaybackRegression holdPlaybackRegression playTestRegression autoAimRegression --continue` BUILD FAILED in 2s。暂不发布，查找首个失败项。

- 208专项 · `208audioAW` 未运行到测试，PowerShell 把未加引号的 -PregressionMp3= 和文件路径拆开，Gradle 把文件名识别为任务。改用带引号的项目属性，补测本机 imageio-ffmpeg 生成的 1.5 秒静音样本。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa.gradle -I .local-workspace/tmp/toj208.gradle readOnlyTojita208 audioFormatSupportRegression "-PregressionMp3=.local-workspace/tmp/verify208silence.mp3" textDisplayPlaybackRegression holdPlaybackRegression playTestRegression autoAimRegression --continue` BUILD FAILED in 17s。暂不发布，查找首个失败项。

- 208专项 · `208audioAX` 文字、HOLD、试打与自动镜头、只读样谱检查通过，MP3 的 1.5s 样本未达到回归中 PCM 的完整长度断言。改用 90s 静音片段验证。原用户 2.0 样谱只读检查 6592 音符/52772 事件，7160 个空文本创建、38236 个变化、7160 个移除，50 处按 ID 对比顺播及跳转状态，峰值 1331，尾部归零，原件逐字节不变。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa.gradle -I .local-workspace/tmp/toj208.gradle qaProdJar readOnlyTojita208 audioFormatSupportRegression "-PregressionMp3=.local-workspace/tmp/verify208long.mp3" textDisplayPlaybackRegression holdPlaybackRegression playTestRegression autoAimRegression --continue` BUILD FAILED in 12s。暂不发布，查找首个失败项。

- 208专项 · `208inputAY` 的 5 项回归均通过，MP3 断言要求 PCM 大于 1,000,000 B，90s 静音样本读取 44.1kHz 双声道 15,888,384 B。临时 QA208 调用了另一个包中非公开的测试 helper，探针编译未过。改为直接调用已公开的 EffectPayload，不修改产品可见性。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa.gradle -I .local-workspace/tmp/toj208.gradle qaProdJar readOnlyTojita208 audioFormatSupportRegression "-PregressionMp3=.local-workspace/tmp/verify208long.mp3" textDisplayPlaybackRegression holdPlaybackRegression playTestRegression autoAimRegression --continue` BUILD SUCCESSFUL in 16s。5 个 Regression 任务。修复测试探针，50 个跳转点、旧事件转换、MP3 和自动判定复测通过。

- 208专项 · `game208.py legacyAZ 1280 720 third deployed`，进程退出 0，未通过。FAIL java.lang.AssertionError blank or visible mismatch。

- 208专项 · `legacyAZ` 退出 0 但探针实机断言未过。先核对分流到测试谱的事件数量和类型属性，保留安装包现状。将 QA 的选择条件与只读样谱校验统一为兼容 eventType/effectType，加入事件数量前置断言。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa.gradle qaProdJar -I .local-workspace/tmp/toj208.gradle readOnlyTojita208 --continue` BUILD SUCCESSFUL in 10s。0 个 Regression 任务。仅重新构建测试探针，验证已导入事件的兼容类型和可见身份，用户样谱只读。

- 208专项 · `game208.py legacyBB 1280 720 third deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。在静音测试谱中复用原样谱文字事件，仅改变测试时间间距，读取真实可见字形数与回收状态。

- 208专项 · `game208.py legacypeakBC 1280 720 fourth deployed`，进程退出 0，未通过。FAIL java.lang.AssertionError high density peak missing。

- 208专项 · `legacyBB` 测试加载 1800 条文字事件，客户端可见 0 → 150 → 300 → 450 → 0。`legacyAZ` 探针仅取 effectType，因内部使用 eventType 而没有载入事件。`legacypeakBC` 载入 50150 条事件的 10 倍速试验，实机峰值 1095，末段 606，进程 0 但未达到要求。先按原始 50ms 每刻复测并延长峰值停留，排除采样。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa.gradle qaProdJar -I .local-workspace/tmp/toj208.gradle readOnlyTojita208 --continue` BUILD SUCCESSFUL in 12s。0 个 Regression 任务。静音 38 秒，原时序和加速时序分别测试峰值停留及后续移除。

- 208专项 · `game208.py legacypeakrealBD 1280 720 third deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。保持第 663 刻后延迟 2.4s 执行后续移除，实机 1331 → 606 → 0，GL 0。

- 208专项 · `game208.py legacypeakBE 1280 720 fourth deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。保持第 663 刻后延迟 2.4s 执行后续移除，实机 1331 → 606 → 0，GL 0。

- 208专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa.gradle qaProdJar -I .local-workspace/tmp/toj208.gradle readOnlyTojita208 --continue` BUILD SUCCESSFUL in 12s。0 个 Regression 任务。额外保留原始事件间隔，仅测试端抽样，发行包不变。

- 208专项 · `game208.py legacypeakrealnativeBF 1280 720 third deployed`，进程退出 0，PASS。安装目录 2.4.208、原生 Zstd 往返通过。未延长第 663 刻，原速静音绕过实体采样间隔误差，实机高峰及移除。

- 208专项 · 只读样谱抽取 50,150 条文字事件到隔离静音谱，复查初期和 663 刻的高峰。`legacyBB` 用 1800 条事件确认空白阶段无可见文字、依次 150、300、450 个。`legacypeakrealBD` 与 `legacypeakBE` 增加 2.4s 停留后分别在原速和 10 倍缩时实测 1331→606→0。`legacypeakrealnativeBF` 取消额外停留、保留原 50ms 间隔，33.238s 读到 1331 个非空字形，33.440s 读到 606 个，退出归零，GL 0，画面可见。10 倍无停留时 663 到 667 仅 20ms，早一轮只采得 1095，不据此宣称每帧必见。未在用户世界运行，未使用歌曲或外部场景包。

- 208专项 · 收尾核验 2a7ca66 → 2.4.208。正式 `deploy -PmakerWindows=true` 7m59s，78 项不同的回归加单独音频与快捷栏 2 项共 80 项。安装包 10 次独立进程验收通过（editAQ、thumbmaxAR、heavyAS、scenequeueAT、recoverAU、prefsAV、legacyBB、legacypeakrealBD、legacypeakBE、legacypeakrealnativeBF），不计中途未达标的诊断轮。自动镜头与画面、共享配置、存储与场景修复需要业务代码和混入实现，Gradle 登记回归及 Windows 定向压缩，版本由 deploy 写入，五份 PNG 同像素压缩。正式安装包与备份校验完成，Git 状态在提交与推送后写入本机发布记录。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain compileJava` BUILD FAILED in 44s。暂不发布，查找首个失败项。

- 209专项 · compileJava 首次失败为画布边框变量 b 与底边重名，改名为 edge，准备增量重验。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain compileJava` BUILD SUCCESSFUL in 25s。0 个 Regression 任务。画布边框命名修正。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain pictureToolsRegression pictureRegression textMotionRegression textDisplayPlaybackRegression captionLifecycleRegression editorStageViewRegression playbackDisplayInterpolationRegression studioPlaybackRegression audioPlaybackSyncRegression effectClipsRegression --continue` BUILD SUCCESSFUL in 2m 12s。10 个 Regression 任务。绘制、字体、关键帧、播放头、字幕、同步定向回归。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa209.gradle qaProdJar verifyMakerDistribution -PmakerWindows=true` BUILD SUCCESSFUL in 1m 12s。0 个 Regression 任务。隔离客户端探针及候选发行包。

- 209专项 · 隔离实机 canvas209a，1440×810，游戏退出码 0。未通过探针验收，检查首个失败点。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa209.gradle qaProdJar verifyMakerDistribution -PmakerWindows=true` BUILD SUCCESSFUL in 17s。0 个 Regression 任务。补取客户端与服务端退出区间的对象数量。

- 209专项 · 隔离实机 canvas209b，1440×810，游戏退出码 0。连续跳转、实体存活、往返、画布提交及 GL 清理通过。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa209.gradle qaProdJar verifyMakerDistribution -PmakerWindows=true playbackWeatherTimeRegression pictureToolsRegression textDisplayPlaybackRegression audioPlaybackSyncRegression` BUILD FAILED in 16s。暂不发布，查找首个失败项。

- 209专项 · 画布行宽计算误用 ImGui 非静态重载，改用现有 ImVec2 输出参数。第一次实机确认 59 次跳转 ID 稳定，首次片尾清理采样未通过。第二次增加双方采样，客户端和服务端均为零，回退重新出现。进一步按服务端 tick 合并跳转。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa209.gradle qaProdJar verifyMakerDistribution -PmakerWindows=true playbackWeatherTimeRegression pictureToolsRegression textDisplayPlaybackRegression audioPlaybackSyncRegression` BUILD SUCCESSFUL in 44s。4 个 Regression 任务。分类和合流、参数栏宽度修正。

- 209专项 · 隔离实机 install209c，900×565，游戏退出码 0。连续跳转、实体存活、往返、画布提交及 GL 清理通过。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/pictureqa208/qa209.gradle qaProdJar verifyMakerDistribution -PmakerWindows=true pictureRegression pictureToolsRegression effectClipsRegression` BUILD SUCCESSFUL in 1m 22s。3 个 Regression 任务。加入三组字体及许可的发行包完整性校验，调整窄参数栏分类及暂停时过期实体清理。

- 209专项 · 隔离实机 reload209d，1200×730，游戏退出码 0。连续跳转、实体存活、往返、画布提交及 GL 清理通过。

- 209专项 · 隔离实机 audio209e，1360×768，游戏退出码 0。连续跳转、实体存活、往返、画布提交及 GL 清理通过。

- 209专项 · 基线 17c4508，2.4.208 → 2.4.209 由 deploy 自动增加补丁号。实机使用隔离的 1.21.11 Fabric 客户端和 Rhythmc 3.0 实例的 16 个配套模组，两个测试世界，静音样谱 30 个音符、2942 条事件。场景内 105 个文字实体连续往返 59 次 ID 不变。早期探针在片尾有残留，后续实测 64 个池中实体晚同步，已改成暂停时仅删除出界实体。最终在 1200×730 与 1360×768 确认结束与倒拖、字体重读、八手柄、画布提交、GL 清理，播放中拖动音频请求 true → false → true。未人工操作系统选择框，未打开用户世界。

- 209专项 · `gradlew.bat --offline --build-cache --console=plain deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression` BUILD SUCCESSFUL in 9m 39s。82 个 Regression 任务。Windows 发行包及额外音频、快捷栏检查。

- 209专项 · 以 Excalidraw packages/element/src/resizeElements.ts 的固定对边、中心缩放及比例约束作交互参考。字体取自 GitHub google/fonts 的 ofl/zcoolkuaile、ofl/mashanzheng、ofl/rajdhani，逐项核对 METADATA.pb、OFL.txt，原始 TTF 和许可文本随包分发。原版字使用现有官方逐字横向渐变，统一透明度，其他字体和图形支持任意方向双色渐变。旧叠加动画读取时保留，主动更换同类时收敛为一个。

- 209专项 · 最终构建日志共 82 行 Regression 任务头，按任务名去重共 81 项，无跳过。构建中途 remapJar 尚在写入，曾观察到通用 Zstd 包，构建结束后重验 Windows 版 22,774,383 字节，SHA-256 52845bc90900fefb7d966de04774dc717ee4cd15900da82c6a49caf8f13608ad，与旧版比较保留全部 43 个 Zstd 文件及其他 17 个依赖。受管目录前后 313 项一致。已核对实例日志 2.4.208，检测到占用，备份清单保留 10 份。占用替换脚本 tools/deployment/replace-2.4.209-20270102-120321.ps1，配套 .marker.json 与 .log，进程 44724，12:03:48 起等待最多 7200 秒。

- 209专项 · 隔离实机 audio209final，1440×810，游戏退出码 0。连续跳转、实体存活、往返、画布提交及 GL 清理通过。

- 210专项 · 上次待替换 2.4.209 已生效。后台日志 12:08:12 done，实例 JAR 22,774,383 字节、元数据 2.4.209 与 SHA-256 52845BC90900FEFB7D966DE04774DC717EE4CD15900DA82C6A49CAF8F13608AD 均复核通过，已移除对应完成标记。


- 210专项 · gradlew.bat --offline --build-cache --console=plain firstPlaybackRegression trackTempoRegression textDisplayPlaybackRegression captionLifecycleRegression makerProjectRegression，BUILD FAILED in 39s，退出码 1。
首次新回归在编译器入口误用编辑源 eventType 字段，被 RmccReadBack 拒绝。用 RMCC 的 effectType 更正新测试数据。

- 210专项 · gradlew.bat --offline --build-cache --console=plain firstPlaybackRegression trackTempoRegression textDisplayPlaybackRegression captionLifecycleRegression makerProjectRegression，BUILD SUCCESSFUL in 35s，退出码 0。

- 210专项 · Original210 原包只读回归，退出码 1。

- 210专项 · Java 启动参数文件改用 936 承载中文类路径。Original210 原谱和运行谱回归退出码 0。

- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle runClient -PqaRun=src1 -PqaW=1000 -PqaH=600，BUILD FAILED in 34s，退出码 1。


- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle runClient -PqaRun=src2 -PqaW=1000 -PqaH=600，BUILD FAILED in 6m 45s，退出码 1。

- 210专项 · 隔离 src1 因 Loom 的进程工作目录与游戏目录不同被探针拒绝，改由 FabricLoader 获取实际游戏目录。src2 原包首播录到渲染 2947 次、复用 74 次、拒绝过期缓存 252 次、未见旧文字通过。发现 740ms 前奏内第 4 轨先可见，调整第 0 拍隐藏状态。失败探针退出在测试世界关服阶段停留 4 分钟以上，核对专属进程、启动时间、父进程及多次 shutdown 栈后结束该隔离进程。

- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle firstPlaybackRegression qaProdJar runClient -PqaRun=src3 -PqaW=1000 -PqaH=600，BUILD SUCCESSFUL in 2m 28s，退出码 0。

- 210专项 · 首播基线 bf25691。原版 1.21.11 的 DisplayEntity.tick 在客户端刷新文字缓存，DisplayEntityRenderer 子类在 super 后复制 getData，核对 Yarn 对应本地类。原始包 076d6712… 的五轨 2131 处逐点、487 节点、RMCD 重读与重导对照最大误差 2.28e-13 格。src3 隔离世界首播、回跳、仅轨道和清理通过。3027 次有效文字提取，74 次重用、205 次过期缓存被拦，残留 0。第 0 拍前 LOOK 队伍深青，4 轨 60 拍前隐藏、60.015 已出现。包的 initial=true 在安装时按现有规则变 false，开场 ID 仍指原场景，首进 r1、frameBlocks=0 未变化。

- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle qaProdJar runClient -PqaRun=hello1 -PqaW=1152 -PqaH=648，BUILD SUCCESSFUL in 3m 43s，退出码 0。

- 210专项 · Hello (BPM) 2021 同次 JVM hs_err_pid44616 的 RenderSystem.flipFrame 访问异常，系统事件 1000、1001 与 WER 指向同 PID 的 AQ_Record 1.7.6 n_overlay.x64.dll，另载入 graphics-hook64 和 nvspcap64，无法仅据此锁定首次故障地址。测试世界 hello1 120 BPM、12 分、143.777959 秒静音时钟，Auto Play 共判定 4503 个，GL 错误 0、完成成绩 1 条。

- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle qaProdJar firstPlaybackRegression playTestRegression autoAimRegression captionJudgementRegression studioPlaybackRegression，BUILD SUCCESSFUL in 43s，退出码 0。

- 210专项 · gradlew.bat --offline --build-cache --console=plain firstPlaybackRegression captionLifecycleRegression playbackFlowRegression，BUILD SUCCESSFUL in 43s，退出码 0。


- 210专项 · gradlew.bat --offline --build-cache --console=plain bumpPatchVersion verifyMakerDistribution deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression，BUILD SUCCESSFUL in 9m 14s，退出码 0。

- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle qaProdJar，BUILD SUCCESSFUL in 10s，退出码 0。
- 210专项 · Windows 成品核对 2.4.210，82 个不同 Regression 任务通过，无跳过，313 个受管目录前后相同。verify.py 核 ZIP CRC、元数据、18 个依赖、模板、Windows DLL、成品不含探针和测试。单独 remap 隔离探针后发行包 SHA-256 未变。
- 210专项 · python -B -X utf8 game210.py srcfinal 1152 648，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 210专项 · srcfinal 成品原工程首播 2034 事件、487 源节点、82 个可编辑片段，前奏与实物队伍深青，轨 4 在 60.052 拍采样已解除隐藏，第 3 轨 64→65 前进 12 格。有效文字采样 2829，复用 74，拒绝旧缓存 170，过期放行 0。60、64 拍跳播、回前奏、仅轨道与结束清理通过，剩余实体 0。
- 210专项 · python -B -X utf8 game210.py barefinal 1152 648，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 210专项 · barefinal 仅运行谱首播 1874 事件，文字有效采样 3522，复用 74，拒绝 243，过期放行与残留均 0。60/64 拍跳转和回跳、仅轨道均通过。独立世界本机 RMCD 对照显示原工程每拍 4 分、运行谱新导入沿用设置每拍 12 分，编辑层 HOLD 补间格数不同。两者移除纯显示补间后均为 487 个节点，轨道、拍点（6 位小数）、类型完全相同。
- 210专项 · python -B -X utf8 game210.py hellolocalstress 1152 648，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 210专项 · hellolocalstress 使用同目录 5874554 字节 MP3 副本，120 BPM、12 分、粒子 3。Auto Play 143.777959 秒、4503/4503 判定、成绩 1 条、2932 次 GL 检查零异常，悬浮层未载入，模拟提示 Esc 取消通过。探针额外观测到 1 次检查后到分行结束前失效，无法证明该帧已显示。增补绘制提交前复查，需同版本重打包，禁止再次 bump。

- 210专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa.gradle qaProdJar firstPlaybackRegression captionLifecycleRegression textDisplayPlaybackRegression studioPlaybackRegression playTestRegression verifyMakerDistribution -PmakerWindows=true，BUILD SUCCESSFUL in 1m 8s，退出码 0。
- 210专项 · python -B -X utf8 game210.py srcinject 1152 648，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 210专项 · Yarn 1.21.11 的父类 render 先检查 displayRenderState 与 canRender，后再提交文字与背景。加入提交前复核后，srcinject 全新世界强制使快照在提取后过期 29 次，实际进入原版文字提交 2954 次，强制过期放行 0、自然过期放行 0、退出残留 0。原包完整首播复用 74 次，常规提取阶段拦截 181 次。单独的验证模组和测试存档均在本机隔离目录。
- 210专项 · python -B -X utf8 game210.py hellolocalstressfinal 1152 648，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 210专项 · hellolocalstressfinal 成品第二次本地 MP3 全曲结束 143.777959 秒，4503/4503 个判定、成绩 1 条、2954 个 GL 样本零异常，文字进入提交 2483 次、过期 0，提取时拦截 413 次。两次都未加载录屏悬浮层，模拟风险提示 Esc 返回有效。尚未验证实际载入 AQ_Record 时稳定性，未操作用户录屏软件，未启动独立 Paper 端。
- 210专项 · 部署核验通过。Rhythmc 3.0 上次启动加载 2.4.209，部署前按规则归档至 backups/releases，维护十份清单。2.4.210 构建与实例 mods 下的 Windows 成品均为 22,780,428 字节、元数据版本一致，SHA-256 43611c01eb693e5c457772832068f1831b444342b1e4798e4796713083fc51ef。旧包移除成功。仅新增回归任务到 check，未改变现有编辑界面布局。

- 211专项 · Bench211 base211，Java 25 只读 Hello 测试副本，退出码 0。
- 211专项 · Bench211 detail211，Java 25 只读 Hello 测试副本，退出码 0。
- 211专项 · 基准首轮 javac 参数文件编码错误。javac 使用 UTF-8、java 启动器使用 936。2.4.210 同一 4503 节点 MP3 导入谱模拟移动，在 144fps 有 2 个 LOOK 未命中、30fps 有 2 个 TAP 偏晚。
- 211专项 · gradlew.bat --offline --build-cache --console=plain autoAimRegression playTestRegression，BUILD SUCCESSFUL in 22s，退出码 0。
- 211专项 · Bench211 aim211，Java 25 只读 Hello 测试副本，退出码 0。
- 211专项 · 增量 javac / AutoAimRegression / Bench211 smooth211，退出码 1。
- 211专项 · 增量 javac / AutoAimRegression / Bench211 smooth211b，退出码 0。
- 211专项 · 增量 javac / AutoAimRegression / Bench211 smooth211c，退出码 0。
- 211专项 · gradlew.bat --offline --build-cache --console=plain compileJava，BUILD SUCCESSFUL in 10s，退出码 0。
- 211专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa211.gradle qaProdJar runClient -PqaRun=guide1 -PqaW=1280 -PqaH=720，BUILD SUCCESSFUL in 2m 42s，退出码 0。
- 211专项 · gradlew.bat --offline --build-cache --console=plain playbackGuideRegression autoAimRegression playTestRegression hudEventQueueRegression stageInteractionRegression，BUILD SUCCESSFUL in 39s，退出码 0。
- 211专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa211.gradle qaProdJar playbackGuideRegression hudEventQueueRegression stageInteractionRegression runClient -PqaRun=guide2 -PqaW=1280 -PqaH=720，BUILD SUCCESSFUL in 2m 57s，退出码 0。
- 211专项 · 544989f 基线；时间轴帮助 17c4508，右上 WebGUI 07899d9。对应官方 Charter V2 的 TrackBoundsRenderer 在 BEFORE_DEBUG_RENDER 中用 gizmo 绘制。首轮实机发现标签偏大且向右偏，核对 1.21.11 GizmoDrawerImpl.Division 字节码，空 adjustLeft 才按字宽居中。第二轮正式播放、轨道与特效编辑器 B 预览暂停、继续、X 提示、隐藏与清理通过。按轨道数降低填充并改善小预览字号。javac 隔离检查参数文件含 Windows 反斜线导致类路径失效，换相对路径通过。
- 211专项 · javac 编译 544989f 的 AutoAimPath 和 PlayTest 用于本机隔离基线对照，退出码 0。
- 211专项 · Bench211 线程 CPU 检查 base211，10 轮预热后 7 轮中位数，退出码 0。
- 211专项 · Bench211 线程 CPU 检查 j，10 轮预热后 7 轮中位数，退出码 0。
- 211专项 · Hello 固定移动路径，30/60/144 FPS，10 次预热后 7 次中位数。TAP 和 LOOK 均为 217+3419 CRIT，基线 30 FPS 有 2 TAP LATE，144 FPS 有 2 LOOK MISS。HOLD/DODGE 走位未接管。60 FPS 每帧分配 4937→1685 字节、线程 CPU 7.183→5.387 微秒（本机计时粒度有限），相邻帧转角变化均值 .008250→.005909 弧度。非全客户端性能。
- 211专项 · gradlew.bat --offline --build-cache --console=plain bumpPatchVersion verifyMakerDistribution deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression，BUILD SUCCESSFUL in 8m 16s，退出码 0。
- 211专项 · 完整回归 83 项，无跳过。目录 313 项不变，verify211.py 核对 Windows 版结构、CRC、元数据、18 个内置依赖、3 个轨道模板与 4 个区域文件，隔离测试探针未入包。
- 211专项 · python -B -X utf8 game211.py guidefinal211 1280 720，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 3。
- 211专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa211.gradle qaProdJar，BUILD SUCCESSFUL in 11s，退出码 0。
- 211专项 · guidefinal211 隔离测试在后台世界落后 247 tick 时按固定客户端时刻发 X，尚未出现首个服务端播放样本，触发 not opened，游戏正常关服。改测试工具等待服务端实际开始及预览就绪，产品代码不变。
- 211专项 · python -B -X utf8 game211.py guide211b 1280 720，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 211专项 · guide211b 成品实机通过。正式播放、跳播、停止清理、轨道及特效编辑器 B 预览暂停/继续、X 切换与快捷键保护通过，1280×720 截图可见右上 WebGUI 独立弹窗、远端框、同轨合并和位移分离。未修改常驻信息卡。
- 211专项 · python -B -X utf8 game211.py hellolocal211 1280 720，使用 Java 21.0.3 与 PCL 实例库、16 个附加模组和隔离探针，退出码 0。
- 211专项 · hellolocal211 成品隔离实机 PASS，143.78 秒 4503 次判定，成绩写入 1 次，GLerr=0，2657 次提交无过期绘制。TAP 206 CRIT、10 LATE、1 MISS，LOOK 3360 CRIT、59 MISS。固定帧率测试结果不能替代实机精准度，实际漏判原因仍需跟踪。
- 211专项 · deploy211.ps1 部署核验通过，PCL Rhythmc 3.0/mods/rhythmc-maker-2.4.211.jar 与构建产物 SHA-256 均为 11ab190221dcbec68062634954454b47db390730d216b0a20c518ad077eefff2。已轮转 10 份备份。此时尚未提交推送。

- 212专项 · gradlew.bat --offline --build-cache --console=plain compileJava BUILD FAILED in 17s，退出码 1。
- 212专项 · 66b7c57 基线，播放/设置/谱面菜单最后调整 17c4508、轨道 e9d4700、特效 bf25691。默认 java.exe 指向无效 Oracle 旧路径，Gradle 使用 epsilon 25.0.1 --release 21，客户端 delta 21.0.3。首次编译发现 imgui-java 1.86.1 需通过 calcTextSize(ImVec2,String) 传出宽度，已改。受管目录 313 项不变。
- 212专项 · gradlew.bat --offline --build-cache --console=plain compileJava BUILD SUCCESSFUL in 40s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain compileJava BUILD SUCCESSFUL in 39s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain compileJava BUILD SUCCESSFUL in 17s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain compileJava BUILD SUCCESSFUL in 9s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain compileJava BUILD SUCCESSFUL in 9s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar BUILD SUCCESSFUL in 30s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 workA 1440×810 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle bench212 BUILD SUCCESSFUL in 13s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain workspaceRegression playbackGuideRegression BUILD FAILED in 15s，退出码 1。
- 212专项 · gradlew.bat --offline --build-cache --console=plain workspaceRegression playbackGuideRegression BUILD SUCCESSFUL in 18s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar workspaceRegression playbackGuideRegression BUILD SUCCESSFUL in 39s，退出码 0。
- 212专项 · 首次基准 Gradle 通过，外层读日志命令的 exit 缺少分隔符，已改用换行并重新读取原日志。首次新增用例缺少零拍 BPM，原 ChartTiming 依首个变速点向前推算。补齐测试零拍后，专项检查 42 项通过，加入全谱吸附保护后 44 项通过。workA 验证正式播放循环三次、两个 B 预览、固定快照、恢复为副本和原位恢复。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 trialB 1280×720 candidate，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 hellolocal212a 1440×810 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar --continue noteEditingRegression regionBatchRegression regionGenerationRegression sceneWorkspaceRegression trackEditingRegression trackTempoRegression playTestRegression autoAimRegression sharedSettingsRegression scoreFingerprintRegression projectIntegrityRegression playbackGuideRegression firstPlaybackRegression audioPlaybackSyncRegression compoundOperationsRegression editorTimelineControlsRegression uiReadabilityRegression settingsHelpRegression studioPlaybackRegression rmcdRegression workspaceRegression BUILD SUCCESSFUL in 1m 55s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle bench212 BUILD SUCCESSFUL in 24s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 workC 1440×810 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar bench212 autoAimRegression workspaceRegression BUILD SUCCESSFUL in 39s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 workD 1440×810 candidate，退出码 -1073740791。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar bench212 autoAimRegression workspaceRegression BUILD SUCCESSFUL in 49s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 hellolocal212b 1440×810 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar workspaceRegression autoAimRegression audioPlaybackSyncRegression --continue BUILD SUCCESSFUL in 39s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 moreE 1280×720 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar workspaceRegression autoAimRegression audioPlaybackSyncRegression editorTimelineControlsRegression --continue BUILD SUCCESSFUL in 42s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 moreF 1280×720 candidate，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 hellolocal212c 1440×810 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -Pcandidate212 -PmakerWindows=true qaProdJar remapJar workspaceRegression autoAimRegression audioPlaybackSyncRegression playTestRegression settingsHelpRegression --continue BUILD SUCCESSFUL in 56s，退出码 0。
- 212专项 · 66b7c57 之后的五阶段实施。基线播放、谱面菜单和设置 17c4508，轨道 e9d4700，特效 bf25691。初始七项本机修改独立保护。工作区历史、音频、预览和检查等受控改动同时新增 workspaceRegression、注册 check。
- 212专项 · 隔离客户端 workA、trialB 验证循环、书签、恢复、去重和两轮区间成绩。workC 确认经典轨道墙遮挡，改为分内侧与俯视面绘制。workD 完成断言后在退出时返回 0xc0000409，未找到同时段崩溃报告，根因未定。改为客户端退出时关闭音频输出，moreE、moreF 已正常退出。
- 212专项 · Hello 近判定面跑分暴露密集跳转和卡帧。按跳转距离调整速度上限，在两帧之间按真实眼位插值采样，身体判定仍用玩家当前位置。离线 30/60/144 FPS 近场 TAP 217、LOOK 3419 全 CRIT，新增长卡顿及十万音符回归。moreF 720p 验证各次滚动、轨道和编辑器预览循环独立跨过两次边界、0.35s 间隔、BPM 和特效 1.0 波形。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 hellolocal212d 1440×810 candidate，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 28s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 8s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain bumpPatchVersion verifyMakerDistribution deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression BUILD FAILED in 6m 20s，退出码 1。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 11s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 10s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 9s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 10s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle jitter212 BUILD SUCCESSFUL in 13s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain regionEditorRegression workspaceRegression autoAimRegression regionBatchRegression regionGenerationRegression --continue BUILD SUCCESSFUL in 30s，退出码 0。
- 212专项 · gradlew.bat --offline --build-cache --console=plain regionEditorRegression workspaceRegression regionGenerationRegression regionBatchRegression autoAimRegression playTestRegression --continue BUILD SUCCESSFUL in 20s，退出码 0。
- 212专项 · 首轮发布在 RegionEditorRegression 第 73 行失败，回退为 2.4.211，未部署。修复未明版本变化后仍可重做的问题，仅确认过的元数据变更延续历史；原有测试未动。补测 90 组不规则帧间隔，在近判定面按转角和真实时距缩短分离和弦转向，TAP 和 LOOK 均无漏判。最初独立计时脚本未过滤起始拍之前的音符，已按指定起点并预留预瞄时间更正。
- 212专项 · gradlew.bat --offline --build-cache --console=plain bumpPatchVersion verifyMakerDistribution deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression --continue BUILD SUCCESSFUL in 10m 46s，退出码 0。
- 212专项 · 2.4.211 → 2.4.212 只 bump 一次。Windows 发布 84 个回归任务，JDK 25.0.1 构建，verify212 核验 JAR CRC、版本、模板、关键类及内嵌依赖。SHA-256 C6BA2CEB6588B43B1D94E2249300258FDCAB074A09C38FD277D9682CA253709B，受管目录前后均为 313。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 workfinal212 1440×810 ，退出码 0，功能断言 True。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 hellolocalfinal212 1440×810 ，退出码 0，功能断言 True。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 trialfinal212 1280×720 ，退出码 0，功能断言 True。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 morefinal212 1280×720 ，退出码 0，功能断言 True。
- 212专项 · 2.4.212 成品，4 轮 Java 21.0.3 隔离 Minecraft 1.21.11，全模组 16 项加 Maker 和独立探针。workfinal212 正式循环 3 圈、X 与 Alt+X、B 双预览、书签、固定快照、复制和原位恢复通过。hellolocalfinal212 用本地 MP3 跑完 4503 判定，TAP 217、LOOK 3419 全 CRIT，仅 1 条成绩，GL 错误 0。trialfinal212 去重 555 → 撤销 556 → 重做 555，区间 5 个音符、连续 2 轮 100%，未覆盖个人最佳。morefinal212 在 720p 验证短按 Tab、书签、Ctrl+S、滚动和轨道各两次带 0.35 秒间隔的循环、BPM、特效 1.0 预览循环两次，四轮均存档退出 0。
- 212专项 · 部署核验：deploy212.ps1 对 Rhythmc 3.0 实例 mods 安装 2.4.212，旧版 2.4.211 移入 backups/releases 的版本备份，轮换后 10 个 SHA-256 全部复核。实例只有 1 个 Maker，文件名、fabric.mod.json、gradle.properties 及构建和部署哈希一致 C6BA2CEB6588B43B1D94E2249300258FDCAB074A09C38FD277D9682CA253709B。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -PmakerWindows=true qaProdJar BUILD SUCCESSFUL in 17s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 history212a 1440×810 deployed，退出码 3，功能断言 False。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -PmakerWindows=true qaProdJar BUILD SUCCESSFUL in 5s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 history212b 1440×810 deployed，退出码 3，功能断言 False。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -PmakerWindows=true qaProdJar BUILD SUCCESSFUL in 14s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 history212c 1440×810 deployed，退出码 3，功能断言 False。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -PmakerWindows=true qaProdJar BUILD SUCCESSFUL in 11s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 history212d 1440×810 deployed，退出码 0，功能断言 True。
- 212专项 · gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -PmakerWindows=true qaProdJar BUILD SUCCESSFUL in 13s，退出码 0。
- 212专项 · 隔离 Minecraft 1.21.11 全模组环境 savecross212e 1440×810 deployed，退出码 3，功能断言 False。
- 212专项 · history212a/b 测试入口用具体 Screen 子类，独立探针重映射失败。改为 Screen 入口后，history212c 发现二代测试谱的 1.0 草稿为空。history212d 用编辑器新建 TITLE，实际删除和 Ctrl+Z/Y 通过（2.0 有 82 组、1.0 从 0 新建 1 条）。轨道和 BPM 按键互不串栈，未保存的特效草稿未改变 2034 条原事件，Tab 长按与松开通过。savecross212e 在安装包复现特效保存递增全谱修订，操作历史有 1 条但撤销失效。测试用隔离世界。
- 212专项 · 同版 gradlew.bat --offline --build-cache --console=plain compileJava workspaceRegression regionEditorRegression noteEditingRegression trackEditingRegression trackTempoRegression trackWorkspaceRegression -PmakerWindows=true BUILD FAILED in 35s，退出码 1。
- 212专项 · historyTarget1 的 NoteSliderDrag 增加初始音符组后，世界投影仍调用三参构造。改为按世界、谱面与音符 ID 比较拖动状态。
- 212专项 · 同版 gradlew.bat --offline --build-cache --console=plain compileJava workspaceRegression regionEditorRegression noteEditingRegression trackEditingRegression trackTempoRegression trackWorkspaceRegression -PmakerWindows=true BUILD SUCCESSFUL in 1m 19s，退出码 0。
- 212专项 · 同版 gradlew.bat --offline --build-cache --console=plain -I .local-workspace/tmp/qa210/qa212.gradle -PmakerWindows=true qaProdJar BUILD SUCCESSFUL in 55s，退出码 0。
- 212专项 · historyTarget2 的 6 个定向回归通过，新增用例计入 WorkspaceRegression 59 项。Windows remapJar 未完成时 28913849 字节的中间结果仍含其他系统的原生库，提前校验失败。等 remapJar 结束后以 verify212.py 再次确认版本、CRC、模板、依赖、Windows Zstd 及测试隔离，成品 22957678 字节、SHA-256 641DA307DDDED55B3235821DA63E682C03D3B12B74E73D21903C384B063EB536。
- 212专项 · 同版修正实机 1.21.11 + Java 21.0.3 + 16 个附加模组 savecrossdeep212g 1440×810 build/libs，退出码 0，断言 True。
- 212专项 · 同版修正实机 1.21.11 + Java 21.0.3 + 16 个附加模组 history212g 1440×810 build/libs，退出码 0，断言 True。
- 212专项 · 同版修正实机 1.21.11 + Java 21.0.3 + 16 个附加模组 work212g 1440×810 build/libs，退出码 0，断言 True。
- 212专项 · savecrossdeep212g、history212g、work212g 在修正包通过。去重后保存 TITLE 和轨道名称，音符 555 → 556 → 555，特效维持 2035，轨道名保留。入场拖动 4 次更新合成 1 条记录，未变化的单击不增加记录，延迟撤销到 0 后重做到 0.5。校验两代特效、BPM 和轨道操作分离，以及循环、书签、轨道波形和版本恢复。
- 212专项 · 同版 gradlew.bat --offline --build-cache --console=plain verifyMakerDistribution check -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression --continue BUILD SUCCESSFUL in 18m 33s，退出码 0。
- 212专项 · 修正后的 check 与 verifyMakerDistribution 通过，84 个回归任务与首轮发布任务逐名一致，工作区检查 59 项，受管目录 313。核对 work212g 的显示设置默认收起、展开参数及 Alt+X 和 X 的独立反馈截图。
- 212专项 · 部署核验：同版本更新 2.4.212，原 2.4.211 的发布备份保留，清单 10 项逐一通过。F 盘同卷原子替换 Rhythmc 3.0 实例 mods 内本轮初包，未再轮换历史版本。仅 1 份 Maker。verify212.py 校验 CRC、产物与安装版本、文件名和 SHA-256 全部一致，最终 641DA307DDDED55B3235821DA63E682C03D3B12B74E73D21903C384B063EB536。
- 212专项 · 同版 gradlew.bat --offline --build-cache --console=plain remapSourcesJar -PmakerWindows=true BUILD SUCCESSFUL in 2m 55s，退出码 0。
- 212专项 · remapSourcesJar 同步更新附带源码归档，校验 ZIP 与两处历史修正均已进入。无重复 bump。
- 212专项 · 同版修正实机 1.21.11 + Java 21.0.3 + 16 个附加模组 savecrossdeep212h 1440×810 deployed，退出码 0，断言 True。
- 212专项 · 同版最终交付检查：以 66b7c57 为基线，保留已有 7 项修改。修正只在确认不改音符和时基时推进历史，手工音符编辑入栈，连续拖动按一次提交。安装后的 savecrossdeep212h 再次通过撤销与重做并正常退出。构建脚本只增加回归入口，gradle.properties 由本轮首次发布递增，Java 源码用于五阶段功能，未修改现有回归、元数据或资源。

- 213帮助 · gradlew.bat --offline --build-cache --console=plain settingsHelpRegression workshopHelpRegression editorTimelineControlsRegression uiReadabilityRegression -PmakerWindows=true BUILD SUCCESSFUL in 51s，退出码 0。
- 213帮助 · gradlew.bat --offline --build-cache --console=plain bumpPatchVersion verifyMakerDistribution deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression --continue BUILD SUCCESSFUL in 8m 52s，退出码 0。
- 213帮助 · gradlew.bat --offline --build-cache --console=plain settingsHelpRegression editorTimelineControlsRegression uiReadabilityRegression regionEditorRegression -PmakerWindows=true verifyMakerDistribution remapSourcesJar -I .local-workspace/tmp/qa210/qa212.gradle qaProdJar BUILD SUCCESSFUL in 1m 24s，退出码 0。
- 213帮助 · 隔离实机 help213a 1280×720 ，退出码 0，断言 True。
- 213帮助 · 基线 cb0aac0，区域编辑器 3edf168。核对实际按键处理，补充设置、四种时间轴、区域、播放、波形、书签与历史帮助。仅改提示，不改绑定或操作。部署构建 2.4.212 → 2.4.213 单次 bump，84 个回归任务通过，补充区域提示后同版重跑 4 项定向回归。受管目录 313 不变。help213a 使用隔离存档及 16 个附加模组，设置、播放、轨道、BPM 与两代特效的实机截图通过，F1 与 Esc 关闭帮助后编辑器保留，6 帧 GL 错误均 0。原包已备份，10 份清单全通过。PCL Rhythmc 3.0 实例 mods 仅一份 Maker，文件名、版本、CRC、构建与安装 SHA-256 一致 26C1FB4600D37B371326059EB1CB7287708A8A5F971F35E1E4EC8EE036B1D38A。
- 214界面 · 基线 e6540d9。系统 java 指向失效 JRE，改用 java-runtime-epsilon JDK 25.0.1。compileJava workspaceRegression settingsHelpRegression editorTimelineControlsRegression uiReadabilityRegression --offline --build-cache --continue 50s 通过。
- 214界面 · 隔离 qaProdJar remapJar -Pcandidate212=true -PmakerWindows=true 成功 1m03s，未增加版本。
- 214界面 · ui214a 隔离游戏 1280×720，16 附加模组，9 帧 GL=0，L/Shift+L 放行及检查报告断言 PASS，退出 0。截图发现亮波形遮挡刻度、部分设置间距紧。
- 214界面 · bumpPatchVersion verifyMakerDistribution deploy -PmakerWindows=true audioFormatSupportRegression playbackHotbarRegression --continue 构建 2.4.213 → 2.4.214，11m43s 成功。初产物含多平台 Zstd，使用独立带引号的 Gradle 属性按同版重新打包 Windows 产物，不重复 bump。
- 214界面 · 84 个独立回归任务通过，带引号的 -PmakerWindows=true 同版 verifyMakerDistribution remapSourcesJar qaProdJar 24s 通过。进行 M 新要求前先核实已构建版本。
- 214界面 · M 绑定及帮助更新后 workspaceRegression playTestRegression settingsHelpRegression editorTimelineControlsRegression uiReadabilityRegression verifyMakerDistribution remapSourcesJar qaProdJar 成功 2m02s。
- 214界面 · 特效 M / Shift+M、WebGUI 停更恢复及 Ctrl+F8 修改后，hudEventQueueRegression trackHudFeedbackRegression settingsHelpRegression editorTimelineControlsRegression uiReadabilityRegression verifyMakerDistribution remapSourcesJar qaProdJar 通过。
- 214界面 · ui214b 隔离存档退出 0，11 帧 GL=0，分拍 1 至 32、计分资格、旧书签转换、M 与 Ctrl+M、特效 2.0 M 与 Shift+M、区间播放停止通过。WebGUI 2.7.1 纹理就绪不保证新帧，原先手动重建被提前返回。模拟通知超时后备用提示与重建通过，原始触发顺序未复现。目录 313 一致。2.4.214 SHA-256 C1357AA19365F8F68C95F6C2295B6F720FD3453F33FE5C9E9D9CE6E6E9AD44F2。已备份 213，10 份校验通过。Rhythmc 3.0 mods 占用，pending replace F:\b晴天小雨awa\project\Rhythmc maker\tools\deployment\replace-2.4.214-20270102-215031.ps1 / .json / .log，PID 14276，上限两小时。
- 215界面 · b3f851e 基线，已核对实例 214 哈希。JDK 25 gradlew -PmakerWindows=true compileJava settingsHelpRegression uiReadabilityRegression editorTimelineControlsRegression workspaceRegression --offline --build-cache 通过，1m09s。
- 215界面 · 临时 qa215.gradle qaProdJar remapJar -Pcandidate212=true 通过，59s。仅在隔离游戏进程注入界面探针。
- 215界面 · 隔离 MC 1.21.11 加载 16 个额外模组，1280×720 和 640×480 各 11 帧 GL=0，ui215a/b PASS。限制新设置窗口默认大小、弹窗期间停止轮波形捕获、窄窗轮盘改左标签后 compileJava settingsHelpRegression uiReadabilityRegression 通过 34s。
- 215界面 · 发布构建首次 chartMenuExportRegression 报 export not in the chart menu navigation。PAGE_LABELS 由页面 ID 索引，调序需要另建显示数组 NAV_LABELS。恢复 ID 索引，侧栏和下拉共用 NAV_ORDER，保留导出末位。回归不改。
- 215界面 · gradlew bumpPatchVersion verifyMakerDistribution deploy audioFormatSupportRegression playbackHotbarRegression --continue 递增 214 至 215，10m28s 失败，84 个不同回归中仅上述导出导航失败，未部署。改为同版重打包和受影响回归。
- 215界面 · 同版 compileJava qaProdJar chartMenuExportRegression workspaceRegression settingsHelpRegression uiReadabilityRegression verifyMakerDistribution remapSourcesJar assemble 1m18s 通过，未重复递增。
- 215界面 · 追加双时间轴书签。compileJava editorTimelineControlsRegression workspaceRegression settingsHelpRegression 通过 34s。215 先前包尚未安装，已备份 214 且实例占用，合并为一次同版交付。
- 215界面 · 书签合并包 qaProdJar verifyMakerDistribution remapSourcesJar assemble chartMenuExportRegression editorTimelineControlsRegression workspaceRegression settingsHelpRegression uiReadabilityRegression 通过 1m17s，内嵌依赖 18。
- 215界面 · ui215d 两代特效与轨道书签 9 帧 GL=0，M、8px 吸附、复合偏移、禁用吸附、弹窗取消 PASS。追加 Alt+S 和 HUD 恢复后 compileJava hudEventQueueRegression trackHudFeedbackRegression settingsHelpRegression editorTimelineControlsRegression trackWorkspaceRegression trackTempoRegression effectEditorPresentationRegression pictureRegression 通过 51s。
- 215界面 · 最终 HUD 版本 qaProdJar verifyMakerDistribution remapSourcesJar assemble chartMenuExportRegression editorTimelineControlsRegression workspaceRegression settingsHelpRegression uiReadabilityRegression hudEventQueueRegression trackHudFeedbackRegression 通过 2m02s。
- 215界面 · ui215e 跨帧注入停更第三次计数不符，改用同帧调用 ready 并分别记录两个浏览器。qaProdJar 通过 15s，仅更新临时探针。
- 215界面 · ui215f 初次注入时页面未就绪，计数为零。改为等待 loaded 和纹理后注入，qaProdJar 退出 0。
- 216预设 · 开工复核 215，旧标记 failed，实例日志加载 2.4.215 且 verify215.py 与构建哈希 31B3742838CD1B00082DDB03401F167D889B2EE056287C564651E2F0CF040C33 一致。上轮修改逐项独立归档。
- 216预设 · gradlew compileJava autoAimRegression playTestRegression regionGenerationRegression personalizationRegression settingsHelpRegression regionPlacementRulesRegression --continue BUILD SUCCESSFUL in 54s
- 216预设 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/stress216.gradle holdStress --offline --build-cache BUILD SUCCESSFUL in 8s 退出 0
- 216预设 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/qa216.gradle qaProdJar remapJar -Pcandidate212=true --offline --build-cache BUILD SUCCESSFUL in 40s 退出 0
- 216预设 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/qa216.gradle qaProdJar remapJar -Pcandidate212=true --offline --build-cache BUILD SUCCESSFUL in 12s 退出 0
- 216预设 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/qa216.gradle qaProdJar remapJar -Pcandidate212=true autoAimRegression playTestRegression --offline --build-cache BUILD SUCCESSFUL in 37s 退出 0
- 216预设 · ui216a/b 发现交替 HOLD 在音频游标跨过数拍时晚于 220ms，ui216c 隔离导入超时。改按时间顺序经玩家实际碰撞位移返回值检查跨帧 HOLD。统计行下方独立绘制提示。
- 216预设 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/qa216.gradle qaProdJar remapJar -Pcandidate212=true -I .local-workspace/tmp/qa210/stress216.gradle holdStress autoAimRegression playTestRegression --offline --build-cache BUILD SUCCESSFUL in 37s 退出 0
- 216预设 · ui216d 隔离世界自动移动与站位、科技内置外观、双点选择状态验证通过。
- 216预设 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/stress216.gradle bumpPatchVersion verifyMakerDistribution deploy holdStress audioFormatSupportRegression playbackHotbarRegression --continue --offline --build-cache BUILD SUCCESSFUL in 6m 48s 退出 0
- 216预设 · Rhythmc 3.0 mods 备份 215 后校验，verified，SHA256 6cedc5d4011c77c9879ddc155170c77ec32b1fc1b57f16cdb0581c9eaf521829。目录集合无变化。
- 217 压测 · gradlew -PmakerWindows=true editorStressRegression --offline --build-cache BUILD FAILED in 17s 退出 1
- 217 压测 · 初测 1 和 4096 批量操作丢失分拍、重做，10 万旧位置仍命中。索引计数损坏后再次保存覆盖正常恢复代。补测缺主索引刷新。
- 217 压测 · gradlew -PmakerWindows=true editorStressRegression --offline --build-cache BUILD FAILED in 8s 退出 1
- 217 压测 · gradlew -PmakerWindows=true editorStressRegression noteEditingPerformanceRegression regionBatchRegression regionScaleRegression projectIntegrityRegression rmcdRegression workspaceRegression --continue --offline --build-cache BUILD SUCCESSFUL in 45s 退出 0
- 217 压测 · 第二次复现缺主索引时刷新 NoSuchFileException。修正后分轨旧坐标残留 0/100000，4096 音符 40 轮撤销/重做、双故障恢复和刷新通过。10 万音符快照/保存/加载 15.1/833.2/704.8 ms。
- 217 压测 · gradlew -PmakerWindows=true editorStressRegression --offline --build-cache BUILD SUCCESSFUL in 11s 退出 0
- 217 压测 · gradlew -PmakerWindows=true -I .local-workspace/tmp/qa210/stress216.gradle bumpPatchVersion verifyMakerDistribution deploy holdStress audioFormatSupportRegression playbackHotbarRegression --continue --offline --build-cache BUILD SUCCESSFUL in 6m 51s 退出 0
- 217 压测 · 基线 c40f783 / 2.4.216 → 2.4.217。旧位置按轨道和 ID 解除，保留同格其他音符。属性修改保留分拍和源坐标，等值操作不丢重做。备份轮换校验 RMCD 编号和计数，主索引缺失时刷新读取上一代时间戳。新增 editorStressRegression 挂入 check，双向各百万次变速换算与 100 轮重复写入通过。85 个 Regression 任务和 holdStress 通过，313 个目录无变化。上次启动日志为 215，早于 216 安装，无运行中的 javaw。verify217.py、deploy217.ps1 备份 216 后部署至 Rhythmc 3.0 mods，元数据与 SHA256 C1FFD59588B14ADCB8D86E595E79D6CD271106224F9BAE0431B1C1C379147EF9 一致。未启动游戏实测。
