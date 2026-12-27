---
name: rhythmc-chart
description: 仅在用户明确要求生成 RhythMC 谱面时使用。根据音频、节拍表或参考谱生成 RhythMC 3.0 的 .rmcc 难度谱或曲目包。排错、分析、讲解和开发不触发。
---

# RhythMC 3.0 制谱

## 调用条件

只有用户明确表达“为 RhythMC 生成谱面”的意图才执行。允许“给这首歌做一份 RhythMC 的 ED 谱”“把这份节拍表转成 RhythMC 3.0 谱面”等同义请求。仅提到游戏、上传音频或 .rmcc、泛称“做个谱”、询问格式、要求检查已有谱面、维护本技能或修改制谱器，都不进入生成流程。即使点名本技能，仍以用户实际要求为准。

## 按任务查规则

基于本工程发布版 Maker 2.4.190（`ab1c844`）的导出、导入与播放源码。以目标版本为准。下列文件里的编辑器限制用于保证可编辑性，播放观察只描述 Maker。

1. 每次生成先读[曲目与时间](references/format.md)、[音符和长按](references/notes.md)及[轨道、缓动和入场](references/tracks.md)。
2. 有特效、初始状态或场景时查[特效全表](references/effects.md)。交付带场景或可恢复编辑状态的工程时另读[场景和工程包](references/package.md)。
3. 按[检查清单](references/verification.md)核验，并对照其中的跨 BPM 示例。文档与实际实现冲突时，核查所列源码和回归用例，向用户说明差异。

先确定用户要单个难度谱还是完整曲目目录。以用户指定的音频版本、节拍表、难度与范围为准。只有歌名且找不到对应音源或拍点时，请用户提供音频或时间表。示例练习谱可以直接按指定 BPM 和小节数创作。

## 对拍与编排

1. 在本机分析音频，标出第一拍、乐句、强拍、过门与变速点。对照开头、中段和结尾的起音。整体偏移优先校正 offset，随时间累积的误差优先核对 BPM 和变速点。说明估算值。
2. 第 0 拍对应音频时间 `offset / 1000` 秒。每段用 `拍差 = (音频秒数 - 该段起始秒数) × BPM / 60`，再加该段起始拍。累加各段时长，避免重复加偏移。参见 [播放坐标](../../../src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/playback/PlaybackCoordinates.java)。
3. 选一条清晰的节奏或旋律作主线，让重复乐句沿用可辨识的手型，在句尾做变化。低难度优先保留主重音与休止，高难度再加入切分、弱拍与空间移动。检查密集段的移动距离、持续按压期间的冲突和闪避后的回位时间。

## 写出谱面

按 [Rhythmc3Exporter.java](../../../src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/Rhythmc3Exporter.java) 的 `writeChart` 和 `trackJson` 生成 UTF-8 JSON。WD、NR、ED、VD 分别使用 `world.rmcc`、`nether.rmcc`、`end.rmcc`、`void.rmcc`。勿把难度谱写入 Maker 存档中的 `chart.rmcc`。

以下单音示例用于核对结构。120 BPM、偏移 250 毫秒时，第 2 拍应落在音频 1.25 秒处。创作时按实际曲目替换元数据、事件和音符。

```json
{
  "meta": {
    "charters": ["Unknown"], "level": 1, "offset": 250, "uid": 0,
    "initialArena": "", "comments": [], "bpms": [{"beat": 0, "bpm": 120}]
  },
  "i18n": {},
  "tracks": [{
    "id": 0,
    "speedEvents": [{"startBeat": 0, "endBeat": 10, "startValue": 1, "endValue": 1, "easingType": 0}],
    "xTransformEvents": [], "yTransformEvents": [], "zTransformEvents": [],
    "xRotateEvents": [], "yRotateEvents": [], "zRotateEvents": [],
    "xScaleEvents": [], "yScaleEvents": [], "zScaleEvents": [],
    "notes": [{"noteType": 0, "beat": 2, "pos": [0,0,0], "scale": [1,1,1], "rotation": [0,0,0]}]
  }],
  "effects": []
}
```

- 保留轨道 0，各轨 ID 唯一。默认匀速事件从 0 拍延伸到曲尾拍与末音后 8 拍中的较大值。通道键见 [TrackEventChannel.java](../../../src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/playback/TrackEventChannel.java)。
- `noteType` 的 0、1、2、3 分别表示 TAP、LOOK、HOLD、DODGE。位置使用相对坐标，勿把编辑器世界高度或时间轴 Z 写进 `pos`。同一条长按的各节点共用非负整数 `holdGroup`，不同长按分组。按 [ChartStorage.java](../../../src/main/java/cn/qingtianxiaoyu/rhythmcmaker/chart/ChartStorage.java) 的 `importRhythmc3Track` 核对回读。
- 完整曲目包含 `manifest.yml`、真实的 `audio.<原扩展名>` 与难度谱。场景引用使用稳定 ID 并核对 `arenas/<ID>.r<修订号>.rma`。无场景时留空初始场景。缺少音源时只交付可生成的谱面并说明缺项。特效时长写拍数，歌曲长度和偏移写毫秒。

## 交付前检查

在新路径生成，保留原谱和素材。回读文件，核对正数 BPM、递增变速拍点、各轨音符按拍排序、有限三维向量、长按分组、同位重复音及越出音频的判定时间。按拍点反算首音、变速前后与末音的秒数并对照音源。报告输出路径、难度、音符数、BPM、偏移及尚未实测的内容。只有实际导入或试玩后才能报告对应结果。
