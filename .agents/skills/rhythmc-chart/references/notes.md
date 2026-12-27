# 音符和长按

## 文件层

音符放在所属轨道的 notes 数组里，归属由外层轨道 id 确定。每个真实节点写 noteType、beat、pos、scale、rotation。holdGroup 只供成组 HOLD 使用，animation 仅作单音入场覆盖。不要写内部 UUID、time、trackId、sourceX/Y/Z、editorBeat、holdRole、visualOnly。

| noteType | 名称 | 编排与 Maker 行为 |
|---|---|---|
| 0 | TAP 点击 | 对齐清晰的打击点。与 LOOK 共用一类预听鼓声 |
| 1 | LOOK 注视 | 按视线移动组织旋律、交错音，给玩家留转向距离 |
| 2 | HOLD 长按 | 独立点不填组号，持续段使用同轨多节点。预听用压力板声，组有首尾边界 |
| 3 | DODGE 闪避 | 留出避让和回位空间，Maker 不发普通击打音 |

这四类是全部导出类型。HOLD_GROUP 是编辑器状态。预览命中声和可见区不能推导出服务器评分窗口、键位或连击分数。

## 位置、比例和旋转

- beat 是绝对拍点。按拍稳定排序，保留异位同拍；非有限值、负拍和越出目标歌曲的点在写出前修正。导入会跳过非有限拍并将负拍收至 0，不能依赖这种容错。
- pos 为轨道局部 [x,y,z]，以格计。[0,0,0] 为基准。x 居中，y 向上，z 是沿轨道的偏移，默认 0。更改 z 会改变接近深度和外观，不会改变判定拍。导出优先采用原始 sourceX/Y/Z，否则用编辑 x、y 减基准高度及 0。
- 编辑器网格的 laneCount 可选 1、3、5、7、9，默认 3；trackHeight 为 3～5，默认 3。半宽 w=(laneCount−1)/2。x 在 [−w,w]，非 HOLD 的 y 在 [0,trackHeight−1]，修改步进 0.05。新 HOLD 的 y 固定 0，导入特殊旧坐标先保留。默认三列是 x=−1、0、1，普通三层是 y=0、1、2。
- 编辑世界 y 基准为 HOLD 65、其余 66。世界块 z=−3−beat×divisionsPerBeat，块中心再加 0.5。这些坐标不写入 pos。导入时 pos 与 rotation 缺分量回退 0，scale 回退 1；生成时三项都写完整三维有限数组。
- scale 默认 [1,1,1]，编辑范围每轴 0.1～3、步长 0.1。rotation 默认 [0,0,0]，XYZ 角度制，每轴 −180～180、步长 0.5。围绕中心缩放与旋转。分数坐标、变换音符、视觉补块使用展示实体，检查旋转后包围盒与相邻音的遮挡。
- 上述编辑范围不等同于导入器拒绝条件。引用原谱时不要为对齐控件而一律裁剪或量化。正式播放坐标由[轨道姿态](tracks.md)决定。

## 长按

同轨的真实 HOLD 用 (轨道 ID, holdGroup) 分组。下面是一条从第 4 拍到第 6 拍的直线长按。

```json
[
  {"noteType":2,"beat":4,"pos":[-1,0,0],"scale":[1,1,1],"rotation":[0,0,0],"holdGroup":7},
  {"noteType":2,"beat":6,"pos":[-1,0,0],"scale":[1,1,1],"rotation":[0,0,0],"holdGroup":7}
]
```

- 组号为非负整数。新组可用已有最大值加 1。独立 HOLD 省略 holdGroup，内部默认 −1。不要使用 duration 或 endBeat 代替尾节点。不同轨道即使同号也不相连。
- 每组至少两个真实节点，唯一 HEAD 和 TAIL，首拍严格早于尾拍，所有成员拍有限且落在闭区间。导入按拍推断首尾，单成员有可能被标为 HEAD，无法组成可编辑完整组。需要弯折轨迹时保留有意义的真实中间节点。
- 编辑只直接改合法首尾，移动端点按原时间比例重新分配真实内点。复制组时换组号，反转时对换首尾，裁剪、删改、移轨必须保持整组完整，成组后不可单独改类型。HOLD 转普通音时恢复相对高度基准。
- 时间区间由最早及最晚真实节点决定。视觉补块从计分和导出剔除。每对节点取 L=(|scaleZ₁|+|scaleZ₂|)/2；若 L>0 且跨度减 L 至少 0.1 格，补块数为 clamp(ceil(跨度/L−1e−9)−1,0,256)。编辑用空间距离，播放用轨道行程加局部 Z 差的绝对值。不要把这些插值点当作真实音符交付。

## 撞位与手感

同轨区域生成器按 round(x×10⁶)、round(编辑世界 y×10⁶)、round(beat×10⁷) 判断占位，不因类型不同豁免。同列直线 HOLD 时间区间相交或共用端点也会冲突，容差 1e−8 拍。曲线长按和多轨还要手动检查投影相交。区段按左闭右开生成，完整尾节点可落在边界。批量区域操作补块后最多 16384 个节点，此限制不代表整谱上限。

将乐句逐段检查。密集段保留视觉引导，避免同一时刻既要求碰触又要求闪避同一位置。把刻意的和弦与误叠区分开。报告时分开统计四类真实节点、长按组数与独立 HOLD，不把成员数直接说成判定数。

源码索引包括 common/note 下 NoteKind、NoteEditingModel、NoteGeometry、NoteTransformField、EditorBeat、HoldGroupModel，chart/editing 下 HoldGroupRules、HoldInterval、HoldFillPlanner、EditorTrackLayout，chart 下 RegionNotes、RegionGenerator、NotePhrases，以及 RhythmcMaker.playHitSound。
