"""Read-only continuous standing-route and stable preview estimates for one RMCC."""
import argparse
import bisect
import json
import math
import sys
from collections import defaultdict
from dataclasses import dataclass, asdict
from functools import lru_cache
from pathlib import Path

from review_chart import CHANNELS, KINDS, NAMES, clock, fraction, integer, mask_events, read_json, review


@dataclass(frozen=True)
class Budget:
    left: float = -1.5
    right: float = 1.5
    walk: float = 4.3
    turn: float = 360
    step: float = .1
    eye: float = 1.62
    depth: float = 1.5
    far: float = 25
    scroll: float = 1
    min_read_ms: float = 250
    start_x: float | None = None
    center_only: bool = False

    def __post_init__(self):
        for k, v in asdict(self).items():
            if (v is None and k == "start_x") or k == "center_only":
                continue
            if not math.isfinite(v) or (k not in ("left", "right", "start_x") and v <= 0):
                raise ValueError("无效参数 " + k)
        if self.left > self.right or (self.right-self.left)/self.step > 2000:
            raise ValueError("站位范围或视线计算步长无效")
        if self.start_x is not None and not self.left <= self.start_x <= self.right:
            raise ValueError("起点越界")
        if not 10 <= self.far <= 50 or not .1 <= self.scroll <= 5:
            raise ValueError("远端距离或玩家倍率越界")


def bounce(t):
    if t < 1/2.75:
        return 7.5625*t*t
    if t < 2/2.75:
        return 7.5625*(t-1.5/2.75)**2+.75
    if t < 2.5/2.75:
        return 7.5625*(t-2.25/2.75)**2+.9375
    return 7.5625*(t-2.625/2.75)**2+.984375


def ease(k, t):
    if t <= 0 or t >= 1 or k == 0:
        return t
    if k >= 31:
        return float(k == 32 or (k == 33 and t >= .5))
    shape, mode = divmod(k-1, 3)
    if mode == 1:
        return 1-ease(k-1, 1-t)
    if mode == 2:
        if k == 27:
            a = 20*t-10
            return (0 if t < .5 else 1) + (-1 if t < .5 else 1)*2**(-abs(a))*math.sin((a-1.125)*math.tau/4.5)/2
        if t > .5:
            return 1-ease(k, 1-t)
        if k == 24:
            c = 1.70158*1.525
            return 2*t*t*((c+1)*2*t-c)
        return ease(k-2, 2*t)/2
    if shape == 0:
        return 1-math.cos(t*math.pi/2)
    if shape <= 4:
        return t**(shape+1)
    if shape == 5:
        return 2**(10*t-10)
    if shape == 6:
        return 1-math.sqrt(1-t*t)
    if shape == 7:
        return t*t*(2.70158*t-1.70158)
    if shape == 8:
        return -(2**(10*t-10))*math.sin((10*t-10.75)*math.tau/3)
    return 1-bounce(1-t)


@lru_cache(None)
def curve(k):
    values = [ease(k, i/2048) for i in range(2049)]
    prefix = [0.]
    for a, b in zip(values, values[1:]):
        prefix.append(prefix[-1]+(a+b)/4096)
    return prefix, min(values), max(values)


def integral(k, t):
    if k >= 31:
        return (0., t, max(0., t-.5))[k-31]
    p = min(2048., max(0., t*2048))
    i = min(int(p), 2047)
    values = curve(k)[0]
    return values[i]+(p-i)*(values[i+1]-values[i])


def channel(segments, b, initial):
    """Value and most recent movement/discontinuity up to the judgement."""
    value, moved = initial, -math.inf
    for e in segments:
        a, z, v, w, k = (e[x] for x in ("startBeat", "endBeat", "startValue", "endValue", "easingType"))
        if a > b:
            break
        if v != value:
            moved = a
        if v != w:
            jump = {31: z, 32: a, 33: (a+z)/2}.get(k)
            if jump is None:
                moved = min(z, b)
            elif b >= jump:
                moved = jump
        if b < z:
            return v+(w-v)*ease(k, (b-a)/(z-a)), moved
        value = w
    return value, moved


class Travel:
    """Monotone scroll distance. Split every speed segment at tempo changes."""
    def __init__(self, tr, meta, ms, end, scale):
        self.parts, self.total, self.scale = [], 0., 20*scale
        self.ms = ms
        self.initial = tr["speedEvents"][0]["startValue"] if tr["speedEvents"] else 1.
        self.valid = self.initial > 0
        changes = [p["beat"] for p in meta["bpms"]]
        last = 0
        for e in tr["speedEvents"]:
            a, z, v, w, k = (e[x] for x in ("startBeat", "endBeat", "startValue", "endValue", "easingType"))
            if a > last or min(v, w) <= 0:
                self.valid = False
            last = z
            if z == a:
                continue
            if k < 31 and v != w and min(v+(w-v)*x for x in curve(k)[1:]) <= 0:
                self.valid = False
            splits = [a]+[x for x in changes if a < x < z]+[z]
            for l, r in zip(splits, splits[1:]):
                slope = (ms(r)-ms(l))/(r-l)
                self.parts.append((ms(l), self.total, (l-a)/(z-a), slope*(z-a), v, w-v, k))
                self.total = self.at(ms(r))
        if (self.parts and last < end) or (tr["speedEvents"] and not self.parts):
            self.valid = False

    def at(self, t):
        if not self.parts or t < self.parts[0][0]:
            return (t-self.ms(0))*self.scale*self.initial/1000
        i = bisect.bisect_right(self.parts, t, key=lambda part: part[0])-1
        start, base, u, span, v, delta, k = self.parts[i]
        area = integral(k, u+(t-start)/span)-integral(k, u) if delta else 0.
        return base+self.scale*(v*(t-start)+delta*span*area)/1000

    def window(self, b, z, kind, far, stable):
        if not self.valid:
            return None
        t = max(0, self.ms(b))
        end = self.at(t)+z
        def crossing(depth):
            lo, hi = 0., t
            target = end-depth
            if target <= self.at(0):
                return 0.
            if target >= end-z:
                return t
            for _ in range(32):
                mid = (lo+hi)/2
                if self.at(mid) < target:
                    lo = mid
                else:
                    hi = mid
            return hi
        return max(0., crossing((0, 0, 1, -2)[kind])-max(stable, crossing(far)))


def rotate(p, angles, model=False):
    x, y, z = p
    a, b, c = map(math.radians, angles)
    def spin(l, r, t):
        return l*math.cos(t)-r*math.sin(t), l*math.sin(t)+r*math.cos(t)
    if model:  # Reborn projection/hit axes, Rz Ry Rx
        y, z = spin(y, z, a)
        z, x = spin(z, x, b)
        x, y = spin(x, y, c)
    else:  # chart position, Rx Ry Rz
        x, y = spin(x, y, c)
        z, x = spin(z, x, b)
        y, z = spin(y, z, a)
    return x, y, z


def dot(a, b):
    return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]


def pose(tr, b, opt):
    channels = [channel(tr[k], b, int(k.endswith("ScaleEvents"))) for k in CHANNELS[1:]]
    v, times = zip(*channels)
    return (v[0], v[1], -opt.depth-v[2]), v[3:6], v[6:], max(times)


def cross(a, b):
    x, y, z = a
    i, j, k = b
    return y*k-z*j, z*i-x*k, x*j-y*i


def landing(note, state):
    base, angles, scales, _ = state
    x, y, z = rotate([a*b for a, b in zip(note["pos"], scales)], angles)
    kind = note["noteType"]
    point = (base[0]+x, base[1]+y+(-.5 if kind == 2 else .5), base[2]-z)
    if kind == 2:
        return point, None, ()
    rot = [a+b for a, b in zip(note["rotation"], angles)]
    if kind < 2:
        normal = rotate((0, 0, 1), angles, True)
        d = dot(point, normal)-dot(base, normal)
        center = tuple(v-d*n for v, n in zip(point, normal))
        u = cross(normal, (1, 0, 0) if abs(normal[1]) > .99 else (0, 1, 0))
        length = math.hypot(*u)
        u = tuple(x/length for x in u)
        axes = [(rotate(axis, rot, True), .5*max(1., abs(scales[i]*note["scale"][i])))
                for i, axis in enumerate(((1, 0, 0), (0, 1, 0), (0, 0, 1)))]
        box = tuple((v, .15+sum(abs(dot(v, axis))*half for axis, half in axes))
                    for v in (u, cross(u, normal)))
        return center, normal, box
    axes = [(rotate(axis, rot, True), .5*abs(scales[i]*note["scale"][i])+.1)
            for i, axis in enumerate(((1, 0, 0), (0, 1, 0)))]
    return point, None, axes


def allowed(zones, point, axes, eye):
    x, y, z = point
    if not axes:  # HOLD
        return [(max(l, x-.65), min(r, x+.65)) for l, r in zones if l <= x+.65 and r >= x-.65]
    for height in (0., eye):
        lo, hi = -math.inf, math.inf
        for axis, half in axes:
            a = axis[0]
            offset = dot((-x, height-y, -z), axis)
            if abs(a) < 1e-12:
                if abs(offset) > half:
                    lo = math.inf
                    hi = -math.inf
                    break
            else:
                s, t = (-half-offset)/a, (half-offset)/a
                lo, hi = max(lo, min(s, t)), min(hi, max(s, t))
        if lo <= hi:
            zones = [(a, b) for l, r in zones for a, b in
                     ((l, min(r, lo-1e-8)), (max(l, hi+1e-8), r)) if a <= b]
    return zones


def merge(intervals):
    out = []
    for a, b in sorted(intervals):
        if out and a <= out[-1][1]:
            out[-1] = (out[-1][0], max(out[-1][1], b))
        else:
            out.append((a, b))
    return out


def advance(states, zones, distance):
    moved = {}
    for ray, positions in states.items():
        valid = merge((max(l-distance, a), min(r+distance, b))
                      for l, r in positions for a, b in zones if l-distance <= b and r+distance >= a)
        if valid:
            moved[ray] = valid
    return moved


def intersects(target, eye, ray):
    point, normal, box = target
    denom = dot(normal, ray)
    if abs(denom) < 1e-6:
        return False
    t = (dot(point, normal)-dot(eye, normal))/denom
    delta = tuple(p+t*r-q for p, r, q in zip(eye, ray, point))
    return t >= 0 and all(abs(dot(delta, axis)) <= half+1e-8 for axis, half in box)


def aim_targets(taps, looks):
    """A zero-width judgement needs each TAP and any one of the simultaneous LOOKs."""
    if not taps or (len(taps) == 1 and not looks):
        return taps or looks, ()
    groups = [(tap,) for tap in taps]
    if looks:
        groups.append(looks)
    return taps + looks, groups


def joint_aim(groups, eye, ray):
    return all(any(intersects(target, eye, ray) for target in group) for group in groups)


def aim(states, targets, limit, opt, also=()):
    """Discretize only eye X at aim instants. Retain all reachable aim alternatives."""
    spans = merge(span for positions in states.values() for span in positions)
    result = defaultdict(list)
    threshold = math.cos(math.radians(min(180, limit)))
    best = -2.
    free = None in states or limit >= 180
    points = []
    offsets = (0.,) if opt.center_only else (0., -.999, .999)
    for p, normal, ((u, w), (v, h)) in targets:
        for i in offsets:
            for j in offsets:
                points.append((tuple(c+i*w*l+j*h*r for c, l, r in zip(p, u, v)), normal))
    for a, b in spans:
        steps = max(1, math.ceil((b-a)/opt.step))
        for j in range(steps+1 if a < b else 1):
            x = b if j == steps else a+(b-a)*j/steps
            prior = [] if free else [ray for ray, positions in states.items()
                                     if any(l <= x <= r for l, r in positions)]
            for point, normal in points:
                v = (point[0]-x, point[1]-opt.eye, point[2])
                length = math.hypot(*v)
                if length < 1e-9 or abs(dot(v, normal)) < length*1e-6:
                    continue
                ray = tuple(u/length for u in v)
                if also and not joint_aim(also, (x, opt.eye, 0.), ray):
                    continue
                if not free:
                    for old in prior:
                        score = dot(old, ray)
                        if score+1e-12 >= threshold:
                            break
                        best = max(best, score)
                    else:
                        continue
                result[ray].append((x, x))
    return dict(result), None if best < -1.000001 else round(math.degrees(math.acos(max(-1., best))), 3)


def stable_start(n, tr, motion, visible, ms):
    binding = tr.get("noteAnimation")
    change = n.get("animation", {})
    b = n["beat"]
    if binding and not change.get("disabled", False):
        lead = -fraction(binding.get("startOffsetBeats", -4))
        length = fraction(binding.get("durationBeats", 1))
        delay = fraction(change.get("delayBeats", 0))
        motion = max(motion, b-max(0., lead-length-delay))
    return max(0., visible, ms(motion) if math.isfinite(motion) else 0.)


def depth_check(n, state, far):
    depth = n["pos"][2] * state[2][2]
    near = (0, 0, 1, -2)[n["noteType"]]
    return dict(localDepth=depth, insideDepth=near <= depth < far)


def scene_section(ref, start, end, holds=()):
    return dict(arena=ref, startBeat=start, endBeat=end, instants=0, nodes=0,
                first=None, last=None, byKind={}, crossingHolds=sorted(holds))


def add_scene_instant(section, b, now, centers):
    """Summarize nominal judgement centers. This does not measure the scene opening."""
    action = dict(beat=b, ms=round(now, 3), targets=centers)
    if not section["instants"]:
        section["first"] = action
    section["last"] = action
    section["instants"] += 1
    section["nodes"] += len(centers)
    kinds = set()
    for target in centers:
        kind = target["kind"]
        x, y, _ = target["xyz"]
        stats = section["byKind"].setdefault(kind, dict(nodes=0, instants=0, x=[x, x], y=[y, y]))
        stats["nodes"] += 1
        stats["instants"] += int(kind not in kinds)
        kinds.add(kind)
        for axis, value in (("x", x), ("y", y)):
            bounds = stats[axis]
            bounds[0] = min(bounds[0], value)
            bounds[1] = max(bounds[1], value)


def analyze(root, opt=Budget()):
    checked = review(root)
    if "轨道段次序或重叠" in checked["review"]:
        raise ValueError("先消除轨道段次序或重叠歧义")
    ms = clock(root["meta"])
    notes, changes, expires = defaultdict(list), defaultdict(list), defaultdict(list)
    travel, active, hidden, released = {}, {}, set(), {}
    zero_tracks = set(checked["zeroSpeedTracks"])
    initial = root["meta"].get("initialArena", "")
    has_scenes = bool(initial) or any(e["effectType"] == "ARENA" for e in root["effects"])
    sections = [scene_section(initial, 0, None)] if has_scenes else []
    hold_ends, holding = {}, set()
    risks, breaks, shortest = [], [], None
    tracks = {tr["id"]: tr for tr in root["tracks"]}
    for tid, tr in tracks.items():
        end = max((n["beat"] for n in tr["notes"]), default=0.)
        travel[tid] = Travel(tr, root["meta"], ms, end, opt.scroll)
        for i, n in enumerate(tr["notes"]):
            notes[n["beat"]].append((tid, i, n))
            if has_scenes and n["noteType"] == 2 and "holdGroup" in n:
                group = tid, n["holdGroup"]
                hold_ends[group] = max(n["beat"], hold_ends.get(group, 0))
    masks = {i: (types, ids) for i, _, types, ids in mask_events(root, with_index=True)}
    for i, e in enumerate(root["effects"]):
        k, b, p = e["effectType"], e["beat"], e["properties"]
        if k in ("EFFECT", "CLEAR_EFFECT", "HIDE_NOTES", "ARENA"):
            changes[b].append((k, p, i))
        if k == "EFFECT" and "durationBeats" in p:
            if p["durationBeats"] <= 0:
                raise ValueError("药水拍长应为正")
            expires[b+p["durationBeats"]].append(p["effectId"])

    def report(reason_code, **info):
        item = dict(beat=b, ms=round(ms(b), 3), risk=reason_code, **info)
        risks.append(item)
        return item

    arena = [(opt.left, opt.right)]
    states = {None: arena if opt.start_x is None else [(opt.start_x, opt.start_x)]}
    last_aim = previous = None
    last_ms = distance = 0.
    for b in sorted(notes.keys() | changes.keys() | expires.keys()):
        now = max(0., ms(b))
        factor = (1+.2*active.get(1, 0))*max(0., 1-.15*active.get(2, 0))
        distance += (now-last_ms)*opt.walk*factor/1000
        last_ms = now
        for key in expires.get(b, ()):
            active.pop(key, None)
        for k, p, index in changes.get(b, ()):
            if k == "EFFECT":
                key, strength = integer(p["effectId"]), integer(p.get("amplifier", 0))
                if not key or strength > 255:
                    raise ValueError("药水编号或等级无效")
                active[key] = strength+1
                if key in (8, 9, 15, 25, 28, 33) or key > 33:
                    report("potion-manual", effectId=key, level=strength+1)
            elif k == "CLEAR_EFFECT":
                if "effects" not in p:
                    active.clear()
                else:
                    for key in p["effects"]:
                        active.pop(key, None)
            else:
                if k == "ARENA":
                    target = p.get("arena")
                    if not isinstance(target, str) or not target.strip():
                        raise ValueError("切场缺少场景引用")
                    previous_ref = sections[-1]["arena"]
                    sections[-1]["endBeat"] = b
                    sections.append(scene_section(target, b, None, holding))
                    report("stage-change", source=previous_ref, target=target,
                           sameBeatNodes=len(notes.get(b, ())), crossingHolds=sections[-1]["crossingHolds"])
                    if index not in masks:
                        continue  # Repeating the current scene does not reload it.
                    for tid in tracks:
                        for kind in KINDS:
                            released[tid, kind] = now
                ts, ids = masks[index]
                selected = {(tid, name) for tid in tracks for name in KINDS if
                            (ts or ids) and (not ts or name in ts) and (not ids or tid in ids)}
                for ref in hidden-selected:
                    released[ref] = now
                hidden = selected
        if b not in notes:
            continue
        zones, poses, looks, taps, centers = arena, {}, [], [], []
        for tid, i, n in notes[b]:
            if tid not in poses:
                poses[tid] = pose(tracks[tid], b, opt)
            state = poses[tid]
            point, normal, axes = landing(n, state)
            kind = n["noteType"]
            if has_scenes and kind == 2 and "holdGroup" in n:
                group = tid, n["holdGroup"]
                if b < hold_ends[group]:
                    holding.add(group)
                else:
                    holding.discard(group)
            label = KINDS[kind]
            ref = tid, label
            loc = dict(track=tid, index=i, kind=label)
            centers.append(dict(**loc, xyz=[round(v, 5) for v in point]))
            if kind >= 2:
                zones = allowed(zones, point, axes, opt.eye)
            else:
                (looks if kind == 1 else taps).append((point, normal, axes))
            start = stable_start(n, tracks[tid], state[3], released.get(ref, 0.), ms)
            window = travel[tid].window(b, n["pos"][2]*state[2][2], kind, opt.far, start)
            if tid in zero_tracks:
                report("zero-speed-manual", **loc, **depth_check(n, state, opt.far),
                       xyz=centers[-1]["xyz"], filtered=ref in hidden)
            if ref in hidden:
                report("hidden", **loc)
                window = 0.
            if window is None:
                if tid not in zero_tracks:
                    report("scroll-manual", **loc)
            else:
                shortest = min(window, shortest) if shortest is not None else window
                if window+1e-5 < opt.min_read_ms:
                    report("short-read", stableMs=round(window, 3), **loc)
        if sections:
            add_scene_instant(sections[-1], b, ms(b), centers)
        if len(taps) > 1 or (taps and looks):
            report("click-manual", taps=len(taps), looks=len(looks), targets=centers)
        targets, also = aim_targets(taps, looks)
        limit = 180 if last_aim is None else min(180., opt.turn*(now-max(0., ms(last_aim)))/1000)
        moved = advance(states, zones, distance+1e-10)
        reason = None
        if not zones:
            reason = "stance"
        elif not moved:
            reason = "move"
        elif targets:
            moved, required = aim(moved, targets, limit, opt, also)
            if not moved:
                reason = "turn" if required is not None else ("joint-aim" if also else "plane")
        if reason:
            info = dict(previousBeat=previous, aimBeat=last_aim, travel=round(distance, 5),
                        potionLevels=dict(active), previousX=merge(s for spans in states.values() for s in spans),
                        allowedX=zones, targets=centers, turnBudget=round(limit, 3))
            if reason == "move":
                info["needed"] = round(min(max(0., a-r, l-z) for spans in states.values()
                                           for l, r in spans for a, z in zones), 5)
            if reason == "turn":
                info["neededDegrees"] = required
            breaks.append(report(reason, **info))
            # A local restart finds further faults. The prefix failure remains in breaks.
            moved = {None: zones or arena}
            if targets and zones:
                moved = aim(moved, targets, 180, opt, also)[0] or moved
            last_aim = None
        if targets and None not in moved:
            last_aim = b
        states, previous, distance = moved, b, 0.
    return dict(budget=asdict(opt), nodes=sum(checked["nodes"].values()), instants=len(notes),
                effects=len(root["effects"]), multiLook=checked["multiLook"],
                shortestMs=None if shortest is None else round(shortest, 3),
                breakCount=len(breaks), firstBreak=breaks[0]["beat"] if breaks else None,
                chartReview=checked["review"], sceneSections=sections, risks=risks)


def inspect(path, opt=Budget()):
    if path.name not in NAMES or path.is_symlink() or path.resolve().name != path.name:
        raise ValueError("仅指定 world、nether、end 难度原文件")
    return analyze(read_json(path), opt)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", type=Path)
    for key, value in asdict(Budget()).items():
        if key == "center_only":
            parser.add_argument("--center-only", action="store_true")
        else:
            parser.add_argument("--"+key.replace("_", "-"), type=float, default=value)
    args = vars(parser.parse_args())
    try:
        result = inspect(args.pop("file"), Budget(**args))
        print(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False))
        return 1 if result["risks"] or result["chartReview"] else 0
    except (OSError, ValueError, KeyError, IndexError, TypeError, AttributeError, ArithmeticError, RecursionError) as exc:
        print("检查中止", exc, file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
