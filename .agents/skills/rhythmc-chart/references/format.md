# 曲目文件与时间轴

## 选择交付物

| 用户要什么 | 生成内容 | 是否可直接作为完整曲目导入 Maker |
|---|---|---|
| 单难度、片段、已有曲目追加难度 | 指定的 UTF-8 JSON 难度文件 | 单文件缺清单和音频，放回对应曲目再导入 |
| 可播放曲目 | 同一目录的 manifest.yml、audio.<扩展名>、至少一个难度文件、实际引用的场景包 | 支持。多难度时明确选择一个 .rmcc |
| 可恢复编辑状态的 Maker 工程 | 上述曲目和完整 maker/project.json 及四个分区 | 另查[工程与场景](package.md)，不能用空目录占位 |

WD → `world.rmcc`、NR → `nether.rmcc`、ED → `end.rmcc`、VD → `void.rmcc`。导入按文件名小写前缀识别 nether、end、void，其他回落 WD。新文件使用规范名。定数 level 与难度文件名独立，不能靠改文件名完成降难度。Maker 私有存档 chart.rmcc 不作为交付模板。

## manifest.yml

按 Rhythmc3Exporter.writeManifest 输出。下面的时间只适合 12 秒示例，交付前实测替换。

```yaml
name: "十二秒练习"
composer: "Unknown"
icon: NOTE_BLOCK
alias: ""
length: 12000
description: ""
song_id: 0
version: "1"
comments: []
player-alias: []
albums: []
default_locale: en-us
```

- name 必须非空。composer、alias、description、version 写字符串，comments 写字符串列表。icon 使用物品路径转大写，去除命名空间，缺省 NOTE_BLOCK。按 YAML 规则转义特殊字符，使用安全解析器回读。
- length 是音频秒数乘 1000 后四舍五入，导出限制 1～2147483647。实际导入读音频，必须可解码、有限且大于零。支持 mp3、flac、wav、ogg、m4a、aac。保留真实编码，勿靠改扩展名转换。
- 新建时 song_id、version、default_locale 等按照示例。基于既有曲目新增难度时保留原曲信息、标识、语言数据和其他难度，勿盲目套用默认值。
- 文件发现只查看歌曲根层。优先唯一的 audio.*，否则要求唯一可识别音源或手选。完整导入需要非空音频、manifest.yml 和难度谱。禁止把另一个音频版本的时长或前奏偏移照搬过来。

## 难度 JSON

入口见 [SKILL.md](../SKILL.md)。parseRhythmc3 硬性检查 meta.bpms 非空及 tracks 为数组。新谱显式生成下表字段，包括允许为空的对象或数组。数字写有限 JSON 数值，布尔值不加引号。

| 路径 | 类型及含义 |
|---|---|
| meta.charters | 字符串数组。Maker 取首项优先于清单 charter 或 author，未知用 Unknown |
| meta.level | 非负定数，允许小数。不要自设与难度名的强制对应表 |
| meta.offset | 带符号的毫秒整数，正值推迟第 0 拍 |
| meta.uid | 新建按导出器写 0 |
| meta.initialArena | 初始场景稳定 ID，无场景用空字符串。不是文件路径 |
| meta.initialState | 可选对象，未设置的字段省略，见下文 |
| meta.comments | 字符串数组。新建与清单对应，导入 Maker 主要读清单 comments |
| meta.bpms | 按拍升序的对象数组，每项有 beat 和 bpm。首项 beat 为 0 |
| meta.arenaRefs | 仅附有运行时引用的场景时写，见[场景](package.md) |
| i18n | 新谱用空对象。已有翻译不应丢失 |
| noteAnimations | 可选的预设名到定义的对象，见[轨道](tracks.md) |
| tracks | 轨道对象数组，包含轨道 0。每条轨道独立存 notes 与十个通道 |
| effects | 全谱事件数组，无特效写空数组。顺序有意义 |

开场状态示例为 `{"time":18000,"weather":"DOWNFALL","glowColor":"GOLD"}`。time 按 24000 取正模，日出、正午、日落、午夜分别是 0、6000、12000、18000。天气选 CLEAR、DOWNFALL、THUNDER、SNOW。glowColor 只允许 BLACK、DARK_BLUE、DARK_GREEN、DARK_AQUA、DARK_RED、DARK_PURPLE、GOLD、GRAY、DARK_GRAY、BLUE、GREEN、LIGHT_PURPLE、YELLOW、WHITE。事件颜色另有 AQUA 和 RED，别直接套进开场值。

## BPM 与时间

设第 i 段起拍为 bᵢ，速度为 vᵢ，起始秒数 s₀=0，sᵢ₊₁=sᵢ+(bᵢ₊₁−bᵢ)×60/vᵢ。

- 音频秒数 T(b)=offset/1000+sᵢ+(b−bᵢ)×60/vᵢ。逆算时先减 offset/1000，再按累计秒数定位分段。换速点本身使用新段。第一段可向前外推，生成音符仍用非负拍。
- 时长毫秒数为 round(1000×(T(b+d)−T(b)))。跨变速要分段，偏移相消。改变 BPM 后若要保留听感时间，按原时间反查新拍点，统一重算音符、轨道两端、特效及其结束点。若只保持拍号位置则保留拍点，复听变化。
- BPM 必须为有限正数。编辑器整表支持 1～2048 点，拍在 0～1000000 内，起始不可删，勿在曲尾之后新增。ChartTiming 排序后对相差小于 1e-9 的锚点保留后者，首项晚于 0 时向前补齐。编辑时还会按约 1e-6 判重。新谱直接消除冲突，不靠回退。
- 编辑器分格为每拍 1～32 份，独立于拍号。quantizeBeat 候选分母 1～32，按秒误差最小选取，同误差先小分母再较早拍。EditorBeat 可表示分母 1～1000、分子从 0 至分母减 1 的非负带分数，拍值上限 1000000。常规 RMCC beat 写数值，不写带分数文本。保留原谱有意的微偏移。
- 导出器的轨道延伸拍取 max(8、用未扣 offset 的音频总秒数反算的拍、末音拍+8)。歌曲可听终点则先扣 offset。不要把延伸区填成额外可判定音符。

源码索引以 `src/main/java/cn/qingtianxiaoyu/rhythmcmaker/` 为根。核对 chart 下 Rhythmc3Exporter、Rhythmc3Files、ChartStorage.parseRhythmc3、Rhythmc3InitialState、ChartTiming、PlaybackScore 和 editing/ChartTempoEdit。
