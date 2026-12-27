# 场景引用与可恢复的 Maker 工程

## 曲目目录与依赖

默认生成独立曲目。需要恢复编辑器分区时才创建 maker 子树。下面是带编辑状态的单难度示意，场景按需添加。

```text
曲目/
  manifest.yml
  audio.ogg
  nether.rmcc
  arenas/<稳定ID>.r<修订号>.rma
  maker/project.json
  maker/nether/workspace.json
  maker/nether/track-editor.json
  maker/nether/effect-editor.json
  maker/nether/effect-studio.json
```

- 不带工程状态时整个 maker 目录都省略。发现 maker 目录却缺 project.json 会报错。根目录含 export.json、layout.json 或 maker/layout.json 的旧包会被拒绝，勿与新输出合并。不要改动用户旧包。
- 目录、明确的 .rmcc、manifest.yml 或 maker/project.json 都可作为发现入口。目录多难度时要直接选目标 .rmcc。文件路径以歌曲根为基准，索引用正斜杠，大小写和扩展名与实物一致。不要嵌套搜索、使用符号链接或越出根目录。
- 运行时引用集合取非空 meta.initialArena 和所有 ARENA 的 properties.arena。新谱只用场景稳定 ID，不把显示名、路径或修订号拼进此字段。若无场景，用空 initialArena，省略 arenaRefs，不凭空捏造 RMA 文件。依赖缺失时说明缺项，不能声称可完整导入。

## RMA v2

从真实 .rma 中的 arena.json 取得 id、revision、structureHash，分别填入 meta.arenaRefs 每项的 ref、revision、structureHash。第四项 file 写 `arenas/<id>.r<revision>.rma`。每个运行时引用只列一次。工程索引可额外包含未被谱面引用的已保存场景。选取的包不可重复 ID。校验必须同时比对稳定 ID、修订号和结构哈希，文件名相同不足以证明匹配。

| 检查对象 | Maker 约束 |
|---|---|
| 包 | ZIP，非空且不超过 64 MiB。禁止目录条目、重复条目和未支持的文件 |
| 必有条目 | arena.json ≤1 MiB；structure.schem ≤256 MiB。structureHash 是对解包后的 structure.schem 原始字节计算的 SHA-256，64 个小写十六进制字符 |
| 可选条目 | preview.png ≤2 MiB，宽高各 1～4096，总像素 ≤4194304。LICENSE.txt ≤16 KiB |
| 基本字段 | format 为 rma，version 为 2，id 匹配 `arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}`，revision 为 ≥1 整数。name 非空且 ≤64，author ≤64，description ≤2048，contributors ≤32，createdAt 和 updatedAt 为 UTC 时间 |
| 结构 | size 的 width、height、length 各 1～256 且匹配结构。anchor 各轴在结构内。stage.spawn、stage.judge 坐标有限。保留原场景舞台信息 |
| 边框 | colors.border 为完整方块 ID，frames 至多 32 项，键去空白、小写后唯一，保留 border。frameBlocks 最多 16384 个且坐标在结构内 |

使用现成包时按字节复制并验证。程序实际读取见 common/scene/ScenePackageStorage.read、SceneManifest.validate 和 chart/Rhythmc3Files.validateScenes。若需创建新场景，应通过场景存储器生成合规结构，不能用空文件代替。

## 可选工程分区

优先按 chart/editing/MakerProject.write、EditorTrackLayoutFile.encode 与现有工程样本序列化。索引中 format 为 rhythmc-maker，formatVersion 为数字 1。chartId、title、exportedAt 来自本次工程。manifest 为 manifest.yml，audio 形如 audio.ogg，arenas 为场景相对路径数组，difficulties 是非空对象。

每个难度键取 .rmcc 文件名去扩展名后转小写，字符为字母、数字、下划线或连字符。以 nether 为例，difficulties.nether 的值如下。

```json
{
  "chart":"nether.rmcc",
  "workspace":"maker/nether/workspace.json",
  "track-editor":"maker/nether/track-editor.json",
  "effect-editor":"maker/nether/effect-editor.json",
  "effect-studio":"maker/nether/effect-studio.json"
}
```

每份分区文件顶层都有 section（与分区名相同）、difficulty（如 nether）和 formatVersion（数字 1），另有各自字段。

| 分区 | 要核对的内容 |
|---|---|
| workspace | trackWidth 为 1～9 的奇数，trackHeight 3～5，divisionsPerBeat 1～32。另有 chartVersion、playbackStartBeat、可选 tempoOrigin 的 baseBpm 与 effectiveBpm |
| track-editor | activeTrack 对应实际轨，nextTrackId 为未占用的下一正编号且小于 2147483647。trackNames 用 ID 字符串映射名称。trackPoints 含 version=1、非负有限 throughBeat、tracks 对象。各轨按通道保存 authored、fixedStart、points，锁定通道用 preserveOriginal。可选 unitSpeedTracks 记录原始事件与通过拍 |
| effect-editor | 经典编辑器布局，禁止把 groups 或 second 放在这里 |
| effect-studio | 可选 groups 数组和 layout 对象，恢复时对应经典数据的 groups 和 second。分组索引须与已展开的 effects 顺序一致 |

没有可靠编辑数据时可交付标准独立曲目，并明确没有恢复编辑器布局。若用户指定必须保留工程，不能静默丢弃分区。原谱变更时重建全部关联引用，再做 MakerProject.read 和 ChartStorage.prepareRhythmc3 等价检查。
