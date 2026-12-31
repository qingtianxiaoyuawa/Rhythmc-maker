# 部署工具目录

从[工具索引](../README.md)进入。发布前先核对[构建与发布规则](../../docs/agent-rules/build-release-and-git.md)，在主目录执行 Gradle 任务。`build/libs/` 中的可发布 JAR 需单独部署，替换后核对模组版本和 SHA-256。

| 内容 | 处理方式 |
|---|---|
| 公用工具 | 本目录只提交可复用脚本和说明。凭据始终保存在工程外 |
| 目标被占用 | 按[替换规则](../../docs/agent-rules/deployment-replacement.md)处理。`replace-*.ps1` 仅供当次操作使用 |
| 部署记录、日志 | 本机 `.local-workspace/deployment/` 和 `.local-workspace/logs/` |
| 历史脚本 | `.ai_generated_util_file/deployment/history/` 仅供审计 |
| 发布前备份 | 仅放入 `backups/releases/`，最多保留最近 10 个版本化 JAR 并更新 SHA-256 清单 |
