"""Compare a separate authoring intent with one exported RhythMC difficulty."""
import argparse
import json
import sys
from bisect import bisect_right
from collections import defaultdict
from pathlib import Path

from review_chart import CHANNELS, KINDS, NAMES, beat, clock, integer, mask_events, read_json, review
from review_route import Budget, depth_check, landing, pose


def analyze(chart, plan, opt, duration=None):
    if duration is not None and not integer(duration):
        raise ValueError("音长必须为正")
    base = review(chart, duration)
    if any(k in base["review"] for k in ("轨道段次序或重叠", "特效未排序", "音符未排序")):
        raise ValueError("先核对通道、音符和特效时序")
    ms = clock(chart["meta"])
    candidates = set(base["zeroSpeedTracks"])
    tracks = {t["id"]: t for t in chart["tracks"]}
    instants = defaultdict(list)
    for tid, tr in tracks.items():
        for i, n in enumerate(tr["notes"]):
            instants[n["beat"]].append([tid, i, KINDS[n["noteType"]]])
    times, masks = [], [(set(), set())]
    for b, types, ids in mask_events(chart):
        times.append(b)
        masks.append((types, ids))
    last_required = max(instants, default=0) + 8

    rows, risks, visited = [], [], set()
    if not isinstance(plan["tracks"], list) or not plan["tracks"]:
        raise ValueError("需要非空绑轨记录")
    for item in plan["tracks"]:
        tid = integer(item["track"])
        if tid in visited or tid not in candidates:
            raise ValueError(f"轨 {tid} 重复、缺节点、未完整零速或仍有入场绑定")
        visited.add(tid)
        tr = tracks[tid]
        end = tr["speedEvents"][-1]["endBeat"]
        if end + 1e-6 < last_required or (duration is not None and ms(end) - ms(0) + 0.5 < duration):
            raise ValueError(f"轨 {tid} 的零速未覆盖全谱导出终点")
        if not isinstance(item["purpose"], str) or not item["purpose"].strip():
            raise ValueError(f"轨 {tid} 缺少用途")
        if not isinstance(item["nodes"], list) or len(item["nodes"]) != len(tr["notes"]):
            raise ValueError(f"轨 {tid} 记录未覆盖全部节点")
        if len({n["beat"] for n in tr["notes"]}) > 1:
            risks.append(dict(track=tid, reason="多拍复用，查提前共现与判后残留"))
        if not any(tr[k] for k in CHANNELS[1:]):
            risks.append(dict(track=tid, reason="无空间运动，确认停放意图"))
        seen = set()
        for rec in item["nodes"]:
            idx = integer(rec["index"])
            if idx in seen or idx >= len(tr["notes"]):
                raise ValueError(f"轨 {tid} 节点下标重复或越界")
            seen.add(idx)
            n = tr["notes"][idx]
            kind = KINDS[n["noteType"]]
            loc = dict(track=tid, index=idx, kind=kind)
            if rec["kind"] != kind or beat(rec["beat"]) != n["beat"]:
                raise ValueError(f"轨 {tid} 节点 {idx} 类型或真判拍不符")
            if "animation" in n:
                raise ValueError(f"轨 {tid} 节点 {idx} 残留单音入场覆盖")
            if kind == "HOLD":
                risks.append(dict(**loc, reason="专项核验持续定位、分组与补块"))
            if not isinstance(rec["feints"], list):
                raise ValueError("伪判拍须为数组")
            last = -1
            for b in [*rec["feints"], n["beat"]]:
                if beat(b) <= last:
                    raise ValueError(f"轨 {tid} 节点 {idx} 伪判须严格递增且早于真判")
                last = b
                fake = b != n["beat"]
                types, ids = masks[bisect_right(times, b)]
                filtered = bool(types or ids) and (not types or kind in types) and (not ids or tid in ids)
                state = pose(tr, b, opt)
                depth = depth_check(n, state, opt.far)
                row = dict(**loc, beat=b, ms=round(ms(b), 3), phase="feint" if fake else "judge",
                           xyz=[round(v, 5) for v in landing(n, state)[0]], filtered=filtered,
                           simultaneous=instants.get(b, []), **depth)
                rows.append(row)
                if duration is not None and ms(b) > duration + 1e-5:
                    risks.append(dict(**loc, beat=b, reason="伪判或真判越过音频末尾"))
                if filtered or not depth["insideDepth"] or ms(b) < 0:
                    risks.append(dict(**loc, beat=b, reason="查筛选、裁剪与开始时刻"))
                if fake and row["simultaneous"]:
                    risks.append(dict(**loc, beat=b, reason="伪判叠真判，分别核对输入与计分"))
    for tid in sorted(candidates - visited):
        risks.append(dict(track=tid, reason="零速候选未说明用途"))
    return dict(events=sorted(rows, key=lambda row: row["beat"]), review=risks)


def inspect(file, record, opt, duration=None):
    if file.name not in NAMES or file.is_symlink() or file.resolve().name != file.name:
        raise ValueError("仅指定 world、nether、end 难度原文件")
    if record.suffix.lower() != ".json" or record.is_symlink():
        raise ValueError("需要独立的意图 JSON")
    plan = read_json(record)
    if plan["difficulty"] != file.stem:
        raise ValueError("意图与难度不符")
    return analyze(read_json(file), plan, opt, duration)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("file", type=Path)
    ap.add_argument("record", type=Path)
    ap.add_argument("--depth", required=True, type=float)
    ap.add_argument("--far", type=float, default=25)
    ap.add_argument("--duration-ms", type=int, help="实测音长，按完整时长核对零速覆盖")
    args = ap.parse_args()
    try:
        result = inspect(args.file, args.record, Budget(depth=args.depth, far=args.far), args.duration_ms)
        print(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False))
        return int(bool(result["review"]))
    except (OSError, ValueError, KeyError, IndexError, TypeError, AttributeError, ArithmeticError, RecursionError) as exc:
        print("检查中止", exc, file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
