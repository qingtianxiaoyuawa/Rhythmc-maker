"""Replay --trace inputs against the RMCC and backtrack a coherent gaze per segment."""
import argparse
import json
import math
import sys
from pathlib import Path

from review_motion import (Body, Stage, airborne_at_end, frame_events, model_digest, prepare, rays,
                           read_chart, route, safe, step, timeline_end)


def load_trace(path, trace):
    root, digest = read_chart(path)
    if trace.suffix.lower() != ".json" or trace.is_symlink():
        raise ValueError("需要全刻 JSON 报告")
    report = route.read_json(trace)
    if ("file" in report or "sha256" in report) and (
            report.get("file") != path.name or report.get("sha256") != digest):
        raise ValueError("谱面文件或难度与轨迹来源不符，重新运行 --trace")
    return root, report, digest


def reconstruct(root, report):
    opt = Stage(**report["stage"])
    if report.get("trace") is not True:
        raise ValueError("需要 review_motion.py --trace 的全刻结果")
    duration_ms = report.get("durationMs")
    if report.get("modelSha256") != model_digest(root, opt, duration_ms, report.get("file"), report.get("sha256")):
        raise ValueError("谱面、舞台或音长与轨迹不符，旧报告请重新运行 --trace")
    checked, checks, events, manual = prepare(root, opt, duration_ms)
    frames = report["path"]
    end = timeline_end(root, checks, duration_ms)
    if (len(frames) != report["ticks"]+1 or report["instants"] != len(checks)
            or report.get("endMs") != end or report["ticks"] != math.ceil(end/50)
            or report["nodes"] != sum(checked["nodes"].values()) or report["effects"] != len(root["effects"])
            or report["chartReview"] != checked["review"] or report["breakCount"] != len(report["breaks"])
            or report["multiLook"] != checked["multiLook"]):
        raise ValueError("刻数或时刻不符，存在同刻多次重启时不能重放")
    by_segment = {}
    for index, b in enumerate(report["breaks"]):
        if b["segment"] != index:
            raise ValueError("断点顺序不符")
        if b["reason"] == "boundary":
            raise ValueError("边界中断后缺少完整输入，请分段复核")
        by_segment[b["segment"]] = b
    previous = Body(opt.start_x, 0., opt.start_z)
    segment = ci = ei = 0
    levels = {}
    chain, output, off_frame = [], [], []
    prior = ()
    min_margin = math.inf
    tightest = None
    def flush():
        following = None
        threshold = -1.
        for beat, t, eye, possibilities, cosine in reversed(chain):
            if following is None:
                chosen = possibilities[0]
            else:
                chosen = max(possibilities, key=lambda r: route.dot(r, following))
                if route.dot(chosen, following)+1e-12 < threshold:
                    raise ValueError("无法沿已记录的视线回溯")
            output.append(dict(segment=segment, beat=beat, ms=t, eye=eye,
                               ray=[round(x, 8) for x in chosen]))
            threshold = cosine
            following = chosen
        chain.clear()

    for i, f in enumerate(frames):
        now, start = i*50, max(0, i-1)*50
        if type(f["ms"]) is not int or f["ms"] != now or type(f["segment"]) is not int:
            raise ValueError(f"{now} ms 输入缺失或重复")
        while ei < len(events) and events[ei][0] <= start:
            levels = events[ei][1]
            ei += 1
        dx, dz, jump, sneak = f["action"]
        if (type(dx) is not int or type(dz) is not int or dx not in (-1,0,1)
                or dz not in (-1,0,1) or type(jump) is not bool or type(sneak) is not bool):
            raise ValueError("输入超出模型")
        old = previous if i else None
        if f["segment"] != segment:
            b = by_segment.get(segment)
            if not b:
                raise ValueError("未经记录的分段重启")
            if (ci >= len(checks) or checks[ci][0] > now or checks[ci][1] != b["beat"]
                    or checks[ci][0] != b["ms"] or b["reason"] not in ("aim","body")
                    or list(map(tuple, b["nodes"])) != checks[ci][7]
                    or b["previousBeat"] != (checks[ci-1][1] if ci else None)
                    or f["segment"] != segment+1):
                raise ValueError("重启所在刻另有前置判定，不能证明该段")
            potion = {str(k): v for k, v in checks[ci][6].items()}
            if (type(b["candidates"]) is not int or type(b["bodyPassed"]) is not int
                    or b["candidates"] <= 0 or not 0 <= b["bodyPassed"] <= b["candidates"]
                    or b["reason"] != ("aim" if b["bodyPassed"] else "body")
                    or (b["reason"] == "aim" and not checks[ci][3])
                    or (b["reason"] == "body" and not checks[ci][2])
                    or {str(k): v for k, v in b["potionLevels"].items()} != potion):
                raise ValueError("断点原因、候选数或药水状态不符")
            ci += 1
            flush()
            segment += 1
            prior = ()
            old = None
            s = previous = Body(opt.start_x, 0., opt.start_z)
        elif i:
            s = step(previous,dx,dz,jump,sneak,levels,opt)
        else:
            s = previous
        if (s is None or f["eye"] != s.eye or len(f["xyz"]) != 3 or len(f["velocity"]) != 3 or
                (old is None and tuple(f["action"]) != (0,0,False,False)) or
                f["events"] != frame_events(s, old, f["action"], opt) or
                any(type(x) not in (int, float) for x in f["xyz"]+f["velocity"]) or
                f["xyz"]+f["velocity"] != [round(x,6) for x in (s.x,s.y,s.z,s.vx,s.vy,s.vz)]):
            raise ValueError(f"{now} ms 位置、速度或动作标记与输入不符")
        if "ceiling" in f["events"]:
            manual.append(dict(ms=now, reason="ceiling", segment=segment))
        while ci < len(checks) and checks[ci][0] <= now:
            t, beat, body, candidates, also, cosine, _, refs = checks[ci]
            if t != now:
                off_frame.append(dict(beat=beat, ms=t, segment=segment, nodes=refs))
            u = (t-start)/50
            foot = tuple(a+(b-a)*u for a,b in zip((previous.x,previous.y,previous.z),(s.x,s.y,s.z)))
            if not safe(body, foot, s.eye):
                raise ValueError(f"{beat} 拍身体路线中断")
            for ((x,y,z), _, axes), ref in zip(body, (r for r in refs if r[2] in ("DODGE","HOLD"))):
                if axes:
                    for h in (0,s.eye):
                        margin = max(abs(route.dot((foot[0]-x,foot[1]+h-y,foot[2]-z),axis))-half
                                     for axis,half in axes)
                        if margin < min_margin:
                            min_margin = margin
                            tightest = dict(ms=t, beat=beat, segment=segment, node=ref,
                                            point="eye" if h else "foot", foot=foot)
            if candidates:
                eye = foot[0], foot[1]+s.eye, foot[2]
                prior = tuple(rays(prior,eye,candidates,also,cosine))
                if not prior:
                    raise ValueError(f"{beat} 拍视线中断")
                chain.append((beat,t,eye,prior,cosine))
            ci += 1
        previous = s
    flush()
    if ci != len(checks) or segment != len(report["breaks"]):
        raise ValueError("未覆盖全部判定或断点")
    if airborne_at_end(previous, old, end, report["ticks"]):
        manual.append(dict(ms=end, reason="airborne-at-end"))
    if manual != report["manual"]:
        raise ValueError("人工核对项与重放不符")
    return dict(replayedTicks=len(frames)-1, checkedInstants=ci-segment, durationMs=duration_ms, endMs=end,
                skippedBreaks=report["breaks"], segments=segment+1, offFrameInstants=off_frame,
                minDodgeMargin=None if not math.isfinite(min_margin) else round(min_margin,7),
                tightestDodge=tightest,
                aims=sorted(output,key=lambda row:row["beat"]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file",type=Path)
    parser.add_argument("trace",type=Path)
    args = parser.parse_args()
    try:
        root, report, digest = load_trace(args.file, args.trace)
        result = dict(reconstruct(root, report), file=args.file.name, sha256=digest,
                      stage=report["stage"], manual=report["manual"], chartReview=report["chartReview"])
        print(json.dumps(result,ensure_ascii=False,allow_nan=False,indent=2))
        return int(bool(result["skippedBreaks"] or report["manual"] or report["chartReview"]))
    except (OSError,ValueError,KeyError,IndexError,TypeError,AttributeError,ArithmeticError,RecursionError) as exc:
        print("重放中止", exc,file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
