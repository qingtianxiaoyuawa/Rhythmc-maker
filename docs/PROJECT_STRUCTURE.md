# RhythMC Maker 目录与代码索引

本文是**主工程维护目录的唯一职责索引**。目录路径和 Gradle 配置是实际事实来源；本文解释职责、所有权和迁移注意事项，不复制版本值或重述可直接从配置读取的参数。

## 项目边界

- 主工程：Fabric mod，源码包 `cn.qingtianxiaoyu.rhythmcmaker`。
- Mod ID 和资源命名空间固定为 `rhythmc_maker`；Java 包重构不改变注册 ID、资源 ID、存档格式、网络协议或资源加载路径。
- `src/main/` 为运行源码与资源的父目录，`src/test/` 为回归源码的父目录。
- 主工程源集为 `src/main/java`、`src/main/resources`、`src/test/java`。官方参考项目 `examples/RhythMC-Charter-V2` 不加入主工程源集或 JAR。
- `AGENTS.md` 是仓库执行规则入口；历史摘要与任务状态仍位于根目录的 `joint_maker/` 和 `.ai_generated_util_file/`。这些路径由本工程规则直接引用，未经专门迁移与引用校验不得改名或移除。

## 根目录目录表

| 路径 | 职责与所有权 | 构建/运行规则 |
|---|---|---|
| `README.md` | 项目入口、启动方式和文档索引 | 不作为源码输入 |
| `AGENTS.md` | Agent 常驻规则入口与专项规则路由 | 专项规则按任务触发读取 |
| `.agents/`、`.agents/skills/` | 工程级 Agent 配置与技能目录 | 不进入模组 |
| `.agents/skills/rhythmc-chart/` | [RhythMC 3.0 谱面生成技能](../.agents/skills/rhythmc-chart/SKILL.md) | 仅在用户明确要求生成 RhythMC 谱面时调用 |
| `.agents/skills/rhythmc-chart/agents/` | 显式调用策略 | 关闭隐式启用 |
| `.agents/skills/rhythmc-chart/references/` | 文件、音符、轨道、特效、场景与验证规则 | 按任务读取 |
| `rhythmc-skill-workspace/` | 本机制谱技能制作工作区 | 按需创建，Git 不保留空目录，后代继承本机工作资料职责 |
| `build.gradle` | Fabric Loom、依赖、归档和回归任务 | Gradle 权威配置 |
| `settings.gradle` | Gradle 工程身份与插件仓库 | Gradle 权威配置 |
| `gradle.properties` | Minecraft、映射、Loader、Java 目标和版本属性 | Gradle 权威配置 |
| `gradlew`、`gradlew.bat` | 跨平台 Gradle Wrapper 启动器 | 使用 `gradle/wrapper/` 固定版本 |
| `gradle/wrapper/` | Wrapper JAR 与版本分发配置 | 构建基础设施 |
| `src/` | 主源码、资源和回归检查 | 主代码/资源参与构建；测试不进入运行 JAR |
| `libs/` | Gradle 明确引用的本地依赖 JAR | 保留依赖许可与来源信息 |
| `docs/` | 主工程目录、架构、开发和测试说明 | 不打包 |
| `examples/` | 官方制谱器参考工程的存放约定；上游源码快照仅本地保留 | 不进入主工程 source set 或产物 |
| `tools/` | 工程维护和媒体工具 | 手工/CI 工具，不进入 mod |
| `.github/workflows/` | 主工程 CI 工作流 | CI 配置 |
| `joint_maker/` | 按时间记录的规划、会话和发布历史 | 保留原文；Agent 规则依赖此路径 |
| `.ai_generated_util_file/` | 本机任务状态、临时补丁、检查结果和 worktree | 本机资料；Agent 规则依赖此路径，不是发布源码 |
| `.local-workspace/` | 统一收纳的研究、转换、日志、设计稿和临时工作资料 | 被 `.gitignore` 排除，不作为源码或运行时资源 |
| `analysis/`、`converted/`、`logs/`、`ui-mockups/`、`tmp/` | 本地生成目录或旧路径的可选兼容入口 | 维持 Git 忽略；新工作资料放入 `.local-workspace/` |
| `deploy-tools/` | 本机部署脚本、日志及旧产物 | Git 忽略，不进入模组 |
| `build/` | Gradle classes、报告、临时任务文件和 JAR | Gradle 生成；产物目录，不是源码输入 |
| `.gradle/` | Gradle 本地缓存 | Gradle 管理；不手工整理 |
| `run/` | Fabric Loom 开发实例、世界、配置和日志 | 运行数据；不可当作源码清理 |
| `.git/` | Git 对象、索引、引用和本地配置 | Git 管理；不手工迁移或重排 |

`.local-workspace/` 的子目录说明：

| 路径 | 职责 |
|---|---|
| `.local-workspace/research/analysis/` | 外部仓库副本、代码研究与分析材料；内容按原样归档 |
| `.local-workspace/conversions/converted/` | 本机格式转换输出、清单和报告 |
| `.local-workspace/logs/` | 本机运行/诊断日志 |
| `.local-workspace/design/mockups/` | UI 线框、视觉草图和设计稿 |
| `.local-workspace/tmp/` | 临时探查结果；可重建内容和用户数据必须先区分再清理 |

## 主 Java 源码包

| 包路径 | 职责 |
|---|---|
| `cn.qingtianxiaoyu.rhythmcmaker` | Fabric 主入口、模组级协调和世界/维度接入 |
| `.chart` | 与包级内部实现紧密耦合的谱面清单、时间缓存、存储、导出和评分入口。保留在同一包是为了维持包级访问和避免公开内部实现 |
| `.chart.editing` | 音符/轨道编辑规则、Hold 组算法、编辑快照、目标索引与轨道布局算法 |
| `.chart.playback` | 播放坐标、距离、轨道事件通道及时间淡入淡出计算 |
| `.client` | Fabric 客户端入口、Screen 与客户端交互。当前多个 Screen 共享 package-private 辅助逻辑，因此暂留同一包；只有定义清晰公开接口后才适合继续拆分 |
| `.client.camera` | 编辑器相机状态和偏好 |
| `.client.input` | 编辑器输入节流与点击门控 |
| `.client.playback` | PCM/Java Sound/OpenAL 输出、播放会话、时钟、同步和显示状态 |
| `.client.render`、`.client.render.font` | 客户端绘制、ImGui 视图和字体渲染适配 |
| `.common.chart` | 谱面格式兼容，以及进维度和 HUD 状态网络契约 |
| `.common.effect` | 特效数据模型、类型注册、值和 JSON 编解码 |
| `.common.effect.animation` | 特效关键帧、曲线、插值与动画求值 |
| `.common.effect.editor` | 特效编辑布局模型 |
| `.common.effect.parameter` | 特效参数类型、定义、校验与迁移 |
| `.common.importing` | 导入流程的选择、进度和创建状态 |
| `.common.note` | 拍点、音符编辑模型、变换、几何与 Hold 组领域数据 |
| `.common.scene` | 场景清单、场景包、结构和舞台坐标模型 |
| `.common.text`、`.common.ui` | 可复用文本格式化与 UI 尺寸值对象 |
| `.config` | 模组配置的载入与默认值 |
| `.mixin.client` | 客户端 Minecraft 生命周期、输入、相机和渲染 Mixin |
| `.scene` | 场景编辑数据持久化入口 |

### 包拆分约束

- `chart` 根包保留共享 package-private 状态/方法的类；`chart.editing` 与 `chart.playback` 只承载已通过编译验证、使用显式类型引用的算法组。
- `client` 当前保持为一个协作包，避免把仅对包内可见的 Screen 辅助方法扩成公共接口。以后拆分应先设定小而稳定的接口，再移动 Screen 类。
- 不为“目录对称”增加空包、空类、转发类或额外 Gradle 子工程。

## 资源目录与运行路径

| 路径 | 职责/注意事项 |
|---|---|
| `src/main/resources/fabric.mod.json` | 唯一 Fabric mod 元数据、作者、入口和依赖声明 |
| `src/main/resources/rhythmc_maker.client.mixins.json` | 主工程客户端 Mixin 配置 |
| `src/main/resources/rhythmc_maker.mixins.json` | 主工程通用 Mixin 配置 |
| `assets/rhythmc_maker/` | 本模组图标、字体、物品定义、语言文本和 GUI 贴图 |
| `assets/rhythmc_maker/font/` | 编辑器字体校验源，发布包与原版界面共用一份 MiSans |
| `assets/rhythmc_maker/items/` | 模组物品定义 JSON，区域编辑器和轨道编辑器直接引用原版钻石斧和矿车 |
| `assets/rhythmc_maker/lang/` | 翻译文本 |
| `assets/rhythmc_maker/textures/gui/` | GUI 和 HUD 贴图及动画元数据 |
| `assets/minecraft/font/` | 有意覆盖/扩展原版字体；资源命名空间不能随 Java 包名改变 |
| `data/minecraft/tags/worldgen/world_preset/` | 原版世界预设标签覆盖/扩展 |
| `data/rhythmc_maker/dimension/`、`dimension_type/`、`worldgen/world_preset/` | 模组维度与世界预设定义 |
| `rhythmc_maker/templates/track/` | 轨道起点与黄、绿列 NBT |
| `rhythmc_maker/templates/platform/region/` | 新建制谱平台使用的四份 MCA，作为类路径资源直接读取 |
| `data/rhythmc_maker/editor_map/region/` | 仅留作源文件，动态编辑维度不读取，发布包排除 |
| `rhythmc_maker/native/windows-x86_64/` | 随包 Windows `ffprobe` 及许可/说明文件；平台限定，不是 Java 类 |

正式资源只放在 `src/main/resources/`。项目根不再存放第二份待打包资源；资源路径、Mod ID、Minecraft 注册 ID、存档字段和网络协议不随 Java 包目录重构。

## 测试目录

| 路径 | 职责 |
|---|---|
| `src/test/java/.../chart/` | 谱面导入、编辑、播放、计分等回归入口；部分测试需要访问 `chart` 包级内部实现，故留在根包 |
| `src/test/java/.../client/` | 客户端搜索、绑定和播放同步回归 |
| `src/test/java/.../client/playback/` | 音频格式/输出能力回归 |
| `src/test/java/.../common/scene/` | 场景包序列化与持久化回归 |

`build.gradle` 中的 JavaExec 任务名是既有验证入口；重构只同步了主类全限定名，没有改变验证语义。

## 文档、工具与参考工程子目录

| 路径 | 职责 |
|---|---|
| `docs/PROJECT_STRUCTURE.md` | 本目录索引和模块职责说明的单一事实来源 |
| `docs/BUILD_DEPLOY_EXPERIENCE.md` | 工程任务、工具执行、编译与部署经验的单一记录 | 每次任务开工前读取，结束后追加/完善 |
| `docs/agents/` | 领域上下文、问题跟踪与分诊说明 |
| `docs/agent-rules/` | 按任务触发的工作流、数据/线程、UI、构建发布与部署专项规则 | 由根 `AGENTS.md` 按需路由读取 |
| `docs/testing/` | 本地回归样本、测试数据位置说明；不复制外部谱面 |
| `tools/ffmpeg-minimal/` | FFmpeg 最小构建/校验脚本及其 README |
| `examples/README.md` | 官方参考源码来源与隔离边界 |
| `examples/RhythMC-Charter-V2/` | 官方 Fabric 制谱器本地参考快照存放点；GitHub 仅跟踪说明 |

`docs/agent-rules/` 包含 `workflow-and-verification.md`、`data-and-threading.md`、`ui-imgui.md`、`build-release-and-git.md` 和 `deployment-replacement.md`；触发条件由根目录 `AGENTS.md` 的规则路由表维护。

示例子工程的所有后代目录由上游工程自身的 `README.md`、`AGENTS.md`、Gradle 配置及所属目录名负责说明；它们不是 RhythMC Maker 第一方源码目录。主工程不把示例源码编进主 JAR。

## 目录说明覆盖规则

1. 新建或迁移第一方源码、资源、测试、文档或工具目录时，同一变更必须更新本文件中的目录表。
2. 目录职责以本文件为唯一索引；具体命令和版本以 Gradle 配置为准。
3. 工具生成的 `build/`、`.gradle/`、`run/` 内部子树继承上表对应工具管理职责，不逐个记录瞬时缓存目录。
4. `.ai_generated_util_file/` 下按任务或工具生成的子目录继承“本机任务/生成资料”职责；其中非重建用户数据需单独辨认。
5. `examples/RhythMC-Charter-V2/` 的后代目录由上游工程拥有，主工程只记录隔离边界和上游入口。
6. `.local-workspace/` 的每个一级/二级资料目录均在本文件中登记；新增类别应同步补表。
## 逐目录路径清单

下表为主工程自有、人工维护目录的完整子目录清单；未单独列出的文件继承其父目录职责。工具生成、上游导入和本机归档目录采用“所有权目录 + 子目录继承”规则，详见本节末尾。

### Java 源码目录

| 目录 | 作用 |
|---|---|
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/` | Fabric 主入口和模组级协调代码 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/` | 谱面核心包；与 package-private 内部实现紧耦合的类型保留在此 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/editing/` | 轨道/音符编辑算法、布局、Hold 规则和编辑快照 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/playback/` | 播放坐标、距离、轨道事件通道和淡入淡出逻辑 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/` | 客户端入口与共享 Screen/UI 协作；包级协作使其暂保留为单包 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/camera/` | 客户端编辑相机状态 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/input/` | 编辑器点击输入门控 |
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

### 资源目录

| 目录 | 作用 |
|---|---|
| `src/main/resources/` | Fabric 主资源根；元数据和 Mixin JSON 在此 |
| `src/main/resources/assets/minecraft/font/` | 有意覆盖/扩展原版字体 |
| `src/main/resources/assets/rhythmc_maker/` | 模组资源命名空间 |
| `src/main/resources/assets/rhythmc_maker/font/` | 编辑器字体校验源，发布包与原版界面共用一份 MiSans |
| `src/main/resources/assets/rhythmc_maker/items/` | 模组物品定义 JSON，区域编辑器和轨道编辑器直接引用原版钻石斧和矿车 |
| `src/main/resources/assets/rhythmc_maker/lang/` | 本地化文本 |
| `src/main/resources/assets/rhythmc_maker/textures/gui/` | GUI/HUD 贴图和动画元数据 |
| `src/main/resources/data/minecraft/tags/worldgen/world_preset/` | 原版世界预设标签扩展 |
| `src/main/resources/data/rhythmc_maker/` | 模组数据包命名空间 |
| `src/main/resources/rhythmc_maker/templates/` | 随包模板根目录 |
| `src/main/resources/rhythmc_maker/templates/platform/` | 制谱平台模板 |
| `src/main/resources/rhythmc_maker/templates/platform/region/` | 制谱平台区域文件 |
| `src/main/resources/rhythmc_maker/templates/track/` | 轨道结构 NBT |
| `src/main/resources/data/rhythmc_maker/dimension/` | 模组维度定义 |
| `src/main/resources/data/rhythmc_maker/dimension_type/` | 模组维度类型定义 |
| `src/main/resources/data/rhythmc_maker/editor_map/region/` | 内置编辑地图区域数据 |
| `src/main/resources/data/rhythmc_maker/worldgen/world_preset/` | 模组世界预设定义 |
| `src/main/resources/rhythmc_maker/native/windows-x86_64/` | Windows 原生 `ffprobe` 及其许可和说明 |

### 测试、文档、工具与本机工作资料目录

| 目录 | 作用 |
|---|---|
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/chart/` | 谱面回归入口；保留对 chart 包级实现的访问 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/client/` | 客户端交互/播放回归入口 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/client/playback/` | 音频格式回归 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/client/render/` | HUD 事件队列与特效编辑器回归 |
| `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/common/scene/` | 场景包回归 |
| `docs/agents/` | Agent 领域上下文和分诊说明 |
| `docs/agent-rules/` | 任务专项规则；根规则按任务触发加载 |
| `docs/testing/` | 测试样本说明；引用外部数据但不复制数据 |
| `tools/ffmpeg-minimal/` | 最小 FFmpeg 工具构建和校验脚本 |
| `.local-workspace/research/analysis/` | 外部源码副本和研究资料 |
| `.local-workspace/conversions/converted/` | 本机转换结果 |
| `.local-workspace/logs/` | 本机日志 |
| `.local-workspace/design/mockups/` | UI 草图与线框 |
| `.local-workspace/tmp/` | 临时检查文件 |

### 外部所有权和生成目录的继承说明

- `examples/RhythMC-Charter-V2/` 是完整上游工程快照；其目录含义以 `examples/README.md`、上游 `README.md`、上游 `AGENTS.md` 和该项目自身 Gradle 配置为准，主工程不接管其内部结构。
- `.ai_generated_util_file/` 内部子目录由任务/工具输出命名；所有后代继承“本机 Agent 检查和生成资料”，不得当作主源码。
- `joint_maker/` 内部历史文件按既有命名模式归档；所有后代继承“只读历史记录”，不追溯改写内容。
- `.git/`、`.gradle/`、`build/`、`run/` 的瞬时子目录由 Git、Gradle 或 Fabric Loom 创建；所有后代继承对应工具的内部状态/缓存/产物/运行数据职责，不手工重排。
- 根目录中的本地兼容 Junction（若已创建）不是 GitHub 目录；数据实际所有权在 `.local-workspace/` 对应目录。新增内容请直接写入 `.local-workspace/`。
### 父级与命名空间目录

以下容器目录本身也有职责；其子目录用途由上面的叶子目录表和对应模块表继续细化。

| 目录 | 作用 |
|---|---|
| `src/main/java/` | 主 Java 源集根 |
| `src/main/java/cn/` | Java 反向域名命名空间根 |
| `src/main/java/cn/qingtianxiaoyu/` | 项目 Java 命名空间根 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/common/` | 客户端 UI 外可复用的领域模型根 |
| `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/mixin/` | Fabric Mixin 实现根 |
| `src/main/resources/assets/` | Minecraft 资源包 assets 根 |
| `src/main/resources/assets/minecraft/` | 对原版资源命名空间的有意扩展 |
| `src/main/resources/assets/rhythmc_maker/textures/` | 模组贴图根 |
| `src/main/resources/data/` | Minecraft 数据包资源根 |
| `src/main/resources/data/minecraft/` | 原版数据命名空间扩展 |
| `src/main/resources/data/minecraft/tags/` | 原版注册表/数据标签根 |
| `src/main/resources/data/minecraft/tags/worldgen/` | 世界生成相关原版标签 |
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
