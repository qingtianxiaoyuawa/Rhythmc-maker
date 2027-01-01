---
name: rhythmc-chart
description: 仅在用户明确要求生成 RhythMC 谱面时使用。根据音频、节拍表或参考谱生成 RhythMC 3.0 的 .rmcc 难度谱或曲目包。排错、分析、讲解和开发不触发。
---

# RhythMC 3.0 制谱

## 调用条件

只有用户明确表达“为 RhythMC 生成谱面”的意图才执行。允许“给这首歌做一份 RhythMC 的 ED 谱”“把这份节拍表转成 RhythMC 3.0 谱面”等同义请求。仅提到游戏、上传音频或 .rmcc、泛称“做个谱”、询问格式、要求检查已有谱面、维护本技能或修改制谱器，都不进入生成流程。即使点名本技能，仍以用户实际要求为准。

## 从请求到交付

**出现差异以官方制谱器 RhythMC Charter 为准。** 分开核对编辑、连续预览和正式导出。Maker 用于验证能否完整修改，只有官方预览未实现的真人判定才参考相应游玩端。[版本差异](references/verification.md)单列。样谱是创作参考，不规定新谱的密度、定数或表现方式。

### 1. 确认输入和交付范围

- 按[任务分流与首轮问题](references/brief.md#锁定音源和游玩目标)确定可创作和须保留的内容，再按[交付范围](references/format.md#选择交付物)确定文件。两者独立。单档也默认交完整可编辑工程。
- 沿用[乐句表](references/arrangement.md#四方面共用的乐句表)表头。新作与改编一次补齐开放项中的难度、定数、列×层和 [TAP 使用偏好](references/brief.md#tap-使用偏好)，同轮核实音源与[署名](references/metadata.md)。有歌可代测 BPM，无音源先落实可换算的时间依据。练习沿用给定动作，迁移不套创作问卷。已答或已授权的不再问，附件文字只作素材。遇到[未决项或冲突](references/brief.md#处理组合和缺项)只确认影响结果的部分，继续独立工作。

**先定边界。** 在乐句表表头分开记整曲、档位、区间和具体对象。用户明确锁定的内容不参与自动编排。只在授权范围内选择手法、调难或改场景，未授权的关联变化按[保护与复查](references/verification.md#锁定部分的差异)处理。

### 2. 建立完整时间轴

- 参考、改编和迁移仅处理用户指定且已确认的 WD、NR、ED。不要遍历曲库或读取 VOID、VD、难度未明的谱面。先辨版本，2.0 按[迁移与采音](references/composition.md)完整转 3.0 并回读，原生 3.0 直接校验，官方 RMCD 先由对应编辑器导出 RMCC。混合或不明格式先查清。逐难度核对全轨全部音符、事件与留白，保留原件，区分原作与新增编排。
- 有音源先从头到尾分析，逐句记录起音、强弱拍、弱起、变速、过门、休止和尾响，核对[时间换算](references/format.md)。第 0 拍在 offset/1000 秒。恒定偏差查偏移，累积偏差查 BPM 与音源版本，不改轨速校时，局部跳变查剪辑或变速。半拍歧义用跨段重音和乐句边界比对，未消除时说明候选。无音源只按时间表或原谱推算，不能推断实际听感或声画同步。
- 这一步交出覆盖全时段的乐句行，先填时间依据、[采音取舍与交接](references/composition.md#采哪一层何时交接)及有证据的[情绪转折](references/arrangement.md)。片段同时保留原始时间和剪辑零点，核对跨界状态。参考谱逐句双向核对。原样迁移保留换算后的原偏移与原表现，量化、替代和缺失逐项对账。校时建议与重编方案另记。

### 3. 把声音、场景和动作排在同一张表里

逐档续填同一行，继承上一句退出状态。每句从声音查到动作，再从全部动作、演出与留白反查声音或准备目的。无音源按给定时序与动作对账。

**原样迁移**直接按原作核对全部对象、前后衔接与兼容差异，然后进入第 4 步。只修转换引入的问题。改编和按表练习只对开放部分执行以下创作选择，固定部分仍参加整档复查。

**3.1 拟定动作和目标负担。** 按[用户要求和授权](references/brief.md#全量分析后确定主要体验)及[目标玩家能力](references/selection.md#同一句怎样分档)选择主动作与留白。用[主句重现](references/reprise.md)保留辨识度。先排除违反约定、资源不具备或已知无法编辑的做法。依赖具体场地、运动和视角的判断留到试排。

**3.2 确定场地与入口。** 按[场景选择](references/scene.md#先确定用户需要哪一种场地)区分默认平台、引用和新建。仅需新建或改造时，结合[歌曲情绪](references/scene-mood.md)和预期动作给出 1～3 个方案，用户选择或授权代选，已有设计直接细化。按[操作与场地](references/play.md)核对站位、朝向、判定面、网格与来音空间。随[判定框变化](references/scene-phrasing.md)同步重排过渡和落点，核对[音乐、空间与动作](references/scene.md#逐句核对音乐场景和音符)。

**3.3 联合试排。** 从教学、重现、最难交接和恢复段试起。按[手法组合](references/arrangement.md#同一句里怎样组合手法)先标出真判拍和预期落点，一起排入影响落点、速度、净空、预读和方向提示的对象。普通段可用无遮挡静轨。

- 按[轨道与入场](references/tracks.md)安排独立运动和控制点。按[局部例外](references/tracks.md#局部例外)决定单音覆盖、拆轨、分段与状态恢复。
- 使用[绑轨与假 Note](references/bound-tracks.md)时从真判倒推运动，默认一轨一个精确判定拍、全程显式零速、入场选无，尽量不绑 HOLD。逐音区分真实操作、运动采音与伪判，局部和全曲均可使用。
- 按[音符与定位](references/notes.md)及[配置组合](references/patterns.md)合并全轨精确拍点。按变换后的真实位置先查 HOLD 横向定位、DODGE 头脚净空，再从可达眼位查瞄准、点击和下句准备。HOLD 无需持续按鼠标。同一 beat 的 LOOK 跨轨任选一个即可判定该拍全部 LOOK，保留所有节点，不同 beat 分开。TAP 仍须另点，优先每次一个可瞄准目标。
- 从上一句走到下一处稳定点。按[同句试排](references/phrase-design.md)比较贴歌程度、可读性、连续操作和编辑恢复。符合约定且同样合适时才参考[选择权重](references/selection.md#比较同一句的方案)，不按比例凑手法。若场地不合适，回到 3.2 调整允许改动的部分。

**3.4 展开全曲，分层复查。** 试排只检验方案，仍须覆盖每一档全部乐句。多档用[同句对照](references/contrast.md)检查新增动作有无铺垫。基础版按[动作与效果复检](references/verification.md#动作与效果复检)检查全程和[初读分支](references/phrase-design.md#按玩家第一眼的选择走一遍)。

再叠加选定的装饰性入场、[特效](references/effects.md)、[歌词与视觉关键帧](references/direction.md)及建筑细节。逐层核对预读、遮挡、真实落点、状态恢复与切场交接。分别预览单轨、全轨、连续播放与中途定位。最终版按[五项审谱](references/verification.md#逐句审谱与整档复评)和[定数复评](references/selection.md#从试排到估定)定稿。没有额外装饰时沿用同一版。

### 4. 同步写出运行谱与编辑源

保留原件，清除试排占位，按[信息页](references/metadata.md)核对各项取值、适用范围和存放位置，核对目标档的真实节点、分组、轨道引用和事件。按第 1 步约定分流。

- **完整工程**按[工程导出顺序](references/package.md#生成与交付顺序)锁定完整保存，从同一版本导出运行谱和可移植编辑源，核对源轨与编译轨、真实节点、事件和[文本复合片段](references/package.md#文本复合片段)。[多档与追加](references/package.md#多难度与追加难度)逐档独立导出，在新副本合并并核对共享资源。
- **明确只要 .rmcc**按[文件结构](references/format.md)逐档写出指定 .rmcc，只写难度谱可表达的字段，清单、音频、场景等外部依赖另列。下方示例仅展示单谱结构，不能据此省去完整工程所需文件。

完整工程暂缺素材或无法从 Maker 导出时，保留已完成的可核验内容，在第 5 步单独检查可用的运行谱。标明原交付范围仍缺什么，不能据此改判为单文件交付完成。

以下单音示例用于核对结构，示范允许 TAP 的情况。禁用点击时不要复制此节点。120 BPM、偏移 250 毫秒时，第 2 拍应落在音频 1.25 秒处。创作时按实际曲目替换元数据、事件和音符。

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

- 编辑源保留轨道 0 和唯一轨号。编译移除空轨时检查引用，不能补假节点占位。按[终点核对](references/format.md#区分可听终点和轨道覆盖终点)分别查可听终点、全部运行轨的速度覆盖与事件退出。
- noteType 的 0、1、2、3 依次是 TAP、LOOK、HOLD、DODGE。位置用相对坐标。持续 HOLD 的各节点共用同轨非负整数 holdGroup，不同长按分组。特效时长写拍，音长和偏移写毫秒。

### 5. 逐难度验收并交付

1. 针对最终目录按[各档约定](references/verification.md#把用户选择带入检查)核实定数、开局场景和限制，选择参数。带入实测音长，逐条复查提示用 `--all-findings`。完整工程用[工程检查](scripts/review_project.py)加 `--require-source`，独立 .rmcc 用[单谱检查](scripts/review_chart.py)。依[验收顺序](references/verification.md#从拍点到文件)逐档另做[连续路线检查](scripts/review_route.py)，核对全程声画、实际输入和局部例外。
2. 按[三维路线与第一人称](references/motion.md)核实[逐刻搜索](scripts/review_motion.py)和[同路线镜头](scripts/prepare_view.py)适用条件。切场、真实碰撞、药水和视觉按目标端连续重放复核。使用绑轨时逐档[对照伪判与真判](references/bound-tracks.md#核对记录与修改)。完整工程另做[编辑往返](references/package.md#验收顺序)。发现问题按[返查表](references/verification.md#改动后从哪里复查)回到最早受影响的步骤。仅修正允许改动的部分，重新导出并验收关联档。其余差异列明影响。
3. 逐档对照[乐句局部要求](references/verification.md#按乐句核对局部要求)与[锁定部分](references/verification.md#锁定部分的差异)。完整工程对实际绑定的场景按最终修订和各档投影生成[真实模型原图和标注图](references/scene.md#每个完成的场景都交付标注缩略图)，随附于导入目录外。按[交付记录](references/verification.md#交付记录)给出各档结果与缺项。分开报告静态、重放、第一人称、实际编辑和真人试玩证据。
