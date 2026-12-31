# 工程工具索引

从[工程根目录](../README.md)运行正式维护工具。模组编译、校验与升版由根目录的 [Gradle 任务](../build.gradle)管理。

| 任务 | 入口 | 使用范围 |
|---|---|---|
| HUD 事件验证 | [浏览器回归脚本](hud-event-browser-regression.mjs) | 从工程根运行 `node tools/hud-event-browser-regression.mjs "<浏览器可执行文件>"`，默认读取当前 WebGUI 的 [events.html](../src/main/resources/assets/rhythmc_maker/textures/gui/events.html) |
| 实例部署 | [部署工具说明](deployment/README.md) | 按[构建与发布规则](../docs/agent-rules/build-release-and-git.md)核对构建产物和目标实例 |
| 部署时旧包被占用 | [替换专项规则](../docs/agent-rules/deployment-replacement.md) | 仅处理当次目标。带旧版本和时间戳的 `replace-*.ps1` 是一次性脚本，不可复用 |
| FFmpeg 构建、样本生成与比对 | [最小构建说明](ffmpeg-minimal/README.md) | 按该目录说明运行 `build.sh`、`gen_samples.sh` 和 `verify.py` |

临时脚本按任务放入 `.local-workspace/tmp/`。新部署状态与回执放入 `.local-workspace/deployment/`，日志放入 `.local-workspace/logs/`。旧部署资料只供审计，凭据保存在工程外。完整目录规则见[工程索引](../docs/PROJECT_STRUCTURE.md)。
