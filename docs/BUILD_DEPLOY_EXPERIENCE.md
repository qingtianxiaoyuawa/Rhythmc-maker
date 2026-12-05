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
