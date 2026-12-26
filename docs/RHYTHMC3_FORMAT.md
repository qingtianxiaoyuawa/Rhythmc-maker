# RhythMC 3.0 歌曲包与 Maker 工程

自 Maker 2.4.173 起，3.0 导入和导出使用以下目录。示例为下界难度。

```text
歌曲目录/
  manifest.yml
  nether.rmcc
  audio.mp3
  arenas/
    <场景 ID>.r1.rma
  maker/
    project.json
    nether/
      workspace.json
      track-editor.json
      effect-editor.json
      effect-studio.json
```

## 文件选择

- 一键导入可选择歌曲目录、`manifest.yml`、`maker/project.json` 或具体的 `.rmcc`。同一目录存在多个难度时，选择目标难度文件。自动识别只检查这首歌的根目录、`arenas/` 和索引指定的设置，不搜索备份或嵌套的其他歌曲。
- 分步导入分别选难度文件、歌曲信息和音频。要恢复 Maker 设置，选择 `maker/project.json` 即可。场景包可以多选，也能逐项移除。自动识别后可以改为分步选择。
- 纯官方歌曲包可以没有 `maker/`。未随包附带音频时，手动补选源音频。可用 MP3、OGG、WAV、FLAC、M4A 或 AAC。没有 Maker 设置时使用默认网格。
- 旧版 `export.json`、`maker/layout.json` 和根目录 `layout.json` 不再支持。打开导入面板和扫描歌曲不会改写磁盘上的歌曲包。

## 运行文件

`manifest.yml` 采用上游 ManifestWriter 的字段和类型。包内歌曲号为 0，格式版本为字符串 `1`，谱面作者填写的版本保存在工作区。难度使用 `world`、`nether`、`end` 或 `void`。

`.rmcc` 记录播放所需信息。开场时间、天气和发光色写入 `meta.initialState`。轨道数值事件使用 `easingType`。特效使用 `durationBeats` 和标题的 `fadeInBeats`、`stayBeats`、`fadeOutBeats`。换算按起点至终点之间的完整 BPM 时间轴计算。标题各段从上一段结束处开始。省略持续拍长表示持续到清除。Maker 编辑器内部按毫秒保存的参数会在导入时取整到毫秒。

`meta.arenaRefs` 列出运行中引用的场景包，包含 ID、修订号、结构哈希和相对路径。其他已经保存的场景随 Maker 项目保留。导入时校验包内标识、修订号和结构内容。Maker 本地场景沿用 `arena_…` 标识。官方发布流程要求先发布本地场景，获得社区引用。复制歌曲包不会发布场景或分配社区编号。

## Maker 编辑器文件

`maker/project.json` 的 `format` 为 `rhythmc-maker`，`formatVersion` 为整数 1。共享资源使用相对歌曲根目录的路径。`difficulties` 以难度文件名去掉扩展名作为键，分别指向该难度和四份编辑器设置。每份设置写入版本、难度和所属编辑器，导入时按固定路径校验。

| 文件 | 内容 |
| --- | --- |
| `workspace.json` | 轨道宽度、高度、每 Beat 分数、播放起点、起始 BPM 设置和谱面版本 |
| `track-editor.json` | 当前轨道、轨道名称、下一轨道编号、控制点及流速编辑信息 |
| `effect-editor.json` | 特效编辑器 1.0 的轨道、事件位置和关键帧布局 |
| `effect-studio.json` | 特效编辑器 2.0 的片段分组、可编辑草稿和布局 |

工作区网格在解析音符前应用。播放起点在计算谱面拍数后恢复。外部修改了运行数据时，未能与当前事件匹配的控制点和分组不会覆盖谱面。新导入会创建独立的本地谱面编号。
