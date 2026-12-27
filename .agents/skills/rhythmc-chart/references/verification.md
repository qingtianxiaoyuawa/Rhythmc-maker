# 制谱检查与版本差异

## 从拍点到文件

1. 确认音源版本和时长。用起音或用户给定时间表校正第一拍；抽查主歌、副歌和尾奏。对有意的弱起、摇摆、三连音、留白保留音乐依据，不强行均匀铺点。
2. 每段先写主节奏，再决定空间路线、HOLD 时值、DODGE 回位和难度变化。跨难度保留共同锚点，降难度优先减少弱拍、并发和长距离换位。需要特效时先核对可读性，再添加关键时刻的视觉提示。
3. 组装完整对象后写新文件，按 UTF-8 回读 JSON 和 YAML，拒绝重复键、非有限数、缺失引用、大小写不符。对照源素材，保留既有曲目、难度、音频、原始场景和未知有效字段。当前实现无法无损往返的字段另列说明。
4. 对每个音符及事件核对所在轨道、空间范围和时间。使用[音符规则](notes.md)检查同位叠音、长按组和补块；使用[轨道规则](tracks.md)检查各通道边界、近远端可见性、入场预设末值和绑定。抽查每个变速点前、当拍、后以及所有区间结束时的 T(b)。
5. 对[特效](effects.md)按 (beat, 文件顺序) 模拟。维护现存全息文字和文本 ID、各自到期拍、同步轨道、药水和隐藏筛选。先处理到期，再依次处理同拍事件。查找先改后建、到期后再引用、隐藏未恢复、切场后颜色无效、误用毫秒时长等问题。
6. 独立曲目在没有 maker 目录的情况下检查可发现性。附加工程或场景再按[分区清单](package.md)检查。需要真实导入时使用独立副本，不写入正在运行的用户世界。只做静态校验就明确说明，不能把它等同于导入、音画同步或外部服务器验收。
7. 输出文件路径、曲目和难度、时长、BPM 表与偏移、首末音时间、每类真实节点数、长按组数、轨道及特效数量，列明估算和未验项。

## 跨 BPM 核算例

下例是从难度文件截取的 meta 与 effects。使用时还需要 tracks。音频零点比第 0 拍早 250 毫秒，第 4 拍由 120 BPM 改为 60 BPM。

```json
{
  "meta":{"charters":["Unknown"],"level":3,"offset":250,"uid":0,"initialArena":"","comments":[],"bpms":[{"beat":0,"bpm":120},{"beat":4,"bpm":60}]},
  "effects":[
    {"effectType":"TITLE","beat":3,"properties":{"title":"换速","subtitle":"","fadeInBeats":1.5,"stayBeats":1,"fadeOutBeats":0}},
    {"effectType":"EFFECT","beat":3,"properties":{"effectId":1,"amplifier":0,"durationBeats":2}},
    {"effectType":"HIDE_NOTES","beat":6,"properties":{"noteTypes":["LOOK"],"tracks":[0]}},
    {"effectType":"HIDE_NOTES","beat":7,"properties":{"noteTypes":[],"tracks":[]}}
  ]
}
```

预期 T(3)=1.75 秒，T(4)=2.25 秒，T(4.5)=2.75 秒，T(5)=3.25 秒，T(5.5)=3.75 秒。标题淡入 1000 毫秒、停留 1000 毫秒、淡出 0。药水跨两拍持续 1500 毫秒。轨速与玩家倍率为 1 时从第 3 拍到第 5 拍经过 30 格。第 6～7 拍只隐藏轨道 0 的 LOOK，第 7 拍解除。

## 容易混用的版本

| 现象 | 处理方式 |
|---|---|
| 旧工程 2.4.101 写 easing、未版本化场景文件、export.json 和 maker/layout.json | 新谱输出 easingType、带修订号的场景路径及可选 maker/project.json。旧包先在副本迁移 |
| 旧实现对类型和轨道取并集 | 2.4.190 取交集，两个列表都空才全部恢复 |
| 旧样本含毫秒 duration 或标题字段 | 仅在已确认旧含义时按 BPM 顺序转换为拍长，不把原字段一起写出 |
| 编辑器草稿含 eventType、frames、motions、布局或分组 | 交付 effectType 事件流；分区数据与运行数据分开 |
| 来自 2.0 的 tick、显示名、旧音符编号 | 不当作 3.0 原生字段直接复用。按 ChartStorage.convertRhythmc2ToRhythmc3 与实际 BPM、场景绑定重新核对 |

## 源码核对入口

基线为本地 Maker 2.4.190 的 ab1c844。源码从工程根的 `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/` 开始，回归从 `src/test/java/cn/qingtianxiaoyu/rhythmcmaker/` 开始。先看导出边界，再看读取、参数校验和正式播放。避免用 UI 默认值代替文件规范。

- 文件、时间和场景查 MakerProjectRegression、ChartImportRegression、ScenePackageRegression。
- 音符、轨道和播放查 NoteEditingRegression、HoldPlaybackRegression、TrackEditingRegression、TrackPointRegression、TrackTempoRegression、StageEntranceRegression、PlaybackFlowRegression、NoteDistanceRegression、NoteMotionRegression。
- 特效查 EffectClipsRegression、TextMotionRegression 和 StudioPlaybackRegression。规则变动时只复核受影响的路径，普通制谱不触发模组发布。
