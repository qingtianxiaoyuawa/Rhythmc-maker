# 轨道、缓动和音符入场

## 轨道结构

每条轨道写唯一非负整数 id、notes、下列十个事件数组，按需加 noteAnimation。轨道是独立运动层，车道是同一层的空间格。多个 x 坐标可共用一条轨道。轨道 0 始终保留，额外轨道可以只负责文本运动。没有需求时只生成 0 轨。

| 类别 | 事件键 | 初值与单位 |
|---|---|---|
| 流速 | speedEvents | 默认 1 倍，独立于 BPM |
| 平移 | xTransformEvents、yTransformEvents、zTransformEvents | 0 格 |
| 旋转 | xRotateEvents、yRotateEvents、zRotateEvents | 0 度，XYZ |
| 缩放 | xScaleEvents、yScaleEvents、zScaleEvents | 1 倍 |

Maker 轨道管理最多 64 条，名称至多 48 个字符，不含控制符，空名展示 Track + ID。轨名、活动轨、下一编号放工程分区，不写到运行时事件。删除前先切走活动轨，默认轨、最后一轨和仍被特效引用的轨道不能删除。复制音符要同步重建 ID 与组归属。查引用要包括 track、trackId、tracks、trackIds 和 track-ids。

## 事件段与求值

```json
[
  {"startBeat":0,"endBeat":4,"startValue":0,"endValue":1,"easingType":3},
  {"startBeat":4,"endBeat":8,"startValue":1,"endValue":0,"easingType":3}
]
```

这组段用作 xTransformEvents 时先向正 X 移一格再返回。每个通道分别按 startBeat 排序。生成时明确写五项。兼容导入先读 easingType，缺失才读 easing。

- 编辑器限制为 0 ≤ startBeat ≤ endBeat ≤ 1000000，起止值均有限且绝对值 ≤10000，缓动 ID 为 0～33 整数。每通道原始段最多 2048。可以首尾相接，禁止同起拍或区间重叠。普通连续曲线相接处数值相等，瞬跳才让前段终值与后段初值不同。
- 控制点模式最多 4097 点。首点固定 0 拍且不跳变；每段由左点出值到右点入值，曲线属于左点，末点同值零长度，导出延伸到曲尾。点分母标记 0～1000、跳变、控制点布局只属于编辑器。已导入的重叠旧通道保持不变时可原样带过，转点可能丢信息。
- 非速度通道在首次事件前用默认值，段内为 startValue+(endValue−startValue)×E(t)，t 是段内归一进度。段末及空隙保持上一个终值，零长度段立即取终值。旧重叠段取最早仍活动的段，无活动时取最后开始段的终值。
- 速度段按曲线积分。缺省整条速度通道按 1 倍处理。显式速度段之前按首段起值外推；裸 RMCC 的有段通道在空隙或末段后没有新路程，重叠部分相加，零长度没有面积。Maker 的 unitSpeedInGaps 会为新编曲线补 1 倍，点模式末点保持末值。新谱最稳妥的做法是从 0 拍连续写满速度至[导出终点](format.md)，停顿、反向才有意使用零或负值，检查重新出现和可见性。
- 速度按音源秒积分，每段在 BPM 变化处再切分；路程 = 20 × 玩家流速倍率 × ∫speed(b)×60/BPM(b) db。普通倍率 1，客户端范围 0.1～5。120 BPM 时 1 倍匀速每拍 10 格，240 BPM 时每拍 5 格。不要用旧版编辑器每拍格数来算正式播放距离。

## 全部缓动

下表三列依次为 In、Out、InOut。0 是线性。t 在 [0,1] 内。用 TrackPlayback.easingProgress 的实现重现曲线，不把其他软件的枚举序号直接拷入。

| 曲线 | In | Out | InOut |
|---|---:|---:|---:|
| Sine 正弦 | 1 | 2 | 3 |
| Quad 二次 | 4 | 5 | 6 |
| Cubic 三次 | 7 | 8 | 9 |
| Quart 四次 | 10 | 11 | 12 |
| Quint 五次 | 13 | 14 | 15 |
| Expo 指数 | 16 | 17 | 18 |
| Circ 圆形 | 19 | 20 | 21 |
| Back 回拉 | 22 | 23 | 24 |
| Elastic 弹性 | 25 | 26 | 27 |
| Bounce 弹跳 | 28 | 29 | 30 |

31 全段保持起值，到终点切换。32 起点后立即跳终值。33 在 t≥0.5 时跳终值。三种速度积分分别对应 0、t、max(0,t−0.5) 的归一缓动面积。Back、Elastic 可能越过端值，尤其要检查缩放穿零、反向和移出视野。

## 空间变换和可见性

1. 在当前播放拍求轨道姿态。局部位置 u=pos+入场偏移，行程 D 是从当前拍至音符拍的带符号路程。先构造 (u.x×Sx,u.y×Sy,D+u.z×Sz)，经轨道 XYZ 旋转后加轨道平移得到 q。轨道缩放 Z 不乘 D。
2. 对场景判定中心 C，展示中心是 (Cx+qx,Cy+qy+h,Cz−qz)，HOLD 的 h=−0.5，其他为 +0.5。实体姿态是轨道旋转乘以音符角度加入场角度后的 XYZ 旋转，缩放逐轴乘轨道、音符、入场三项。
3. 常规显示深度 D+pos.z×Sz，近端 TAP/LOOK 为 0、HOLD 为 1、DODGE 为 −2，含近端不含远端。正式出现距离默认 25 格，可设 10～50 格。超过判定时间 0.220 秒停止显示。舞台预览有入场动画时可扩至 128 格，勿据此估算正式可见时长。显示距离、玩家倍率与插值均不写入谱面。

## 入场预设

根 noteAnimations 是名称到定义的映射，最多 128 项。键匹配 `[A-Za-z0-9._-]{1,64}`。即使使用内置名称也要一并写定义。下面分别取根、轨道、单音的字段，勿将三层混写。

```json
{"noteAnimations":{"drop":{"positionOffset":[{"at":0,"value":[0,2,0],"easingType":0},{"at":1,"value":[0,0,0],"easingType":5}],"scaleMultiplier":[{"at":0,"value":[0.6,0.6,0.6],"easingType":0},{"at":1,"value":[1,1,1],"easingType":5}]}}}
```

```json
{"noteAnimation":{"preset":"drop","startOffsetBeats":-2,"durationBeats":1,"hideBeforeStart":true}}
```

```json
{"animation":{"delayBeats":0.25}}
```

- positionOffset、rotationOffset、scaleMultiplier 至少一个非空。每个启用的通道 2～64 帧，at 从 0 严格递增到 1。value 为有限三维向量，缩放非负。末帧位移和角度必须归零，缩放必须 [1,1,1]。段缓动用**右帧** easingType，范围 0～33。
- 轨道绑定的 preset 必须已定义。默认 startOffsetBeats=−4、durationBeats=1、hideBeforeStart=true。提前量 L=−startOffsetBeats，需 L≥持续拍数>0。单音 disabled=true 跳过入场，delayBeats 非负，默认 0。实际起拍=音符拍−L+min(延迟,L−持续拍数)。上述三种拍长参数可读取 num/den 对象，生成优先用数值。动画只改变显示，到结束时回归原始姿态。
- 内置 pop 从零缩放到 1 用 23，drop/rise 从 y=+2/−2 与 0.6 倍复位用 5，spin 从 y 轴 180 度与零缩放复位用 8。grow 是旧版兼容预设。定义同名而内容不同须换名并同步引用。

核对 chart/TrackPlayback、PlaybackScore、NotePlaybackPose、NoteEntranceAnimation、playback/StageNoteFrame、EditorSpeedCoverage、TrackEventChannel、editing/ChartTrackRules、TrackPoints 与 Rhythmc3Exporter.trackJson。
