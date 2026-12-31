# RhythMC Maker

Fabric client mod and chart editor for Minecraft 1.21.11.

- Developer: `qingtianxiaoyu`
- Java package: `cn.qingtianxiaoyu.rhythmcmaker`
- Mod ID / resource namespace: `rhythmc_maker`

## 安装前置

Minecraft 1.21.11，Fabric Loader 0.19.5 或更高，Java 21 或更高。请另行安装适配 1.21.11 的 **Fabric API**（至少 0.139.4）和 **Fabric Language Kotlin**（至少 1.13.7+kotlin.2.2.21）。当前实例使用 Fabric API 0.141.6 和 Fabric Language Kotlin 1.14.1+kotlin.2.4.20。

发布包已包含 WebGUI 2.7.1、Arcade 的五个模块、ImGui（含 Windows 原生库）、音频解码库、SnakeYAML 和 Zstd。无需重复安装。文件选择使用游戏自带的 LWJGL TinyFD。新设备首次使用 WebGUI 需要联网下载浏览器运行库，下载完成后自动加载。默认教学浮窗会被跳过，用户自定义页面保留。

## UI and runtime dependencies

All in-game menus and editor screens use the project's Dear ImGui integration; the WebGUI-powered HUD remains a separate web UI. The project does not require owo-lib. Chart workspace/import, scene editing, settings, About, and support QR screens are implemented in the native ImGui screen flow.

## RhythMC Net account (not yet available)

RhythMC Net is not available in this release. The title-screen account card and **关于 → 账户** remain visible in offline mode; the login button is disabled and does not open the browser. The following describes the preserved integration for a future release.

Open the account card on the right of Minecraft's title screen or **关于 → 账户**. Sign in through the RhythMC website in the system browser. Maker requests the same OAuth scopes as Charter. This version only reads your account profile after login; it does not list, publish, or manage works, and it does not store refresh tokens. The session is kept in memory and ends when you log out, quit Minecraft, or the access token expires. Minecraft credentials are not used.

The RhythMC site administrator must register a **public native OAuth client** for Maker (default ID `rhythmc-maker`, or pass `-Drhythmc.maker.oauthClientId=<registered-public-id>` as a Java argument). Register `http://127.0.0.1:47811/callback` through `http://127.0.0.1:47815/callback` as exact redirect URIs, with authorization code, PKCE S256, and scopes `openid profile offline_access creator:read creator:publish`. No client secret is used. The default ID currently requires site-side registration.

## 轨道编辑与试听

- 在谱面维度打开 **更多选项 → 快捷栏第 3 格（矿车）→ 轨道编辑器**。左侧管理轨道，右侧编辑属性，下方按通道编辑事件。拖动条目移动、拖动两端调整长度，Ctrl 点击或框选多条；点击 **应用修改** 提交。默认轨道不可删除；先切到另一轨道，再右键删除未被特效引用的轨道。
- 在普通编辑模式长按 **B**：划向轨道、松手确认；中心区或 Esc 取消，滚轮翻页。活动轨道由服务端统一管理；替换包括视距之外的真实音符方块。替换期间不能编辑或执行命令，较大的谱面会有进度条。
- **Shift + 右键播放 → 轨道播放**：在正式播放区以当前起始拍和倍速试听选中轨道，仅播放该轨道的音符、Hold 和歌曲，不播放全局特效。普通滚动播放也只触发当前轨道的音符判定音，特效编辑器预览保持原逻辑。RMCC 导入、导出支持官方的轨道入场预设、拍数与单音符覆盖字段；较旧的游戏版本可能忽略这些字段。

## 个性化设置与外观工坊

- 在 **声音设置** 选择整套音符打击音，调整音高并试听。默认使用经典音色。音色和外观保存在本机实例的 `config/rhythmc_maker/`，所有谱面共用，导出谱面时不附带。
- 在制谱器大厅的 **显示设置 → 制谱器轨道** 切换外观。进入谱面后锁定这一项。右键大厅悬浮的黄色羊毛可预览、创建、复制、重命名、删除或导入导出 `.rmstyle`。经典外观只读，选「复制并编辑」开始设计。
- 在工坊中右键第九格白色羊毛打开菜单。选择尺寸后，从创造物品栏取出完整装饰方块。对准样板左键挖掘、右键放置、中键取材。相同的整拍或分拍样板会同步更新。
- 每套外观分别保存 15 种尺寸的整拍、分拍 A、分拍 B、制谱器起点平台。播放初始平台只读，自动同步制谱器起点平台，仅在未指定初始场景时使用。自动拉伸支持选择结构和目标尺寸，先预览再确认，默认跳过手动修改过的结构。
- **保存** 更新正在编辑的外观，**保存并使用** 同时选用它。结束编辑后回到大厅出生点并恢复原物品栏。外观只改变材质，音符范围、判定和站位保持原样。

## Chart backups

In an integrated single-player editor world, select a chart in the chart library and click **备份**. ZIP archives are stored in `<instance>/rhythmc maker/bak` and can be managed from **备份管理** in any world in that instance. Import creates a new chart rather than overwriting an existing one. Use the original game instance directory, not `mods/` or `saves/<world>/`.

## 从这里开始

从当前工程根目录运行 Gradle Wrapper。使用 JDK 25 启动 Gradle 和 Loom，模组目标为 Java 21。项目版本、游戏版本与依赖版本见 [gradle.properties](gradle.properties)。

| 需要做什么 | 入口 |
|---|---|
| 启动开发客户端 | `.\gradlew.bat runClient` |
| 检查项目 | `.\gradlew.bat check` |
| 构建但保持当前版本 | `.\gradlew.bat build -x bumpPatchVersion` |
| 制作发布包 | 先读[构建与发布规则](docs/agent-rules/build-release-and-git.md)，再执行 `.\gradlew.bat deploy` |
| 本地预览 WebGUI 侧栏 | 在浏览器打开 [sidebar.html](src/main/resources/assets/rhythmc_maker/textures/gui/sidebar.html)，在地址末尾加 `?preview=editor`，也可选 `playback`、`paused`、`hub` |

**版本提示**　当前 [build.gradle](build.gradle) 让 `build` 依赖 `bumpPatchVersion`。`.\gradlew.bat buildAndRunClient` 会先构建再启动开发客户端，也会递增补丁版本。`deploy` 负责升版和打包，实例替换另按部署规则处理。

## 工程导航

| 范围 | 从哪里查 |
|---|---|
| 源码、资源、测试与目录职责 | [工程索引](docs/PROJECT_STRUCTURE.md) · [Fabric 入口声明](src/main/resources/fabric.mod.json) |
| 维护规则和验证记录 | [工程规则](AGENTS.md) · [构建部署经验](docs/BUILD_DEPLOY_EXPERIENCE.md) |
| 工具和环境维护 | [工具索引](tools/README.md) · [目录迁移检查表](docs/PROJECT_MIGRATION.md) |
| 官方制谱器对照 | [参考项目说明](examples/README.md) · 该工程独立构建，不进入 Maker 的 JAR |

开发、校验和发布统一从主目录的 `main` 分支进行，上游为 `origin/main`。用 `git status -sb` 查看本机修改，用 `git worktree list` 核对工作树。发布产物以本次构建的 `build/libs/` 为准。本机资料按 `.local-workspace/README.md` 分类，回滚包统一保存在 `backups/releases/`。
