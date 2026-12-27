# RhythMC 3.0 特效事件

## 写入边界

每项使用 `{"effectType":"MESSAGE","beat":4,"properties":{"contents":["&b准备"]}}`。beat 是非负有限绝对拍。稳定排序，同拍按预期执行顺序写，保留有意重复事件。类型用大写，分支的 type 放在 properties 中。下表列出当前注册的 18 类。除标为可选的字段外，生成时都显式写出。

**单位检查优先于参数面板默认值。** EffectParameterSchema 与 EffectParameterCodec 描述编辑数据。写文件还要经过 Rhythmc3EffectTiming.write。直接生成 .rmcc 时采用转换后的字段。

- 只有 EFFECT、HOLOGRAM、TEXT_DISPLAY_SYNC_TRACK、TIME 可在 properties 写 durationBeats，范围 (0,1000000]。不需要时间时省略，不能写 0。前三者在编辑器以毫秒保存，31536000000 是省略时长的内部哨兵。TIME 自身以游戏刻表示时刻，过渡长度以拍表示。
- TITLE 必须同时有 fadeInBeats、stayBeats、fadeOutBeats，各为 [0,1000000] 的有限数。其他事件均不能含这三项。按淡入、停留、淡出顺序推进起拍，再逐段转毫秒，跨 BPM 时尤其重要。三段对应的毫秒总和不能超过 2147483647。正拍长转毫秒要避免舍入为零。
- 新版导入拒绝 properties 中的 duration、fadeIn、stay、fadeOut。不要把 Maker 草稿、编辑器帧或 durationTicks 写进成品。不要用所有事件通用的 endBeat。
- Vec3 表示 3 个有限数，分量在 float 范围内。RGB、RGBA 各为 3、4 个 0～255 整数，顺序红绿蓝、最后透明度。布尔值用 true/false。id 和 arena 必须为非空白字符串。ID 对大小写敏感，按创建、更新、解绑、移除追踪，避免不同对象共用同一 ID。

## 注册事件与字段

| effectType | properties | 编排与生命周期 |
|---|---|---|
| HOLOGRAM | id、location: Vec3、contents: 字符串数组，可选 durationBeats | 相对判定中心，常用 [0,1.5,0]。内容逐行显示。省略时长时安排移除 |
| REMOVE_HOLOGRAM | id | 指向已有全息文字，结束后勿再引用 |
| TITLE | title、subtitle 为字符串，另有三段拍长 | 副标题可为 ""。淡入和淡出总和不超过标题总长 |
| FIREWORK | locations: Vec3 数组、colors 和 fadeColors: RGB 数组、type、flicker 和 trail 两个布尔值 | 每个相对位置发射一次。type 选 BALL、LARGE_BALL、STAR、BURST、CREEPER；建议至少一个位置和起色，fadeColors 可为空 |
| TIME | time: 非负 64 位整数，可选 durationBeats、direction | 对 24000 取模。省略长度立即切换。渐变从当前时刻沿 CLOCKWISE（默认）或 COUNTERCLOCKWISE 按拍线性推进，允许跨午夜 |
| EFFECT | effectId: 1～33 整数、amplifier: 非负 32 位整数，可选 durationBeats | 0 为一级，Maker 播放夹至 0～255。省略拍长表示持续至清除，需规划结束 |
| CLEAR_EFFECT | 可选 effects: 非空正整数数组 | 只清指定效果用 {"effects":[1,3]}，清全部谱面施加的效果用 {}。显式 [] 校验失败 |
| WEATHER | weather: CLEAR、DOWNFALL、THUNDER、SNOW | 文件写 DOWNFALL，Maker 内部为 RAIN。UNSET 表示未配置，播放忽略；恢复晴天应明确写 CLEAR |
| ARENA | arena: 已附场景稳定 ID | [引用与修订号](package.md)须匹配。正式切景会清隐藏筛选，需要时在切景后再写 HIDE_NOTES |
| HIDE_NOTES | noteTypes: TAP、LOOK、HOLD、DODGE 的字符串数组；tracks: 非负 32 位轨道 ID 数组 | 每项整体替换前一筛选。两项非空取交集，仅一项非空按该项，两项均空恢复全部。只改显示，不删除音符 |
| GLOW_COLOR | color: 下列发光色之一 | 改音符发光色，持续至后续覆盖 |
| JUDGE_FRAME_COLOR | color: 场景调色板键 | border 恢复边框材质。自定义键与当前场景核对，见下文 |
| MESSAGE | contents: 字符串数组 | 每项一条聊天消息 |
| TEXT_DISPLAY | id、text: 字符串、position、rotation、scale 均为 Vec3 | 创建并设初姿。常用 [0,1.5,0]、[0,0,0]、[1,1,1]。寿命用移除事件控制 |
| TEXT_DISPLAY_EFFECT | id、type 及对应分支字段 | 同一事件只表示一类修改。见下一表 |
| TEXT_DISPLAY_SYNC_TRACK | id、track: 非负 32 位整数，可选 durationBeats | 绑定现有轨道的姿态。跟随期间手写姿态可能被覆盖，独立运动前先解绑 |
| TEXT_DISPLAY_DESYNC_TRACK | id | 解除轨道跟随，实体仍存在。需要指定位置时再发变换 |
| TEXT_DISPLAY_REMOVE | id | 结束实体，并清理跟随与姿态状态 |

发光枚举为 BLACK、DARK_BLUE、DARK_GREEN、DARK_AQUA、DARK_RED、DARK_PURPLE、GOLD、GRAY、DARK_GRAY、BLUE、GREEN、AQUA、RED、LIGHT_PURPLE、YELLOW、WHITE。初始状态只接受[其中 14 种](format.md)。

判定框名称去首尾空白转小写后匹配 `[a-z0-9][a-z0-9_-]{0,23}`。标准键为 white、orange、magenta、light_blue、yellow、lime、pink、gray、light_gray、cyan、purple、blue、brown、green、red、black。场景自定义表优先，缺失的标准键用对应混凝土，其他未匹配的键回退边框。border 是保留名。

### TEXT_DISPLAY_EFFECT 的六个分支

| properties.type | 同层必填值 | 注意 |
|---|---|---|
| TEXT | text 字符串 | 空文本会隐藏，不等于移除 |
| SHADOW | shadowed 布尔值 | 控制文字阴影 |
| OPACITY | targetOpacity，0～255 有限数 | 播放转整数，建议整数。0 隐藏、255 不透明 |
| BACKGROUND_COLOR | color 为 RGBA | 透明底明确写 [0,0,0,0]，勿用 ARGB 打包整数 |
| LINEAR_TRANSFORMATION | position、rotation、scale 三个 Vec3 | 每次发完整姿态，不传 durationBeats。位置相对判定中心，各轴直接相加；旋转按下文处理 |
| GLOWING | glowing 布尔值 | 控制实体发光 |

新文本用 T00001 起，全息文字用 H00001 起，顺序寻找未被创建、引用或移除占用的编号。编辑器分配范围 00001～99999。用户既有合法 ID 直接保留。位置取场景判定中心，未定制时常见中心 (200.5,66,−1.5)，勿把该中心再写入 position 或 location。文本的 Z 与中心相加，区别于音符的深度方向。

**角度差异**。参数标签把 LINEAR_TRANSFORMATION.rotation 标为弧度，EffectClipFrames 的编辑曲线也用弧度。但带 degreeTransforms 的编译分支会转成度，Maker 的 setTextDisplayPose 对输入调用 Math.toRadians。直接为此版 Maker 写创建和变换事件统一用度。转旧草稿前确认单位，禁止重复转换。外部服务端的解释需另验。

### 药水编号

| ID | 名称 | ID | 名称 | ID | 名称 |
|---:|---|---:|---|---:|---|
|1|speed|12|fire_resistance|23|saturation|
|2|slowness|13|water_breathing|24|glowing|
|3|haste|14|invisibility|25|levitation|
|4|mining_fatigue|15|blindness|26|luck|
|5|strength|16|night_vision|27|unluck|
|6|instant_health|17|hunger|28|slow_falling|
|7|instant_damage|18|weakness|29|conduit_power|
|8|jump_boost|19|poison|30|dolphins_grace|
|9|nausea|20|wither|31|bad_omen|
|10|regeneration|21|health_boost|32|hero_of_the_village|
|11|resistance|22|absorption|33|darkness|

CLEAR_EFFECT 的校验仅检查正整数范围，生成时仍限定为上表有效 ID。旧名迁移可能将未知项回退到 1，避免用字符串赌映射。

## 事件编排和恢复

```json
[
  {"effectType":"TEXT_DISPLAY","beat":4,"properties":{"id":"T00001","text":"&b星光","position":[0,2,0],"rotation":[0,0,0],"scale":[1,1,1]}},
  {"effectType":"TEXT_DISPLAY_EFFECT","beat":4,"properties":{"id":"T00001","type":"BACKGROUND_COLOR","color":[0,0,0,0]}},
  {"effectType":"TEXT_DISPLAY_SYNC_TRACK","beat":4,"properties":{"id":"T00001","track":0,"durationBeats":2}},
  {"effectType":"TEXT_DISPLAY_EFFECT","beat":6.5,"properties":{"id":"T00001","type":"LINEAR_TRANSFORMATION","position":[0,2.5,0],"rotation":[0,0,15],"scale":[1.2,1.2,1.2]}},
  {"effectType":"TEXT_DISPLAY_REMOVE","beat":8,"properties":{"id":"T00001"}}
]
```

- 同拍先创建，再发初始阴影、背景、透明度、发光等修改，最后绑定。绑定使用轨道平移、旋转与缩放，不叠加音符行程。跟随到期不等于移除。文本样式可用 & 色码与格式码、<#RRGGBB>，Maker 支持 <#起色>文本</#终色> 渐变（两色均替换成六位十六进制）。在目标端验证样式支持。
- 编辑器长条 TITLE、HOLOGRAM、TIME、EFFECT、TEXT_DISPLAY 在交付前展开成事件。长条长度须为正。标题中途换字用新 TITLE，淡入归零、保留剩余时长，不在淡出段内换字。全息文字变化可同拍先移除再创建。药水变化按剩余长度重发或在尾部按 ID 清除。文本空间变化按采样拍写完整变换，动画草稿、motions、frames 和编辑分组不代替运行事件。EffectClipFrames 的曲线采样取 ceil(拍长×16)，至少 1，超过 512 拍需分段，单长条编译上限 8192 个事件。
- 中途定位时，历史 MESSAGE 和 FIREWORK 不重放，TITLE 只恢复剩余部分，世界时间、天气、场景、发光、边框和隐藏筛选取对应最近状态。药水按施加与清除折算，文本按 ID 重建创建、修改、跟随和移除。验证开头、跨事件跳转和正常收尾，避免悬空更新、到期后重现、状态泄漏。
- 兼容读取 effectType、eventType、type，CHANGE_ARENA 归一为 ARENA。新谱只写 effectType。旧 text、单值 scale、分散 xyz、数字音符类型等需按 EffectParameterMigration 迁移。去掉 viewRange、previewRange、displayRange、rhythmcPreview、previewTag、entityTags、arenaPath 等预览属性。ACTIONBAR 会被明确拒绝。未知事件可能绕过字段校验而播放忽略，不将其当成可生成类型。

核对 chart/Rhythmc3EffectTiming、common/chart/Rhythmc3EffectCodec、common/effect/parameter 下的 Schema、Codec 和 Migration、HiddenNoteFilter、WeatherOptions、editor/EffectClips、EffectClipFrames、TextMotion、common/text/EffectTextFormatter、chart/playback/TimeFade、client/playback 的状态恢复代码及 RhythmcMaker.playTrackEffect。
