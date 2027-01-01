"""Read-only 20 Hz 3D route search for one confirmed RMCC difficulty."""
import argparse
import hashlib
import json
import math
import sys
from collections import defaultdict
from dataclasses import asdict, dataclass
from pathlib import Path

import review_route as route
from review_chart import effect_span


@dataclass(frozen=True)
class Stage:
    left: float = -1.5
    right: float = 1.5
    z_min: float = 0.
    z_max: float = 0.
    start_x: float = 0.
    start_z: float = 0.
    ceiling: float = 8.
    depth: float = 1.5
    turn: float = 360.
    beam: int = 32
    jump: bool = True
    sneak: bool = True

    def __post_init__(self):
        if not all(math.isfinite(v) for v in asdict(self).values()) or not (
                self.left <= self.start_x <= self.right and self.z_min <= self.start_z <= self.z_max
                and self.depth > 0 and self.turn > 0 and self.ceiling >= 1.8
                and type(self.beam) is int and 1 <= self.beam <= 1024
                and type(self.jump) is bool and type(self.sneak) is bool):
            raise ValueError("检查起点、三维边界、转向预算和搜索宽度")


@dataclass(frozen=True, slots=True)
class Body:
    x: float = 0.
    y: float = 0.
    z: float = 0.
    vx: float = 0.
    vy: float = 0.
    vz: float = 0.
    sneak: bool = False
    cooldown: int = 0

    @property
    def eye(self):
        return 1.27 if self.sneak else 1.62


def step(s, dx, dz, jump, sneak, levels, opt):
    """One fixed input tick. Velocity is carried *after* drag, in blocks/tick."""
    ground = s.y == 0 and s.vy <= 0
    if jump and (not ground or s.cooldown or not opt.jump) or sneak and not opt.sneak:
        return None
    cap = opt.ceiling-(1.5 if sneak else 1.8)
    if s.y > cap+1e-9:
        return None
    scale = (1+.2*levels.get(1, 0))*max(0., 1-.15*levels.get(2, 0))
    # Input slowdown uses the previous pose. The new eye height applies at tick end.
    a = (.098*scale if ground else .0196)*(.3 if s.sneak else 1.)
    if dx and dz:
        a *= math.sqrt(.5)
    vx, vz = s.vx+a*dx, s.vz+a*dz
    x, z = s.x+vx, s.z+vz
    if not (opt.left <= x <= opt.right and opt.z_min <= z <= opt.z_max):
        return None  # No free braking or teleport at the platform edge.
    vy = .42+.1*levels.get(8, 0) if jump else s.vy
    y = min(cap, max(0., s.y+vy))
    if y == cap and vy > 0 or y == 0 and vy < 0:
        vy = 0.
    if 25 in levels:
        vy += (.05*levels[25]-vy)*.2
    else:
        vy -= .01 if vy <= 0 and 28 in levels else .08
    friction = .546 if ground else .91
    def drag(v):
        return v*friction if abs(v*friction) >= .003 else 0.
    return Body(x, y, z, drag(vx), 0. if not y and vy <= 0 else vy*.98, drag(vz),
                sneak, 9 if jump else max(0, s.cooldown-1))


def safe(body, foot, height):
    x, y, z = foot
    for (a, b, c), _, axes in body:
        if not axes:
            if abs(x-a) > .65+1e-9:
                return False
        else:
            for h in (y, y+height):
                if all(abs(route.dot((x-a, h-b, z-c), axis)) <= half+1e-9 for axis, half in axes):
                    return False
    return True


def points(targets):
    for p, normal, ((u, w), (v, h)) in targets:
        for a in (0., -.999*w, .999*w):
            for b in (0., -.999*h, .999*h):
                yield tuple(c+a*i+b*j for c, i, j in zip(p, u, v)), normal


def rays(previous, eye, candidates, also, cosine):
    for (x, y, z), normal in candidates:
        v = x-eye[0], y-eye[1], z-eye[2]
        length = math.hypot(*v)
        if length < 1e-9 or abs(route.dot(v, normal)) < length*1e-6:
            continue
        ray = v[0]/length, v[1]/length, v[2]/length
        if also and not route.joint_aim(also, eye, ray):
            continue
        if not previous or any(route.dot(old, ray)+1e-12 >= cosine for old in previous):
            yield ray


def prepare(root, opt, duration_ms=None):
    if duration_ms is not None and (type(duration_ms) is not int or duration_ms <= 0):
        raise ValueError("音频总毫秒应为正整数")
    checked = route.review(root, duration_ms)
    if "轨道段次序或重叠" in checked["review"]:
        raise ValueError("先消除轨道段次序或重叠歧义")
    ms = route.clock(root["meta"])
    changes, notes, expires = defaultdict(list), defaultdict(list), defaultdict(list)
    for tr in root["tracks"]:
        for i, n in enumerate(tr["notes"]):
            notes[n["beat"]].append((tr, i, n))
    for index, e in enumerate(root["effects"]):
        kind, b, p = e["effectType"], e["beat"], e["properties"]
        if kind in ("EFFECT", "CLEAR_EFFECT", "ARENA", "HIDE_NOTES"):
            changes[b].append((kind, p, index))
        if kind == "EFFECT" and "durationBeats" in p:
            if p["durationBeats"] <= 0:
                raise ValueError("药水拍长应为正")
            expires[b+p["durationBeats"]].append((p["effectId"], index))
    levels, events, checks, manual = {}, [], [], []
    applied = {}
    last = None
    for b in sorted(changes.keys() | notes.keys() | expires.keys()):
        # Decimal beat exports may put a tick boundary a fraction of a microsecond late.
        # Snap the clock only. Each distinct beat still has its own constraint.
        t = round(max(0., ms(b)), 6)
        for key, origin in expires.get(b, ()):
            current = applied.pop(key, None)
            if current is not None and current != origin:
                # Charter's timed removal is by potion type, even after reapplication.
                manual.append(dict(beat=b, ms=t, reason="earlier-potion-expiry", effectId=key,
                                   expiredIndex=origin, replacedIndex=current,
                                   replacedBeat=root["effects"][current]["beat"]))
            levels.pop(key, None)
        for kind, p, index in changes.get(b, ()):
            if kind == "EFFECT":
                key = route.integer(p["effectId"])
                level = route.integer(p.get("amplifier", 0))+1
                if key == 0 or level > 256:
                    raise ValueError("无效药水参数")
                levels[key] = level
                applied[key] = index
                if key not in (1, 2, 8, 25, 28):
                    manual.append(dict(beat=b, ms=t, effectId=key, reason="unmodeled-potion"))
            elif kind == "CLEAR_EFFECT":
                for key in p.get("effects", list(levels)):
                    levels.pop(key, None)
                    applied.pop(key, None)
            else:
                manual.append(dict(beat=b, ms=t, reason=kind))
        if b in changes or b in expires:
            events.append((t, levels.copy()))
        if b not in notes:
            continue
        taps, looks, body, refs = [], [], [], []
        poses = {}
        for tr, i, n in notes[b]:
            tid = tr["id"]
            if tid not in poses:
                poses[tid] = route.pose(tr, b, opt)
            dest = route.landing(n, poses[tid])
            k = n["noteType"]
            (taps, looks, body, body)[k].append(dest)
            refs.append((tid, i, route.KINDS[k]))
        if len(taps)>1 or taps and looks:
            manual.append(dict(beat=b, ms=t, reason="click", taps=len(taps), looks=len(looks)))
        limit = 180 if last is None else min(180., opt.turn*(t-last)/1000)
        if taps or looks:
            last = t
        targets, also = route.aim_targets(taps, looks)
        checks.append((t, b, body, tuple(points(targets)), also,
                       math.cos(math.radians(limit)), levels.copy(), refs))
    return checked, checks, events, manual


def timeline_end(root, checks, duration_ms):
    """Cover timed visuals and empty tails without dropping any judgement."""
    end = checks[-1][0] if checks else 0.
    if duration_ms is not None:
        end = max(end, duration_ms)
    else:
        ms = route.clock(root["meta"])
        for e in root["effects"]:
            p, kind = e["properties"], e["effectType"]
            span = effect_span(kind, p)
            end = max(end, ms(e["beat"] + max(0, span)))
        if end > 3600000:
            raise ValueError("推算终点超过一小时，检查占位时长并用 --duration-ms 指定实测音长")
    if end > 24*3600000:
        raise ValueError("时间轴超过一天，请核实 BPM、拍长与偏移")
    return round(end, 6)


def model_digest(root, opt, duration_ms, file=None, digest=None):
    content = json.dumps([root, asdict(opt), duration_ms, file, digest], sort_keys=True, ensure_ascii=False,
                         separators=(",", ":"), allow_nan=False)
    return hashlib.sha256(content.encode()).hexdigest()


def read_chart(path):
    if path.name not in route.NAMES or path.is_symlink() or path.resolve().name != path.name:
        raise ValueError("仅指定 world、nether、end 难度原文件")
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    root = route.read_json(path)
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError("读取时谱面变化")
    return root, digest


@dataclass(slots=True)
class PathNode:
    state: Body
    gaze: tuple
    parent: object
    tick: int
    cost: float = 0.
    action: tuple = (0, 0, False, False)


def select(options, goal, limit):
    """Diversify by jump phase and X/Z occupancy before filling spare slots."""
    ranked = {}
    for node in options:
        s = node.state
        phase = (round(s.y*5), round(s.vy*12), s.sneak, s.cooldown)
        region = (phase, round(s.x*3), round(s.z*3))
        key = (region, round(s.x*20), round(s.z*20), round(s.vx*40), round(s.vz*40), node.gaze[:1])
        score = node.cost + abs(s.x+2*s.vx-goal) + .15*abs(s.z) + .04*s.y
        if key not in ranked or score < ranked[key][0]:
            ranked[key] = score, phase, region, node
    seen, zones = set(), set()
    groups = [], [], []
    for _, phase, region, node in sorted(ranked.values(), key=lambda a:a[0]):
        groups[0 if phase not in seen else 1 if region not in zones else 2].append(node)
        seen.add(phase)
        zones.add(region)
    return (groups[0]+groups[1]+groups[2])[:limit]


def frame_events(s, old, action, opt):
    if old is None:
        return ["start"]
    event = []
    if action[2]:
        event.append("jump")
    if not s.y and old.y:
        event.append("land")
    if old.sneak != s.sneak:
        event.append("sneak" if s.sneak else "stand")
    if s.y and old.vy > 0 >= s.vy:
        event.append("apex")
    if s.y >= opt.ceiling-(1.5 if s.sneak else 1.8)-1e-9:
        event.append("ceiling")
    return event


def airborne_at_end(state, old, end, ticks):
    """The enclosing tick may land after the actual end of the music."""
    if end < ticks*50 and old is not None:
        u = (end-(ticks-1)*50)/50
        return old.y + (state.y-old.y)*u > 0 or old.vy != 0 or state.vy != 0
    return bool(state.y or state.vy)


def history(node, segment, full, opt):
    out = []
    while node:
        s = node.state
        old = node.parent.state if node.parent else None
        event = frame_events(s, old, node.action, opt)
        if full or event:
            out.append(dict(segment=segment, ms=node.tick*50, action=node.action, events=event,
                            xyz=[round(u, 6) for u in (s.x,s.y,s.z)],
                            velocity=[round(u, 6) for u in (s.vx,s.vy,s.vz)], eye=s.eye))
        node = node.parent
    return out[::-1]


def analyze(root, opt=Stage(), trace=False, duration_ms=None, *, file=None, digest=None):
    checked, checks, events, manual = prepare(root, opt, duration_ms)
    spawn = Body(opt.start_x, 0., opt.start_z)
    states = [PathNode(spawn, (), None, 0)]
    ei = ci = bi = 0
    levels = {}
    breaks, path = [], []
    bodies = [(t, body) for t, _, body, *_ in checks if body]
    controls = [(x,z) for x in (0,-1,1) for z in (0,-1,1)
                if (not x or opt.left < opt.right) and (not z or opt.z_min < opt.z_max)]
    end = timeline_end(root, checks, duration_ms)
    ticks = math.ceil(end/50)
    discarded = 0
    for tick in range(ticks+1):
        start = max(0, tick-1)*50
        while ei < len(events) and events[ei][0] <= start:
            levels = events[ei][1]
            ei += 1
        while bi < len(bodies) and bodies[bi][0] < start:
            bi += 1
        goal = opt.start_x
        dodge = False
        held = False
        for j in range(bi, len(bodies)):
            t, body = bodies[j]
            if t > start+1000:
                break
            for p, _, axes in body:
                if axes:
                    dodge = True
                elif not held:
                    goal, held = p[0], True
            if held and dodge:
                break
        if tick:
            pool = []
            for prev in states:
                s = prev.state
                jumps = (False, True) if dodge and opt.jump and not s.y and not s.cooldown else (False,)
                sneaks = (False, True) if opt.sneak and (dodge or s.sneak) else (False,)
                for jump in jumps:
                    for sneak in sneaks:
                        for dx, dz in controls:
                            new = step(s, dx, dz, jump, sneak, levels, opt)
                            if new is None:
                                continue
                            cost = prev.cost*.96+.03*(abs(dx)+abs(dz))+.35*jump+.04*sneak
                            pool.append(PathNode(new, prev.gaze, prev, tick, cost, (dx, dz, jump, sneak)))
            if not pool:
                breaks.append(dict(ms=start, beat=None, reason="boundary", segment=len(breaks),
                                   potionLevels=levels))
                path.extend(history(states[0], len(breaks)-1, trace, opt))
                pool = [PathNode(spawn, (), None, tick)]
        else:
            pool = states
        while ci < len(checks) and checks[ci][0] <= tick*50:
            t, beat, body, candidates, also, cosine, active, refs = checks[ci]
            ci += 1
            u = (t-start)/50
            passed = []
            count = 0
            for node in pool:
                s = node.state
                p = node.parent.state if node.parent else s
                foot = (p.x+u*(s.x-p.x), p.y+u*(s.y-p.y), p.z+u*(s.z-p.z))
                if not safe(body, foot, s.eye):
                    continue
                count += 1
                if candidates:
                    eye = (foot[0], foot[1]+s.eye, foot[2])
                    node.gaze = tuple(rays(node.gaze, eye, candidates, also, cosine))
                    if not node.gaze:
                        continue
                passed.append(node)
            if not passed:
                breaks.append(dict(ms=round(t, 6), beat=beat, segment=len(breaks),
                                   reason="aim" if count else "body", potionLevels=active,
                                   candidates=len(pool), bodyPassed=count, nodes=refs,
                                   previousBeat=checks[ci-2][1] if ci>1 else None,
                                   candidateBounds={k:[round(min(values),6),round(max(values),6)]
                                      for k in ("x","y","z","vx","vy","vz")
                                      for values in [[getattr(n.state,k) for n in pool]]}))
                # A failed spawn has no earlier tick. Keep its break, not two 0 ms frames.
                path.extend(history(pool[0].parent, len(breaks)-1, trace, opt))
                # New segment is stationary for the rest of this tick. Never mend the failed prefix.
                pool = [PathNode(spawn, (), None, tick)]
            else:
                pool = passed
        states = select(pool, goal, opt.beam)
        discarded += len(pool)-len(states)
    path.extend(history(states[0], len(breaks), trace, opt))
    for f in path:
        if "ceiling" in f["events"]:
            manual.append(dict(ms=f["ms"], reason="ceiling", segment=f["segment"]))
    old = states[0].parent.state if states[0].parent else None
    if airborne_at_end(states[0].state, old, end, ticks):
        manual.append(dict(ms=end, reason="airborne-at-end"))
    return dict(stage=asdict(opt), modelSha256=model_digest(root, opt, duration_ms, file, digest),
                durationMs=duration_ms, endMs=end, ticks=ticks, nodes=sum(checked["nodes"].values()),
                instants=ci, effects=len(root["effects"]), multiLook=checked["multiLook"],
                discarded=discarded, breakCount=len(breaks), breaks=breaks, manual=manual,
                chartReview=checked["review"], trace=trace, path=path)


def inspect(path, opt=Stage(), trace=False, duration_ms=None):
    root, digest = read_chart(path)
    report = analyze(root, opt, trace, duration_ms, file=path.name, digest=digest)
    return dict(report, file=path.name, sha256=digest)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", type=Path)
    parser.add_argument("--trace", action="store_true")
    parser.add_argument("--duration-ms", type=int, help="实测音频总毫秒，覆盖无音符尾奏并标记越界对象")
    for key, default in asdict(Stage()).items():
        if isinstance(default, bool):
            parser.add_argument("--no-"+key, dest=key, action="store_false")
        else:
            parser.add_argument("--"+key.replace("_", "-"), type=type(default), default=default)
    args = vars(parser.parse_args())
    try:
        path, trace = args.pop("file"), args.pop("trace")
        duration_ms = args.pop("duration_ms")
        result = inspect(path, Stage(**args), trace, duration_ms)
        print(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False))
        return int(bool(result["breaks"] or result["manual"] or result["chartReview"]))
    except (OSError, ValueError, KeyError, IndexError, TypeError, AttributeError, ArithmeticError, RecursionError) as exc:
        print("检查中止", exc, file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
