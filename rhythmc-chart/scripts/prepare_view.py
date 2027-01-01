"""Bind a verified motion trace to a segmented first-person camera timeline."""
import argparse
import json
import math
import sys
from collections import defaultdict
from pathlib import Path

from replay_motion import load_trace, reconstruct, route


def unit(v):
    size = math.hypot(*v)
    if not math.isfinite(size) or size < 1e-12:
        raise ValueError("无效视线")
    return tuple(x/size for x in v)


def slerp(a, b, u):
    a, b = unit(a), unit(b)
    dot = min(1., max(-1., route.dot(a, b)))
    if dot > .999999:
        return unit([x+(y-x)*u for x,y in zip(a,b)])
    tangent = [y-dot*x for x,y in zip(a,b)]
    if math.hypot(*tangent) < 1e-12:
        axis = min(range(3), key=lambda i: abs(a[i]))
        tangent = [(i == axis)-a[axis]*x for i,x in enumerate(a)]
    angle = math.acos(dot)*u
    return unit([x*math.cos(angle)+y*math.sin(angle) for x,y in zip(a,unit(tangent))])


def camera(path, aims):
    groups = defaultdict(list)
    for aim in aims:
        groups[aim["segment"]].append(aim)
    segment = None
    for f in path:
        t = f["ms"]
        if segment != f["segment"]:
            segment = f["segment"]
            keys = groups[segment]
            cursor, yaw = 0, 180.
        while cursor < len(keys) and keys[cursor]["ms"] <= t:
            cursor += 1
        if not keys:
            ray = (0.,0.,-1.)
        elif not cursor or cursor == len(keys):
            ray = unit(keys[cursor-1 if cursor else 0]["ray"])
        else:
            a,b = keys[cursor-1:cursor+1]
            ray = slerp(a["ray"],b["ray"],(t-a["ms"])/(b["ms"]-a["ms"]))
        x,y,z = ray
        if math.hypot(x,z) > 1e-10:
            yaw += math.remainder(math.degrees(math.atan2(-x,z))-yaw,360.)
        yield dict(f, yaw=round(yaw,7), pitch=round(-math.degrees(math.atan2(y,math.hypot(x,z))),7),
                   gaze="free" if not keys else "aim" if cursor and keys[cursor-1]["ms"]==t
                   else "hold" if cursor in (0,len(keys)) else "turn")


def prepare(path, trace):
    root, report, digest = load_trace(path, trace)
    replay = reconstruct(root,report)
    manual = list(report["manual"])
    if replay["offFrameInstants"]:
        manual.append(dict(reason="between-camera-frames", count=len(replay["offFrameInstants"])))
    return dict(sha256=digest, file=path.name, stage=report["stage"], effects=len(root["effects"]),
                arena=root["meta"].get("initialArena",""), nodes=report["nodes"],
                entrances=[t["id"] for t in root["tracks"] if t.get("noteAnimation")],
                manual=manual, chartReview=report["chartReview"], **replay,
                frames=list(camera(report["path"],replay["aims"])))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file",type=Path)
    parser.add_argument("trace",type=Path)
    args = parser.parse_args()
    try:
        result = prepare(args.file,args.trace)
        print(json.dumps(result,ensure_ascii=False,allow_nan=False))
        return int(bool(result["skippedBreaks"] or result["manual"] or result["chartReview"]))
    except (OSError,ValueError,KeyError,IndexError,TypeError,AttributeError,ArithmeticError,RecursionError) as exc:
        print("镜头生成中止",exc,file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
