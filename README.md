# RhythMC Chart · RhythMC 3.0 制谱 Skill

把一首歌安排成玩家能听懂、看清、连续完成的动作，再把每个难度交付为能在 Maker 中继续修改的工程。

[下载技能 ZIP](https://github.com/qingtianxiaoyuawa/Rhythmc-maker/raw/refs/heads/rhythmc-chart/rhythmc-chart.zip) · [SHA-256 校验](SHA256SUMS) · [技能入口](rhythmc-chart/SKILL.md) · [验收手册](rhythmc-chart/references/verification.md) · [Maker 主工程](https://github.com/qingtianxiaoyuawa/Rhythmc-maker/tree/main)

这个分支单独发布 `rhythmc-chart`。ZIP 解压后只有一个同名目录，包含制谱指引、22 篇专题和 9 个 Python 工具。下载或解压不会自动安装技能。技能由支持 Skill 的助手使用，Python 工具负责检查与辅助分析。完整工程的导出、原生模型出图和游戏内验收需要相应的 Maker 环境。包内不含客户端、歌曲、样谱、用户工程或测试世界。

## 从一句请求开始

启用后，显式点名技能并说明要生成 RhythMC 谱面。可以这样提出请求。

> $rhythmc-chart 请用我附的音频生成 RhythMC 3.0 的 NR 谱。用 5×3 网格，定数由你决定，尽量不使用 TAP。主歌用 LOOK 带旋律，高潮加强闪避。默认平台，不加歌词，交付可以继续编辑的完整 Maker 工程。

若只需要运行文件，可以另说“只交 nether.rmcc”。只问格式、查错、分析音频、上传附件或开发 Maker 都不会进入制谱流程。隐式调用已关闭。

歌曲新作请提供有权使用的音频。已知 BPM、变速点、剪辑范围和署名可以一起给。未说明的创作选项会按需确认，已明确的内容不会重复询问。

| 先确定什么 | 可选范围 |
|---|---|
| 目标难度 | WD、NR、ED，或交给助手按目标玩家选择。每档单独设计 |
| 定数 | 指定数字或按实际动作估定。定数与难度名称独立 |
| 网格 | 常用 3×3、5×3，也可自定列数和层数或交给助手决定 |
| TAP | 尽量不使用、使用、由助手决定。明确禁止时要求零 TAP |
| 其他偏好 | 玩法重心、保留段落、特效强度、歌词、轨道运动、场景和交付范围 |

也支持明确要求生成 RhythMC 谱面的改编、按表练习及旧谱迁移。原样迁移时保留原时序和既有设计，记录兼容差异。只处理确认过的 WD、NR、ED，不读取 VOID、VD 或难度未明的谱面。

## 创作流程

### 1. 定范围，填信息

确认音源版本、目标玩家、各档网格与定数、署名和交付物。把全曲要求、分档要求、局部例外和锁定对象分开。补齐曲名、曲师、谱师、别名、曲绘物品、注释、开场状态及其他适用的信息页字段。没有把握的事实保留待确认。

[首轮沟通](rhythmc-chart/references/brief.md) · [信息页](rhythmc-chart/references/metadata.md) · [玩家怎样进入与游玩](rhythmc-chart/references/play.md)

### 2. 校时，听完整首歌

核对实际音长、第零拍、偏移、变速、弱起与尾响。旧版 2.0 参考谱先完整转为 3.0 并回读。逐句标出主声部、伴奏、重音、切口、留白与情绪变化，再逐个反查动作和演出承接了什么。原偏移与建议校时分别记录。没有音源时只分析已有的时间和配置依据。

[时间与格式](rhythmc-chart/references/format.md) · [采音与迁移](rhythmc-chart/references/composition.md) · [乐句表](rhythmc-chart/references/arrangement.md)

### 3. 把音符、轨道、特效和场景放在同一句里

每句先写清玩家从哪里来、这一拍做什么、下一句如何接上。经典配置优先，同样合适时再按歌曲特点选择创新手法。必要的路线提示从试排阶段就保留，装饰按需加入。

| 设计层 | 核心取舍 |
|---|---|
| [音符](rhythmc-chart/references/notes.md)与[组合](rhythmc-chart/references/patterns.md) | LOOK 同一精确拍点跨轨任选一颗。TAP 要瞄准并点击。HOLD 约束横向站位，DODGE 要避开头脚碰撞。分别核对同拍和连续操作 |
| [轨道](rhythmc-chart/references/tracks.md)与[绑轨](rhythmc-chart/references/bound-tracks.md) | 多轨、控制点、关键帧、入场均按需使用，可逐音禁用入场。绑轨用显式零速和无入场，常用一轨一个判定拍。视觉伪判仍需核对真实判定 |
| [特效](rhythmc-chart/references/effects.md)与[歌词](rhythmc-chart/references/direction.md) | 药水按实际生效、清除和落地核算。文字按可编辑片段组织，检查换字、跟随、退出，以及停判期间已经入场的下一组音符 |
| [场景](rhythmc-chart/references/scene.md)与[变化](rhythmc-chart/references/scene-phrasing.md) | 选默认平台、引用已有场景或按歌曲新建。需要搭建时给出 1～3 个设计供选择或授权代选。按初始站位、判定面和来音通道留空，变框时同步设计过渡和新配置 |

先试排教学句、主句再现、最难交接和恢复段，再展开到所有乐句和难度。比较同一音乐在不同档位的操作，分别核算转向、点击、移动、持续与恢复。宽候选可以降低转向压力，平静的长音仍可要求玩家持续守位。

[试排](rhythmc-chart/references/phrase-design.md) · [难度与权重](rhythmc-chart/references/selection.md) · [双档对照](rhythmc-chart/references/contrast.md) · [主题重现](rhythmc-chart/references/reprise.md) · [情绪与地图](rhythmc-chart/references/scene-mood.md)

### 4. 从同一次保存导出运行谱与编辑源

默认交付完整 Maker 工程。每档按同一保存状态导出，追加难度时核对共享音频、清单和场景修订。下方以 NR 为例，场景目录仅在有资源时出现。

```text
曲目/
├── manifest.yml
├── audio.ogg
├── nether.rmcc
├── arenas/
│   └── <场景ID>.r<修订号>.rma
└── maker/
    ├── project.json
    └── nether/
        ├── chart.rmcd
        ├── workspace.json
        ├── track-editor.json
        ├── effect-editor.json
        └── effect-studio.json
```

WD、NR、ED 分别使用 `world.rmcc`、`nether.rmcc`、`end.rmcc`。明确只交单谱时列明音频、清单、场景与编辑恢复限制。完整工程缺少素材或编辑源时，要列出未完成项。

[导出与重开](rhythmc-chart/references/package.md)

### 5. 逐档验收，按最早受影响的步骤返修

先从最终目录检查运行谱和工程源，再核对连续身体路线与视线。让同一条路线驱动镜头，复查跳跃、潜行、惯性、药水、入场和遮挡。切场与实际碰撞需在目标环境连续验证。用副本重开、修改、保存、重导，确认改动没有丢失。对实际绑定的场景另交真实模型原图和标明初始站位、判定面的缩略图，放在导入目录外。

交付时分别说明静态检查、路线搜索、输入回放、第一人称画面、编辑往返与真人试玩的结果。候选路线中断需要复查，静态通过也不能证明真人可通关。

[三维路线与第一人称](rhythmc-chart/references/motion.md) · [完整验收](rhythmc-chart/references/verification.md)

## 在独立目录检查谱面

使用 Python 3.10 或更高版本。在解压出的 `rhythmc-chart` 目录运行。单谱、路线与重放工具只用 Python 标准库。工程检查需要 PyYAML。模型标注还需要 Pillow、NumPy、nbtlib、中文字体和原生 PNG 及同次渲染的投影记录。

以下 PowerShell 示例假设实际音长为 120 秒、档位为 NR，路径和参数请换成当前工程的值。先在自己的 Python 环境中按需准备依赖。

```powershell
python -m pip install PyYAML
# 仅制作场景标注图时需要
python -m pip install Pillow numpy nbtlib

$chart = '../曲目/nether.rmcc'
python -B -X utf8 scripts/review_project.py $chart --require-source --duration-ms 120000 --grid 5x3 --tap avoid --all-findings
python -B -X utf8 scripts/review_route.py $chart --start-x 0
```

只有独立运行谱时，第一条检查换用下列命令。

```powershell
python -B -X utf8 scripts/review_chart.py $chart --duration-ms 120000 --grid 5x3 --tap avoid --all-findings
```

检查命令退出码 `0` 表示本次检查未报告问题，`1` 表示有待复核项，`2` 表示输入、依赖或结构问题导致中止。请查看报告的 `review`、`project.review` 或对应路线风险字段。旧 v1 工程可省略 `--require-source` 做兼容检查，完整交付须另存并核对 v2 编辑源。各项工具的适用条件和输入格式见验收手册。

| 工具 | 用途 |
|---|---|
| [review_chart.py](rhythmc-chart/scripts/review_chart.py) · [review_project.py](rhythmc-chart/scripts/review_project.py) | 逐档检查运行文件及 Maker 工程 |
| [review_phrases.py](rhythmc-chart/scripts/review_phrases.py) | 由上述两项通过 `--phrases` 调用，检查局部要求与跨句状态 |
| [review_bound_tracks.py](rhythmc-chart/scripts/review_bound_tracks.py) | 对照零速轨的设计意图、伪判与真实判定 |
| [review_route.py](rhythmc-chart/scripts/review_route.py) · [review_motion.py](rhythmc-chart/scripts/review_motion.py) | 站姿与预读筛查、逐刻三维运动搜索 |
| [replay_motion.py](rhythmc-chart/scripts/replay_motion.py) · [prepare_view.py](rhythmc-chart/scripts/prepare_view.py) | 重放已记录输入，输出同一路线的镜头数据。生成实际游戏画面还需客户端 |
| [scene_thumbnail.py](rhythmc-chart/scripts/scene_thumbnail.py) | 核对 RMA、原生模型和投影记录，输出标注 PNG |

## 兼容范围

面向 RhythMC 3.0。格式与编辑行为有差异时以对应版本的官方 RhythMC Charter 为准。完整工程以 Maker 可移植 v2 索引为目标。服务端输入、场景替换和判定行为仍需按实际版本核验。修改或升级前保留原工程及其依赖。
