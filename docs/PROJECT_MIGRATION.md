# 工程目录迁移检查表

## 选择工作目录

开发、构建、验证和发布均从 `git rev-parse --show-toplevel` 确认的[工程根目录](../README.md)执行。`main` 跟踪 `origin/main`。本机路径、旧签出和诊断记录保存在本机资料索引中。旧目录的存在不能证明它仍是 Git 工作树。

## 区分共享文件和本机资料

| 范围 | 处理方式 |
|---|---|
| 源码、资源、测试、构建脚本、Wrapper、依赖和公共文档 | 逐项核对提交差异，保留运行时标识与依赖许可 |
| 已跟踪的历史文件、稀疏签出的目录 | 用 `git ls-files -t` 和 `git worktree list` 识别。在磁盘上看不到的文件也可能仍在仓库中 |
| 本机未提交内容 | 先按相对路径保存原件和哈希，逐项对照目标版本。将可共享的变更合并进工程文档，设备路径和历史明细留在本机 |
| 本机制作稿和参考源码 | `rhythmc-skill-workspace/`、`examples/RhythMC-Charter-V2/` 下的快照保持独立。后者只提交入口说明 |
| 实例、部署与回滚 | 单独核实游戏实例路径。保留世界、配置、谱面和回滚清单，不把本机资料加入提交 |

## 迁移与校验

1. 从[主目录](../README.md)记录分支、提交、工作区状态与 `git worktree list`。迁移时逐个核对签出。清理已合并签出时，另查未跟踪和被忽略的文件，保留恢复所需的分支与提交号。
2. 检查源码、资源、回归测试、构建配置、运行标识和 Gradle Wrapper。对比文件内容，不能只核对目录是否存在。
3. 对照[目录索引](PROJECT_STRUCTURE.md)检查文档路径、工具入口和兼容路径。官方示例、历史记录、用户数据和本机实例分别保留。
4. 只从[工具索引](../tools/README.md)进入部署工具。回滚包和 SHA-256 清单统一放在 `backups/releases/`，仅增加新备份时轮换，最多保留 10 个版本。工程外实例和凭据不得进入工程归档。
5. 在当前工作树用 `gradlew.bat runClient check --dry-run --offline` 验证任务解析。此操作不启动游戏，也不代替源码变动后的编译及回归。
6. 用 `git status --short -uall` 展开目录，`git check-ignore -v --no-index` 检查匹配规则。按文件暂存后核对 `git diff --cached --stat` 和 `git diff --cached --check`。推送后对比 `git rev-parse HEAD` 与 `git ls-remote origin refs/heads/main`。
