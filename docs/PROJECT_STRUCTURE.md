# RhythMC Maker 目录与代码索引

本文是主工程维护目录的职责索引。以仓库根目录为相对路径起点。构建参数和版本以 Gradle 配置为准。

## 按任务定位

| 任务 | 首选入口 | 下一步 |
|---|---|---|
| 启动、检查或打包 | [根目录命令表](../README.md#从这里开始) | [Gradle 任务](../build.gradle) · [包版本](../gradle.properties) |
| 查启动逻辑 | [Fabric 元数据](../src/main/resources/fabric.mod.json) | [通用入口](../src/main/java/cn/qingtianxiaoyu/rhythmcmaker/RhythmcMaker.java) · [客户端入口](../src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/RhythmcMakerClient.java) |
| 找代码和测试 | [Java 包职责](#主-java-源码包) · [测试目录](#测试目录) | [逐目录路径清单](#逐目录路径清单) |
| 找游戏内资源 | [资源与运行路径](#资源目录与运行路径) | [资源根](../src/main/resources/) · [WebGUI 侧栏](../src/main/resources/assets/rhythmc_maker/textures/gui/sidebar.html) |
| 查资料、脚本和上游实现 | [工具索引](../tools/README.md) · [参考工程](../examples/README.md) | [工程规则](../AGENTS.md) |
| 查本机副本或历史资料 | [迁移检查表](PROJECT_MIGRATION.md) · [本机目录](#根目录目录表) | `git worktree list` · `.ai_generated_util_file/README.md` |

## 项目边界

- 主工程：Fabric mod，源码包 `cn.qingtianxiaoyu.rhythmcmaker`。
- Mod ID 和资源命名空间固定为 `rhythmc_maker`；Java 包重构不改变注册 ID、资源 ID、存档格式、网络协议或资源加载路径。
- 主工程源集为 `src/main/java`、`src/main/resources`、`src/test/java`。官方参考项目 `examples/RhythMC-Charter-V2` 不加入主工程源集或 JAR。
- `AGENTS.md` 是仓库执行规则；历史摘要位于 `joint_maker/`，本机状态见 `.ai_generated_util_file/README.md`。主目录 `main` 跟踪 `origin/main`，是唯一开发、构建和发布入口。本机路径和归档清单见 `.local-workspace/README.md`（可选）。

## 根目录目录表

Git 只跟踪工程文件。下表同时列出可选的本机资料目录和工具运行时生成的目录，新签出时无需手动补建。`deploy-tools/` 仅为历史兼容路径，部署工具统一从 [tools/deployment/](../tools/deployment/README.md) 进入。

| 路径 | 职责与所有权 | 构建/运行规则 |
|---|---|---|
| `README.md` | 项目入口、启动方式和文档索引 | 不作为源码输入 |
| `AGENTS.md` | Agent 常驻规则入口与专项规则路由 | 专项规则按任务触发读取 |
| `.agents/`、`.agents/skills/` | 工程级 Agent 配置与技能目录 | 不进入模组 |
| `.agents/skills/rhythmc-chart/` | RhythMC 3.0 谱面生成技能。稀疏签出时可不在本机加载 | 仅在用户明确要求生成 RhythMC 谱面时调用 |
| `.agents/skills/rhythmc-chart/agents/` | 显式调用策略 | 关闭隐式启用 |
| `.agents/skills/rhythmc-chart/references/` | 文件、音符、轨道、特效、场景与验证规则 | 按任务读取 |
| `rhythmc-skill-workspace/` | 可选的本机制谱技能制作目录 | 制作稿仅本机保存，不随模组发布 |
| `docs/PROJECT_MIGRATION.md` | 根目录迁移步骤与验证方法 | 迁移前后检查 |
| `build.gradle` | Fabric Loom、依赖、归档和回归任务 | Gradle 权威配置 |
| `settings.gradle` | Gradle 工程身份与插件仓库 | Gradle 权威配置 |
| `gradle.properties` | Minecraft、映射、Loader、Java 目标和版本属性 | Gradle 权威配置 |
| `gradlew`、`gradlew.bat` | 跨平台 Gradle Wrapper 启动器 | 使用 `gradle/wrapper/` 固定版本 |
| `gradle/wrapper/` | Wrapper JAR 与版本分发配置 | 构建基础设施 |
| `src/` | 主源码、资源和回归检查 | 主代码/资源参与构建；测试不进入运行 JAR |
| `libs/` | 本地依赖与历史依赖文件 | 实际加载范围由 Gradle 声明决定。保留来源和许可，不能按相似文件名删包 |
| `docs/` | 主工程目录、架构、开发和测试说明 | 不打包 |
| `examples/` | 隔离的官方制谱器参考工程 | 不进入主工程 source set 或产物 |
| `tools/` | 正式可复用的工程维护工具，入口见 `tools/README.md` | 手工/CI 工具，不进入 mod |
| `.github/workflows/` | 主工程 CI 工作流 | CI 配置 |
| `joint_maker/` | 按时间记录的规划、会话和发布历史 | 保留原文；Agent 规则依赖此路径 |
| `.ai_generated_util_file/` | 本机任务状态、旧签出的运行资料、部署历史和归档工具 | 历史脚本仅审计。不得从留存的测试资料执行发布 |
| `.local-workspace/` | 本机研究、转换、日志、设计稿、调试归档、浏览器测试状态和临时工作资料；入口见其 README | 不作为源码或运行时资源；不得存放凭据/发布备份 |
| `backups/releases/` | 工程内唯一允许的发布/回滚 JAR 备份位置 | 最多最近 10 个；SHA-256 登记于清单，不提交 |
| `tools/deployment/` | 当前可运行的部署辅助工具 | 唯一正式部署工具目录；凭据置于工程外 |
| `.local-workspace/deployment/` | 本机部署状态、回执和日志；也可按需在 `.local-workspace/logs/` 下生成名为 deployment 的日志子目录 | 不保存凭据；不作为工具入口 |
| `.ai_generated_util_file/deployment/history/` | 旧部署脚本、标记和日志 | 审计归档，不作为当前部署入口 |
| `.ai_generated_util_file/archive/` | 旧一次性工具、诊断、验证和源码快照 | 保留历史内容；不作为活跃工具入口 |
| `logs/` | 运行工具可能在根目录生成的日志目录 | 本机诊断资料统一放在 `.local-workspace/logs/`。兼容路径见下文 |
| `build/` | Gradle 和 Loom 的构建输出 | 发布产物取自 `build/libs/`。运行资料和回滚包另行保管 |
| `.gradle/` | Gradle 本地缓存 | Gradle 管理；不手工整理 |
| `run/` | Fabric Loom 开发实例、世界、配置和日志 | 运行数据；不可当作源码清理 |
| `.git/` | Git 对象、索引、引用和本地配置 | Git 管理；不手工迁移或重排 |
| 工程外的部署配置 | 仅供本机受控部署使用 | 凭据不得进入源码、归档、日志或提交 |

本机资料归类见 `.local-workspace/README.md` 和[本机工作资料清单](#测试文档工具与本机工作资料目录)。浏览器测试配置可重建，但清理前须排除用户资料。Gradle 分发缓存不决定项目使用的 Gradle 版本，版本以 [Wrapper 配置](../gradle/wrapper/gradle-wrapper.properties) 为准。

## 主 Java 源码包

| 包路径 | 职责 |
|---|---|
| `cn.qingtianxiaoyu.rhythmcmaker` | Fabric 主入口、模组级协调和世界/维度接入 |
| `.chart` | 与包级内部实现紧密耦合的谱面清单、时间缓存、存储、导出和评分入口。保留在同一包是为了维持包级访问和避免公开内部实现 |
| `.chart.editing` | 音符/轨道编辑规则、Hold 组算法、编辑快照、目标索引与轨道布局算法 |
| `.chart.playback` | 播放坐标、距离、轨道事件通道及时间淡入淡出计算 |
| `.client` | Fabric 客户端入口、Screen 与客户端交互。当前多个 Screen 共享 package-private 辅助逻辑，因此暂留同一包；只有定义清晰公开接口后才适合继续拆分 |
| `.client.camera` | 编辑器相机状态和偏好 |
| `.client.playback` | PCM/Java Sound/OpenAL 输出、播放会话、时钟、同步和显示状态 |
| `.client.render`、`.client.render.font` | 客户端绘制、ImGui 视图和字体渲染适配 |
| `.common.chart` | 与客户端 Screen 分离的谱面格式兼容代码 |
| `.common.effect` | 特效数据模型、类型注册、值和 JSON 编解码 |
| `.common.effect.animation` | 特效关键帧、曲线、插值与动画求值 |
| `.common.effect.editor` | 特效片段、关键帧、文字动画、布局与播放事件编译 |
| `.common.effect.parameter` | 特效参数类型、定义、校验与迁移 |
| `.common.importing` | 导入流程的选择、进度和创建状态 |
| `.common.note` | 拍点、音符编辑模型、变换、几何与 Hold 组领域数据 |
| `.common.scene` | 场景清单、场景包、结构和舞台坐标模型 |
| `.common.text`、`.common.ui` | 可复用文本格式化与 UI 尺寸值对象 |
| `.config` | 模组配置的载入与默认值 |
| `.mixin.client` | 客户端 Minecraft 生命周期、输入、相机和渲染 Mixin |
| `.scene` | 场景编辑数据持久化入口 |
| `.client.input` | 客户端输入路由及按键处理 |

### 包拆分约束

- `chart` 根包保留共享 package-private 状态/方法的类；`chart.editing` 与 `chart.playback` 只承载已通过编译验证、使用显式类型引用的算法组。
- `client` 当前保持为一个协作包，避免把仅对包内可见的 Screen 辅助方法扩成公共接口。以后拆分应先设定小而稳定的接口，再移动 Screen 类。
- 不为“目录对称”增加空包、空类、转发类或额外 Gradle 子工程。

## 资源目录与运行路径

| 路径 | 职责/注意事项 |
|---|---|
| `src/main/resources/fabric.mod.json` | 唯一 Fabric mod 元数据、作者、入口和依赖声明 |
| [通用 Mixin](../src/main/resources/rhythmc_maker.mixins.json) | 通用混入声明，文件名与 Fabric 元数据保持一致 |
| [客户端 Mixin](../src/main/resources/rhythmc_maker.client.mixins.json) | 客户端混入声明 |
| `assets/rhythmc_maker/` | 本模组图标、字体、物品定义、语言文本和 GUI 贴图 |
| `assets/rhythmc_maker/font/` | 编辑器字体 |
| `assets/rhythmc_maker/items/` | 模组物品定义 JSON |
| `assets/rhythmc_maker/lang/` | 翻译文本 |
| `assets/rhythmc_maker/textures/gui/` | GUI 和 HUD 贴图及动画元数据 |
| `assets/minecraft/font/` | 有意覆盖/扩展原版字体；资源命名空间不能随 Java 包名改变 |
| `data/minecraft/tags/worldgen/world_preset/` | 原版世界预设标签覆盖/扩展 |
| `data/rhythmc_maker/dimension/`、`dimension_type/`、`worldgen/world_preset/` | 模组维度与世界预设定义 |
| `rhythmc_maker/templates/track/` | 轨道结构 NBT |
| `rhythmc_maker/templates/platform/region/`、`data/rhythmc_maker/editor_map/region/` | 平台与编辑地图区域文件 |
| `rhythmc_maker/native/windows-x86_64/` | 随包 Windows `ffprobe` 及许可/说明文件；平台限定，不是 Java 类 |

同内容文件也可能有独立用途。两个命名空间下的字体、按物品 ID 加载的 JSON 和按贴图名匹配的动画元数据均按路径寻址。去重前必须同时核对引用和游戏加载规则。

正式资源只放在 `src/main/resources/`。项目根不再存放第二份待打包资源；资源路径、Mod ID、Minecraft 注册 ID、存档字段和网络协议不随 Java 包目录重构。

## 测试目录

| 路径 | 职责 |
|---|---|
| `src/test/java/.../chart/` | 谱面导入、编辑、播放、计分等回归入口；部分测试需要访问 `chart` 包级内部实现，故留在根包 |
| `src/test/java/.../client/` | 客户端搜索、绑定和播放同步回归 |
| `src/test/java/.../client/playback/` | 音频格式/输出能力回归 |
| `src/test/java/.../common/scene/` | 场景包序列化与持久化回归 |

`build.gradle` 中的 JavaExec 任务名是既有验证入口；重构只同步了主类全限定名，没有改变验证语义。

## 维护入口

[根规则](../AGENTS.md) 按任务指定专项规则。工程经验追加到[构建部署经验](BUILD_DEPLOY_EXPERIENCE.md)。测试音频说明见[样本索引](testing/audio-playback-samples.md)。官方示例的内部目录和运行方法由[上游工程说明](../examples/README.md)指引。

## 目录说明覆盖规则

1. 新建或迁移第一方源码、资源、测试、文档或工具目录时，同一变更必须更新本文件中的目录表。
2. 目录职责以本文件为唯一索引；具体命令和版本以 Gradle 配置为准。
3. 工具生成的 `build/`、`.gradle/`、`run/` 内部子树继承上表对应工具管理职责，不逐个记录瞬时缓存目录。
4. `.ai_generated_util_file/` 下按任务或工具生成的子目录继承“本机任务/生成资料”职责；其中非重建用户数据需单独辨认。
5. `examples/RhythMC-Charter-V2/` 的后代目录由上游工程拥有，主工程只记录隔离边界和上游入口。
6. `.local-workspace/` 的资料类别在本文件登记。日志、浏览器配置和临时任务下按测试生成的目录继承所属类别，见[继承说明](#外部所有权和生成目录的继承说明)。

## 逐目录路径清单

下表为主工程自有、人工维护目录的完整子目录清单；未单独列出的文件继承其父目录职责。工具生成、上游导入和本机归档目录采用“所有权目录 + 子目录继承”规则，详见本节末尾。

### Java 源码目录

| 目录 | 作用 |
|---|---|
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/` | Fabric 主入口和模组级协调代码 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/` | 谱面核心包；与 package-private 内部实现紧耦合的类型保留在此 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/compiler/` | 从 Charter 0.5.3-beta.2 移植的 RMCC 优化、模拟比对与回读。使用 Maker 的场景引用、药水编号及 Gson 适配 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/editing/` | 轨道/音符编辑算法、布局、Hold 规则和编辑快照 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/playback/` | 播放坐标、距离、轨道事件通道和淡入淡出逻辑 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/` | 客户端入口与共享 Screen/UI 协作；包级协作使其暂保留为单包 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/camera/` | 客户端编辑相机状态 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/playback/` | 音频输出、播放会话、时钟和客户端播放状态 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/render/` | 客户端 ImGui 和渲染适配 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/render/font/` | 客户端字体图集/字体渲染适配 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/chart/` | 客户端 UI 之外的谱面格式兼容 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/effect/` | 特效数据、类型和值模型 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/effect/animation/` | 特效动画、关键帧和插值 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/effect/editor/` | 特效编辑布局数据 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/effect/parameter/` | 特效参数模式、校验与迁移 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/importing/` | 导入状态、进度与项目选择 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/note/` | 音符、拍点、几何、变换和 Hold 领域数据 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/scene/` | 场景模型、清单、结构和场景包 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/text/` | 可复用文本格式化 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/ui/` | 可复用 UI 值对象 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/config/` | 模组配置 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/mixin/client/` | 客户端 Mixin 实现 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/scene/` | 场景编辑持久化入口 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/input/` | 客户端输入处理 |

### 资源目录

| 目录 | 作用 |
|---|---|
| `src/main/resources/` | Fabric 主资源根；元数据和 Mixin JSON 在此 |
| `src/main/resources/assets/minecraft/font/` | 有意覆盖/扩展原版字体 |
| `src/main/resources/assets/rhythmc_maker/` | 模组资源命名空间 |
| `src/main/resources/assets/rhythmc_maker/font/` | 编辑器与原版界面共用 MiSans。画布另含站酷快乐体、马善政楷体和 Rajdhani Bold，随附各自的 OFL 1.1 许可。用户导入的字体保存在实例根目录 `rhythmc maker/fonts/`，谱面只保存字形与字体标识 |
| `src/main/resources/assets/rhythmc_maker/items/` | 物品定义 JSON。区域编辑器和轨道编辑器分别引用原版钻石斧和矿车 |
| `src/main/resources/assets/rhythmc_maker/lang/` | 本地化文本 |
| `src/main/resources/assets/rhythmc_maker/textures/gui/` | GUI/HUD 贴图和动画元数据 |
| `src/main/resources/data/minecraft/tags/worldgen/world_preset/` | 原版世界预设标签扩展 |
| `src/main/resources/data/rhythmc_maker/` | 模组数据包命名空间 |
| `src/main/resources/rhythmc_maker/templates/platform/region/` | 内置制谱平台地图区域数据 |
| `src/main/resources/data/rhythmc_maker/dimension/` | 模组维度定义 |
| `src/main/resources/data/rhythmc_maker/dimension_type/` | 模组维度类型定义 |
| `src/main/resources/data/rhythmc_maker/editor_map/region/` | 内置编辑地图区域数据 |
| `src/main/resources/rhythmc_maker/templates/track/` | 内置轨道结构 NBT |
| `src/main/resources/data/rhythmc_maker/worldgen/world_preset/` | 模组世界预设定义 |
| `src/main/resources/rhythmc_maker/native/windows-x86_64/` | Windows 原生 `ffprobe` 及其许可和说明 |

### 测试、文档、工具与本机工作资料目录

| 目录 | 作用 |
|---|---|
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/chart/` | 谱面回归入口；保留对 chart 包级实现的访问 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/client/` | 客户端交互/播放回归入口 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/client/playback/` | 音频格式回归 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/client/render/` | HUD 事件队列、特效编辑器、渲染及交互回归 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/common/scene/` | 场景包回归 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/config/` | 版本实例共享偏好、预设迁移、损坏设置与世界隔离回归 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/scene/` | 建筑预设、区块顺序与场景边界回归 |
| `docs/agents/` | Agent 领域上下文和分诊说明 |
| `docs/PROJECT_STRUCTURE.md`、`docs/PROJECT_MIGRATION.md` | 目录索引与迁移检查表 |
| `docs/BUILD_DEPLOY_EXPERIENCE.md` | 构建、部署与工程验证的共享记录 |
| `tools/README.md`、`tools/deployment/README.md` | 维护工具和部署操作入口 |
| `examples/README.md`、`examples/RhythMC-Charter-V2/` | 参考源码的本地存放约定和上游说明 |
| `docs/agent-rules/` | 任务专项规则；根规则按任务触发加载 |
| `docs/testing/` | 测试样本说明；引用外部数据但不复制数据 |
| `tools/ffmpeg-minimal/` | 最小 FFmpeg 工具构建和校验脚本 |
| `backups/releases/` | 工程内唯一发布/回滚 JAR 备份目录；最多保留最近 10 个文件（含禁用态回滚 JAR），清单含 SHA-256 |
| `joint_maker/` | 历史规划、会话和发布记录；只读保留 |
| `.ai_generated_util_file/task-state.md` | 当前任务状态和本机工作记录；不放凭据 |
| `.ai_generated_util_file/worktrees/` | 本机旧签出的运行资料。活动工作树以 `git worktree list` 为准 |
| `tools/hud-event-browser-regression.mjs` | HUD 浏览器专项回归脚本，使用说明见[工具索引](../tools/README.md) |
| `.ai_generated_util_file/deployment/history/` | 历史部署脚本、标记和日志；审计专用 |
| `.ai_generated_util_file/archive/` | 分类归档的一次性脚本、诊断、验证和快照 |
| `.local-workspace/research/analysis/` | 按来源保留的研究快照，不作为官方示例工程或当前源码入口 |
| `.local-workspace/conversions/converted/` | 本机转换结果 |
| `.local-workspace/logs/` | 本机日志 |
| `.local-workspace/design/mockups/` | UI 草图与线框 |
| `.local-workspace/tmp/` | 每个任务独立存放临时文件。清理前先区分可重建产物与用户数据 |
| `.local-workspace/browser-test-profiles/` | 本机浏览器自动化测试状态 |
| `.local-workspace/cache/gradle-distributions/` | 可重新下载的 Gradle 分发 ZIP 缓存 |
| `.local-workspace/deployment/` | 本机部署状态与回执，不含凭据 |
| `tools/deployment/` | [使用说明](../tools/deployment/README.md)。按版本生成的替换脚本只用于当次部署 |

### 外部所有权和生成目录的继承说明

- `examples/RhythMC-Charter-V2/` 可在本机放置完整上游工程快照；其目录含义以 `examples/README.md`、上游 `README.md`、上游 `AGENTS.md` 和该项目自身 Gradle 配置为准，主工程不接管其内部结构。
- `.ai_generated_util_file/` 内部子目录由任务/工具输出命名；所有后代继承“本机 Agent 检查和生成资料”，不得当作主源码。
- `.local-workspace/` 下按任务、日期或样本创建的子目录继承各自资料类别。`rhythmc-skill-workspace/` 的后代继承本机制谱制作稿职责。两类目录按需创建，具体内容仅在本机登记。
- `joint_maker/` 内部历史文件按既有命名模式归档；所有后代继承“只读历史记录”，不追溯改写内容。
- `.git/`、`.gradle/`、`build/`、`run/` 中受工具管理的子目录由 Git、Gradle 或 Fabric Loom 创建；所有后代继承对应工具的内部状态/缓存/产物/运行数据职责，不手工重排。`build/` 根目录仅保留 Gradle/Loom 管理的标准输出；手工调试资料移入 `.local-workspace/archive/build-diagnostics/`，浏览器配置移入 `.local-workspace/browser-test-profiles/`。
- `analysis/`、`converted/`、`ui-mockups/`、`tmp/` 属于历史兼容路径。不要假设本机创建了 Junction。根部 `logs/` 是普通目录。新增工作资料按 `.local-workspace/README.md` 分类。

### 父级与命名空间目录

以下容器目录本身也有职责；其子目录用途由上面的叶子目录表和对应模块表继续细化。

| 目录 | 作用 |
|---|---|
| `src/main/`、`src/test/` | 主源集与测试源集的上级目录 |
| `.github/`、`gradle/`、`backups/` | 分别承载工作流、Gradle Wrapper 和受控发布备份目录 |
| `.local-workspace/archive/`、`.local-workspace/cache/` | 本机历史归档与可重建缓存的上级目录 |
| `src/main/java/` | 主 Java 源集根 |
| `src/main/java/cn/` | Java 反向域名命名空间根 |
| `src/main/java/cn/qingtianxiaoyu/` | 项目 Java 命名空间根 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/` | 客户端 UI 外可复用的领域模型根 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/mixin/` | Fabric Mixin 实现根 |
| `src/main/resources/assets/` | Minecraft 资源包 assets 根 |
| `src/main/resources/assets/minecraft/` | 对原版资源命名空间的有意扩展 |
| `src/main/resources/assets/rhythmc_maker/textures/` | 模组贴图根，含大厅开发者皮肤 |
| `src/main/resources/assets/rhythmc_maker/textures/item/` | 唱片和字标的物品图集纹理 |
| `src/main/resources/assets/rhythmc_maker/models/` | 制谱器大厅的唱片和字标展示模型 |
| `src/main/resources/data/` | Minecraft 数据包资源根 |
| `src/main/resources/data/minecraft/` | 原版数据命名空间扩展 |
| `src/main/resources/data/minecraft/tags/` | 原版注册表/数据标签根 |
| `src/main/resources/data/minecraft/tags/worldgen/` | 世界生成相关原版标签 |
| `src/main/resources/rhythmc_maker/templates/`、`src/main/resources/rhythmc_maker/templates/platform/` | 内置模板及平台资源根 |
| `src/main/resources/data/rhythmc_maker/editor_map/` | 编辑器内置地图资源根 |
| `src/main/resources/data/rhythmc_maker/worldgen/` | 模组世界生成定义根 |
| `src/main/resources/rhythmc_maker/` | 通过 classpath 读取的模组私有资源根 |
| `src/main/resources/rhythmc_maker/native/` | 平台原生可执行文件根 |
| `src/test/java/` | Gradle 测试源码集根 |
| `src/test/java/cn/`、`src/test/java/cn/qingtianxiaoyu/` | 测试 Java 命名空间容器 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/` | 全部回归测试的命名空间根 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/common/` | common 领域回归分组 |
| `.local-workspace/research/` | 研究资料容器；子工程内容按上游所有权保存 |
| `.local-workspace/conversions/` | 本机转换任务容器 |
| `.local-workspace/design/` | 本地设计资料容器 |
| `docs/`、`tools/` | 分别为文档与维护工具的一级所有权目录 |
