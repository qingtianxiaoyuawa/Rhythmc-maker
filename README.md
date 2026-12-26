# Rhythmc maker

## Project structure

- Main Java sources and tests: `cn.qingtianxiaoyu.rhythmcmaker`. The Fabric mod ID and resource namespace remain `rhythmc_maker`.
- See [the directory and package index](docs/PROJECT_STRUCTURE.md) and [the upstream reference setup](examples/README.md).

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

## Chart backups

In an integrated single-player editor world, select a chart in the chart library and click **备份**. ZIP archives are stored in `<instance>/rhythmc maker/bak` and can be managed from **备份管理** in any world in that instance. Import creates a new chart rather than overwriting an existing one. Use the original game instance directory, not `mods/` or `saves/<world>/`.

## Launch the test client

Use JDK 25 to run Gradle. The mod targets Java 21 for Minecraft 1.21.11.

To preview the WebGUI sidebar in a regular browser, open `src/main/resources/assets/rhythmc_maker/textures/gui/sidebar.html?preview=editor`. Other preview modes: `playback`, `paused`, and `hub`.

Run the following command after cloning the project:

```powershell
.\gradlew.bat buildAndRunClient
```

This compiles the project first, then starts Fabric Loom's development client with RhythMC Maker and its bundled Arcade runtime dependencies. The client task is intentionally separate from the normal `build` task so CI and packaging builds do not open a Minecraft window.

Fabric mod for Minecraft 1.21.11.

A useful tool to make Rhythmc3.0 chart
