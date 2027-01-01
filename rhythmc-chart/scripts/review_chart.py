"""Read-only review of one Maker RMCC. No audio or network access."""
import argparse
import bisect
import heapq
import json
import math
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

KINDS = ("TAP", "LOOK", "HOLD", "DODGE")
TIMED = {"TIME", "HOLOGRAM", "EFFECT", "TEXT_DISPLAY_SYNC_TRACK"}
REGISTERED = TIMED | {
    "REMOVE_HOLOGRAM", "TITLE", "FIREWORK", "CLEAR_EFFECT", "WEATHER", "ARENA",
    "HIDE_NOTES", "GLOW_COLOR", "JUDGE_FRAME_COLOR", "MESSAGE", "TEXT_DISPLAY",
    "TEXT_DISPLAY_EFFECT", "TEXT_DISPLAY_DESYNC_TRACK", "TEXT_DISPLAY_REMOVE",
}
NAMES = {"world.rmcc", "nether.rmcc", "end.rmcc"}
TITLE_TIMES = ("fadeInBeats", "stayBeats", "fadeOutBeats")
GLOW_COLORS = frozenset(("BLACK DARK_BLUE DARK_GREEN DARK_AQUA DARK_RED DARK_PURPLE GOLD GRAY "
                         "DARK_GRAY BLUE GREEN LIGHT_PURPLE YELLOW WHITE").split())
CHANNELS = ["speedEvents"] + [x + k + "Events" for k in ("Transform", "Rotate", "Scale") for x in "xyz"]


def unique(pairs):
    obj = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError("重复 JSON 字段 " + key)
        obj[key] = value
    return obj


def number(x):
    if type(x) not in (float, int) or not math.isfinite(x):
        raise ValueError("需要有限 JSON 数值")
    return x


def read_json(path):
    def finite(value):
        return number(float(value))
    return json.loads(path.read_text(encoding="utf-8-sig"), object_pairs_hook=unique,
                      parse_float=finite, parse_constant=finite)


def beat(x):
    if number(x) < 0:
        raise ValueError("负拍点")
    return x


def integer(x):
    if type(x) is not int or x < 0:
        raise ValueError("需要非负整数 ID 或类型")
    return x


def fraction(value):
    if isinstance(value, dict):
        den = number(value["den"])
        if den == 0:
            raise ValueError("入场拍长分母为零")
        return number(value["num"]) / den
    return number(value)


def clock(meta):
    offset = meta["offset"]
    if type(offset) is not int:
        raise ValueError("offset 需要整数毫秒")
    starts, rates, times = [], [], []
    for point in meta["bpms"]:
        b, v = beat(point["beat"]), number(point["bpm"])
        if v <= 0 or (not starts and b != 0) or (starts and b <= starts[-1]):
            raise ValueError("BPM 表应从 0 拍开始、拍点递增、速度为正")
        times.append(times[-1] + (b - starts[-1]) * rates[-1] if starts else offset)
        starts.append(b)
        rates.append(60000 / v)
    if not starts:
        raise ValueError("缺少 BPM")

    def ms(b):
        i = max(0, bisect.bisect_right(starts, b) - 1)
        return times[i] + (b - starts[i]) * rates[i]
    return ms


def check_entrances(definitions):
    if not isinstance(definitions, dict) or len(definitions) > 128:
        raise ValueError("入场预设应为对象且最多 128 项")
    for name, definition in definitions.items():
        if not re.fullmatch(r"[A-Za-z0-9._-]{1,64}", name) or not isinstance(definition, dict):
            raise ValueError("无效入场预设名或定义")
        used = False
        for key in ("positionOffset", "rotationOffset", "scaleMultiplier"):
            frames = definition.get(key)
            if frames is None or frames == []:
                continue
            used = True
            label = f"{name}.{key}"
            if not isinstance(frames, list) or not 2 <= len(frames) <= 64:
                raise ValueError(f"{label} 需 2～64 帧")
            previous = -1
            for i, frame in enumerate(frames):
                at = number(frame["at"])
                if (i == 0 and at != 0) or not previous < at <= 1:
                    raise ValueError(f"{label} 进度须从 0 严格递增至 1")
                previous = at
                value = frame["value"]
                if not isinstance(value, list) or len(value) != 3 or integer(frame["easingType"]) > 33:
                    raise ValueError(f"{label} 三维向量或缓动无效")
                for component in value:
                    if number(component) < 0 and key == "scaleMultiplier":
                        raise ValueError(f"{label} 缩放为负")
            if previous != 1 or value != ([1, 1, 1] if key == "scaleMultiplier" else [0, 0, 0]):
                raise ValueError(f"{label} 末帧必须在 1 处复位")
        if not used:
            raise ValueError(f"{name} 无有效入场通道")


def check_meta(meta, flag):
    for field in ("charters", "comments"):
        values = meta.get(field)
        if (not isinstance(values, list) or any(not isinstance(x, str) or not x.strip() for x in values)
                or (field == "charters" and not values)):
            flag(f"核对 meta.{field} 缺项或空行", 0)
    if "level" not in meta or number(meta["level"]) < 0:
        flag("定数缺失或为负", 0)
    if not isinstance(meta.get("initialArena"), str):
        flag("核对初始场景字段", 0)
    state = meta.get("initialState", {})
    if not isinstance(state, dict):
        raise ValueError("initialState 应为对象")
    if "time" in state and (type(state["time"]) is not int or not 0 <= state["time"] < 24000):
        flag("开场时间应为 0～23999 整数", 0)
    if "weather" in state and state["weather"] not in ("CLEAR", "DOWNFALL", "THUNDER", "SNOW"):
        flag("无效开场天气", 0)
    if "glowColor" in state and state["glowColor"] not in GLOW_COLORS:
        flag("无效开场发光色", 0)


def mask_events(root, *, with_index=False):
    """Effective Maker playback masks, assuming referenced scenes load successfully."""
    active = root["meta"].get("initialArena", "")
    for index, event in sorted(enumerate(root["effects"]), key=lambda pair: pair[1]["beat"]):
        kind, p = event["effectType"], event["properties"]
        if kind == "ARENA":
            scene = p.get("arena")
            if not isinstance(scene, str) or not scene.strip() or scene.strip() == active:
                continue
            active = scene.strip()
            types, tracks = set(), set()
        elif kind == "HIDE_NOTES":
            if not isinstance(p.get("noteTypes"), list) or not isinstance(p.get("tracks"), list):
                raise ValueError("隐藏筛选需要 noteTypes 与 tracks 数组")
            types = set(p["noteTypes"])
            tracks = {integer(tid) for tid in p["tracks"]}
        else:
            continue
        item = event["beat"], types, tracks
        yield (index, *item) if with_index else item


def zero_speed(tr):
    """Candidate only. Do not infer intent from speed or a missing binding."""
    events = tr["speedEvents"]
    if not tr["notes"] or tr.get("noteAnimation") is not None or not events:
        return False
    end = 0
    for e in events:
        if (e["startBeat"] != end or e["endBeat"] <= end or
                e["startValue"] != 0 or e["endValue"] != 0):
            return False
        end = e["endBeat"]
    return end >= max(n["beat"] for n in tr["notes"])


TAP_MODES = ("avoid", "use", "auto", "forbid")


def add_tap_argument(parser):
    parser.add_argument("--tap", choices=TAP_MODES,
                        help="本档 TAP 偏好：avoid 尽量不使用，use 使用，auto 代选，forbid 明确禁用")


def _int_range(x, lo=0, hi=255):
    return type(x) is int and lo <= x <= hi


def _vector(x, n=3):
    return isinstance(x, list) and len(x) == n and all(
        type(v) in (int, float) and math.isfinite(v) for v in x)


def _color(x, n):
    return isinstance(x, list) and len(x) == n and all(_int_range(v) for v in x)


def _pose(p):
    return all(_vector(p.get(key)) for key in ("position", "rotation", "scale"))


def _frame_state(state):
    return (isinstance(state, dict) and _vector(state.get("matrix"), 16)
            and _int_range(state.get("opacity"))
            and _int_range(state.get("background"), -(2**31), 2**31 - 1))


def effect_span(k, p):
    """Beats, using the runtime representation for the given kind."""
    if k == "TITLE":
        return sum(beat(p[key]) for key in TITLE_TIMES)
    if k == "TEXT_DISPLAY_EFFECT" and p.get("type") == "FRAME":
        return number(p["spanBeats"])
    return number(p.get("durationBeats", 0)) if k in TIMED else 0


def _check_effect(k, p, b, flag):
    """Check final RMCC data. Compiler-generated frames are not editor keyframes."""
    def issue(message):
        flag(f"{k} {message}", b)

    if any(key.startswith("_") for key in p):
        issue("混入编辑器专用属性")
    if k in ("MESSAGE", "HOLOGRAM"):
        lines = p.get("contents")
        if not isinstance(lines, list) or not all(isinstance(x, str) for x in lines):
            issue("缺少文本行或内容类型不符")
        if k == "HOLOGRAM" and not _vector(p.get("location")):
            issue("位置向量不完整")
    elif k == "TITLE" and not all(isinstance(p.get(key), str) for key in ("title", "subtitle")):
        issue("主副标题需为字符串")
    elif k == "TIME":
        if not _int_range(p.get("time"), 0, 24000) or p.get("direction", "CLOCKWISE") not in (
                "CLOCKWISE", "COUNTERCLOCKWISE"):
            issue("时刻或方向无效")
    elif k == "EFFECT":
        if not _int_range(p.get("effectId"), 1, 33) or not _int_range(p.get("amplifier")):
            issue("复核运行药水编号与等级")
    elif k == "WEATHER" and p.get("weather") not in ("CLEAR", "DOWNFALL", "THUNDER", "SNOW"):
        issue("天气无效")
    elif k == "GLOW_COLOR" and p.get("color") not in GLOW_COLORS:
        issue("仅兼容旧色，核对重编" if p.get("color") in ("AQUA", "RED") else "发光色无效")
    elif k == "JUDGE_FRAME_COLOR" and not re.fullmatch(r"[a-z0-9][a-z0-9_-]{0,23}", p.get("color", "")):
        issue("判定框颜色键无效")
    elif k == "ARENA" and (not isinstance(p.get("arena"), str) or not p["arena"].strip()):
        issue("切场目标为空，不能据此返回默认平台")
    elif k == "FIREWORK":
        if p.get("type") not in ("BALL", "BALL_LARGE", "BURST", "CREEPER", "STAR"):
            issue("核对官方烟花形状与 Maker 的枚举差异")
        if (not all(isinstance(p.get(x), bool) for x in ("trail", "flicker"))
                or not isinstance(p.get("locations"), list) or not all(_vector(v) for v in p["locations"])
                or not all(isinstance(p.get(key), list) and all(_color(v, 3) for v in p[key])
                           for key in ("colors", "fadeColors"))):
            issue("位置、色组或布尔参数无效")
    elif k == "TEXT_DISPLAY":
        if not isinstance(p.get("text"), str) or not _pose(p):
            issue("文本或初始姿态不完整")
        if (not _int_range(p.get("lineWidth", 1), 1, 1000000) or not _int_range(p.get("opacity", 255))
                or not _int_range(p.get("background", 0), -(2**31), 2**31 - 1)
                or p.get("alignment", "CENTER") not in ("LEFT", "CENTER", "RIGHT")
                or not all(isinstance(p.get(key, False), bool) for key in ("shadowed", "seeThrough"))):
            issue("可选文字样式无效")
    elif k == "TEXT_DISPLAY_EFFECT":
        kind = p.get("type")
        if kind == "FRAME":
            span = number(p["spanBeats"])
            if (not 1e-6 <= span <= 1000000 or not isinstance(p.get("snap", False), bool)
                    or not _frame_state(p.get("from")) or ("to" in p and not _frame_state(p["to"]))):
                issue("FRAME 区间或状态无效")
        elif kind == "TEXT":
            if not isinstance(p.get("text"), str):
                issue("换字内容须为字符串")
        elif kind == "LINEAR_TRANSFORMATION":
            if not _pose(p):
                issue("姿态修改缺少完整三维向量")
        elif kind == "OPACITY":
            if not 0 <= number(p["targetOpacity"]) <= 255:
                issue("文字透明度越界")
        elif kind == "BACKGROUND_COLOR":
            if not _color(p.get("color"), 4):
                issue("背景色需 RGBA 数组")
        elif kind in ("SHADOW", "GLOWING"):
            if not isinstance(p.get("shadowed" if kind == "SHADOW" else "glowing"), bool):
                issue("阴影或发光开关需布尔值")
        else:
            issue("未知文字修改类型")


def review(root, duration=None, *, tap=None, all_findings=False):
    if duration is not None and (type(duration) is not int or duration <= 0):
        raise ValueError("音长必须为正整数毫秒")
    if tap is not None and tap not in TAP_MODES:
        raise ValueError("未知的 TAP 偏好")
    if "frames" in root:
        if "tracks" in root:
            raise ValueError("同时出现 frames 和 tracks，请先确认难度文件版本")
        raise ValueError("检测到旧帧结构，请先转换为 3.0 并回读后再检查")
    if not isinstance(root.get("tracks"), list) or not isinstance(root.get("meta", {}).get("bpms"), list):
        raise ValueError("无法确认 3.0 难度结构，需要 tracks 数组和非空 meta.bpms")
    if not isinstance(root.get("effects"), list):
        raise ValueError("effects 必须为数组")
    ms = clock(root["meta"])
    findings = {}
    counts = Counter()
    groups, frames, effects = defaultdict(list), defaultdict(list), defaultdict(list)
    tracks, moving = set(), set()

    def flag(label, b):
        issue = findings.setdefault(label, {"count": 0, "examples": []})
        issue["count"] += 1
        sample = {"beat": b, "ms": round(ms(b), 3)}
        if all_findings or (len(issue["examples"]) < 5 and sample not in issue["examples"]):
            issue["examples"].append(sample)

    check_meta(root["meta"], flag)
    check_entrances(root.get("noteAnimations", {}))
    entrances, zero_tracks = [], []
    for tr in root["tracks"]:
        tid = integer(tr["id"])
        if tid in tracks:
            raise ValueError("重复轨道 ID")
        tracks.add(tid)
        if any(not isinstance(tr[key], list) for key in CHANNELS + ["notes"]):
            raise ValueError(f"轨道 {tid} 音符和全部通道须为数组")
        binding = tr.get("noteAnimation")
        if binding is not None:
            entrances.append(tid)
            if type(binding.get("hideBeforeStart", True)) is not bool:
                raise ValueError("入场前隐藏必须为布尔值")
            if binding["preset"] not in root.get("noteAnimations", {}):
                raise ValueError("入场绑定缺少预设")
            lead = -fraction(binding.get("startOffsetBeats", -4))
            length = fraction(binding.get("durationBeats", 1))
            if not 0 < length <= lead:
                raise ValueError("入场动画超出判定拍")
        candidate = zero_speed(tr)
        if candidate:
            zero_tracks.append(tid)
            flag("全程零速无入场，核对绑轨意图与显隐", 0)
        for ch in CHANNELS:
            segments = tr[ch]
            if ch != "speedEvents" and segments:
                moving.add(tid)
            end, start = 0, -1
            for seg in segments:
                a, z = beat(seg["startBeat"]), beat(seg["endBeat"])
                if z < a or a <= start or a < end:
                    flag("轨道段次序或重叠", a)
                v0, v1 = number(seg["startValue"]), number(seg["endValue"])
                if integer(seg["easingType"]) > 33:
                    raise ValueError("轨道缓动超出范围")
                if ch == "speedEvents":
                    if a > end:
                        flag("速度覆盖空隙", end)
                    if not candidate and min(v0, v1) <= 0:
                        flag("停顿或反向", a)
                elif ch.endswith("ScaleEvents") and min(v0, v1) <= 0 <= max(v0, v1):
                    flag("轨道缩放触零或变号", a)
                start, end = a, z
        previous = -1
        for note in tr["notes"]:
            b, k = beat(note["beat"]), integer(note["noteType"])
            if k >= len(KINDS):
                raise ValueError("未知音符类型")
            if b < previous:
                flag("音符未排序", b)
            previous = b
            for key in ("pos", "rotation", "scale"):
                if not isinstance(note[key], list) or len(note[key]) != 3:
                    raise ValueError("音符向量长度错误")
                for value in note[key]:
                    number(value)
            if ms(b) < -1e-5 or (duration is not None and ms(b) > duration + 1e-5):
                flag("节点越出音频", b)
            override = note.get("animation", {})
            if type(override.get("disabled", False)) is not bool:
                raise ValueError("单音禁用入场必须为布尔值")
            if override and binding is None:
                flag("单音覆盖所在轨未绑定入场", b)
            delay = beat(fraction(override.get("delayBeats", 0)))
            if override.get("disabled") and "delayBeats" in override:
                flag("单音同时禁用入场和指定延迟", b)
            if binding is not None and not override.get("disabled", False):
                if delay > lead - length + 1e-9:
                    flag("单音入场延迟会被截短", b)
                if lead - length - delay <= 1e-9:
                    flag("入场复位后无稳定读谱时间", b)
            if "holdGroup" in note:
                if k != 2:
                    flag("非 HOLD 带组号", b)
                else:
                    groups[tid, integer(note["holdGroup"])].append(b)
            counts[KINDS[k]] += 1
            frames[b].append((tid, k, tuple(note["pos"])))
        if tr["notes"] and not tr["speedEvents"]:
            flag("缺少显式速度覆盖", 0)
        if tr["notes"] and tr["speedEvents"]:
            end = tr["speedEvents"][-1]["endBeat"]
            if end < max(n["beat"] for n in tr["notes"]):
                flag("速度段提前结束", end)
    if not tracks:
        raise ValueError("缺少轨道")
    if 0 not in tracks:
        flag("运行谱缺少轨道 0，核对是否优化掉空轨及其引用", 0)
    for beats in groups.values():
        if len(set(beats)) < 2:
            flag("HOLD 组缺少不同拍的首尾", min(beats))

    previous = -1
    for index, e in enumerate(root["effects"]):
        b = beat(e["beat"])
        if not isinstance(e["properties"], dict) or not isinstance(e["effectType"], str):
            raise ValueError("特效需字符串类型和参数对象")
        if b < previous:
            flag("特效未排序", b)
        previous = b
        effects[b].append((index, e["effectType"], e["properties"]))

    live, synced = {}, {}
    holograms, deadlines = {}, []
    hologram_peak = 0
    masks = {i: (kinds, ids) for i, _, kinds, ids in mask_events(root, with_index=True)}
    types, selected = set(), set()
    peak = look_beats = multi = mixed = hidden = 0
    combos = Counter()
    timeline = sorted(frames.keys() | effects.keys())
    for b in timeline:
        while deadlines and deadlines[0][0] <= b:
            _, created, ref = heapq.heappop(deadlines)
            if holograms.get(ref) == created:
                del holograms[ref]
        for index, k, p in effects.get(b, ()):
            _check_effect(k, p, b, flag)
            if any(x in p for x in ("duration", "durationTicks", "fadeIn", "stay", "fadeOut")):
                flag("混入旧时长字段", b)
            span = effect_span(k, p)
            if "durationBeats" in p:
                if k not in TIMED or not 0 < span <= 1000000:
                    flag("非法拍长", b)
            if k == "TITLE":
                if max(p[x] for x in TITLE_TIMES) > 1000000 or ms(b + span) - ms(b) > 2147483647:
                    flag("TITLE 时长越界", b)
            elif any(x in p for x in TITLE_TIMES):
                flag("其他特效混用 TITLE 时长", b)
            if k not in REGISTERED:
                flag("ACTIONBAR 不能导出" if k == "ACTIONBAR" else "未注册特效", b)
            if k == "CLEAR_EFFECT" and "effects" in p:
                ids = p["effects"]
                if not isinstance(ids, list) or not ids or any(type(x) is not int or x < 1 for x in ids):
                    flag("清除药水应省略列表或指定非空正整数数组", b)
                elif any(x > 33 for x in ids):
                    flag("清除药水编号不在当前 Maker 对照表", b)
            if ms(b) < -1e-5:
                flag("特效在音频开始前触发", b)
            if duration and ms(b + max(0, span)) > duration + 1e-5:
                flag("特效越曲尾", b)
            if index in masks:
                types, selected = masks[index]
            if k == "HIDE_NOTES":
                if types.difference(KINDS) or selected.difference(tracks):
                    flag("隐藏筛选引用无效", b)
                if types and selected:
                    flag("双条件隐藏需核对目标版本", b)
            elif k in ("HOLOGRAM", "REMOVE_HOLOGRAM"):
                ref = p.get("id")
                if not isinstance(ref, str) or not ref.strip():
                    flag("全息文字缺少可追踪 ID", b)
                elif k == "REMOVE_HOLOGRAM":
                    if holograms.pop(ref, None) is None:
                        flag("移除未存活全息文字", b)
                else:
                    if ref in holograms:
                        flag("重复创建全息文字", b)
                    holograms[ref] = index
                    hologram_peak = max(hologram_peak, len(holograms))
                    if span > 0:
                        heapq.heappush(deadlines, (b + span, index, ref))
            elif k.startswith("TEXT_DISPLAY"):
                ref = p["id"]
                if not isinstance(ref, str) or not ref.strip():
                    raise ValueError("文本 ID 为空")
                if k == "TEXT_DISPLAY":
                    if ref in live:
                        flag("重复创建文字", b)
                    synced.pop(ref, None)
                    live[ref] = b
                    peak = max(peak, len(live))
                elif ref not in live:
                    flag("引用未存活文字", b)
                elif k == "TEXT_DISPLAY_REMOVE":
                    del live[ref]
                    synced.pop(ref, None)
                elif k == "TEXT_DISPLAY_SYNC_TRACK":
                    if integer(p["track"]) not in tracks:
                        flag("跟随轨道不存在", b)
                    synced[ref] = b + span if span > 0 else math.inf
                elif k == "TEXT_DISPLAY_DESYNC_TRACK":
                    synced.pop(ref, None)
                elif p.get("type") in ("LINEAR_TRANSFORMATION", "FRAME") and synced.get(ref, -1) > b:
                    flag("跟随期间手写姿态", b)

        cells = frames.get(b, ())
        if not cells:
            continue
        freq = Counter(k for _, k, _ in cells)
        combos["".join("TLHD"[k] for k in sorted(freq))] += 1
        look_beats += int(freq[1] > 0)
        multi += int(freq[1] > 1)
        mixed += int(len(freq) > 1)
        if tap in ("avoid", "forbid") and freq[0]:
            label = "禁用时仍有 TAP" if tap == "forbid" else "复核 TAP 保留理由"
            for _ in range(freq[0]):
                flag(label, b)
        if freq[0] > 1:
            flag("同拍多个 TAP", b)
        if freq[0] and freq[1]:
            flag("同拍点击与注视", b)
        if len(set(cells)) < len(cells):
            flag("同轨同类同位重复", b)
        fixed_holds = [pos[0] for tid, k, pos in cells if k == 2 and tid not in moving]
        if fixed_holds and max(fixed_holds) - min(fixed_holds) > 1.3 + 1e-9:
            flag("静态 HOLD 横向允许区间无交集", b)
        for tid, k, pos in cells:
            if (types or selected) and (not types or KINDS[k] in types) and (not selected or tid in selected):
                hidden += 1
                flag("隐藏期间仍有判定", b)
    for start in live.values():
        flag("文字未移除", start)
    for index in holograms.values():
        e = root["effects"][index]
        if e["properties"].get("durationBeats", 0) <= 0:
            flag("全息文字无到期或移除", e["beat"])
    if types or selected:
        flag("结束时仍有隐藏筛选", timeline[-1])
    if tap == "use" and not counts["TAP"]:
        findings["要求使用 TAP 但本档为零"] = {"count": 1, "examples": []}
    if not frames:
        flag("无真实节点", 0)
    return {"nodes": {k: counts[k] for k in KINDS}, "instants": len(frames),
            "firstMs": round(ms(min(frames)), 3) if frames else None,
            "lastMs": round(ms(max(frames)), 3) if frames else None,
            "combinations": dict(combos), "lookBeats": look_beats, "multiLook": multi, "mixed": mixed,
            "holdGroups": len(groups), "hiddenNodes": hidden, "textPeak": peak,
            "hologramPeak": hologram_peak, "effectPeakPerBeat": max(map(len, effects.values()), default=0),
            "trackCount": len(tracks), "entranceTracks": sorted(entrances),
            "zeroSpeedTracks": sorted(zero_tracks), "manualPoseTracks": sorted(moving), "review": findings}


def expected_level(value):
    """Accept finite nonnegative chart constants, including zero."""
    level = float(value)
    if not math.isfinite(level) or level < 0:
        raise ValueError("定数必须是有限非负数")
    return level


def expected_arena(value):
    if not value.strip() or value != value.strip():
        raise argparse.ArgumentTypeError("请填写初始场景稳定 ID，默认平台请用 --default-start")
    return value


def add_runtime_arguments(parser):
    """Options that can be verified from the selected runtime file alone."""
    add_tap_argument(parser)
    parser.add_argument("--all-findings", action="store_true", help="逐次输出拍点提示，保留同拍重数")
    parser.add_argument("--level", type=expected_level, help="本档约定定数，不按难度名称推算")
    start = parser.add_mutually_exclusive_group()
    start.add_argument("--initial-arena", type=expected_arena, help="本档约定的初始场景稳定 ID")
    start.add_argument("--default-start", action="store_const", dest="initial_arena", const="",
                       help="要求从默认平台开局，仍允许中途切场")
    parser.add_argument("--grid", type=grid_size, help="预期网格，如 5x3")
    parser.add_argument("--fixed-space", action="store_true", help="九个空间通道均为空，允许变速")
    parser.add_argument("--constant-speed", type=float, help="所有运行轨使用指定恒速，独立于空间运动")
    parser.add_argument("--phrases", type=Path, help="导入目录外、本档乐句表的验收列 JSON")
    for option in ("no-effects", "static-tracks", "no-entrance", "no-scenes"):
        parser.add_argument("--" + option, action="store_true")


def grid_size(value):
    if not isinstance(value, str) or not re.fullmatch(r"[13579]x[345]", value):
        raise ValueError("网格应为 1、3、5、7、9 列与 3 至 5 层，如 5x3")
    return value


def export_coverage_risks(chart, duration=None):
    """Check Maker's full-chart export horizon for each retained runtime track."""
    ms = clock(chart["meta"])
    last = max((n["beat"] for t in chart["tracks"] for n in t["notes"]), default=0)
    for track in chart["tracks"]:
        tid, speed = track["id"], track["speedEvents"]
        if not speed or speed[-1]["endBeat"] + 1e-6 < last + 8:
            yield f"轨道 {tid} 的速度覆盖未达全谱末音后 8 拍"
        elif duration is not None and ms(speed[-1]["endBeat"]) - ms(0) + 0.5 < duration:
            yield f"轨道 {tid} 的速度覆盖短于音频"


def runtime_risks(chart, report, *, duration=None, grid=None, no_effects=False, static_tracks=False,
                  no_entrance=False, no_scenes=False,
                  level=None, initial_arena=None, fixed_space=False, constant_speed=None,
                  phrases=None, difficulty=None):
    """Check global constraints and optional phrase expectations. Coordinates are local."""
    risks = list(export_coverage_risks(chart, duration))
    meta = chart["meta"]
    if constant_speed is not None:
        number(constant_speed)
        if static_tracks and constant_speed != 1:
            raise ValueError("基础匀速静轨与指定轨速冲突")
    if phrases is not None:
        from review_phrases import check_phrases
        if phrases.suffix.lower() != ".json" or phrases.is_symlink():
            raise ValueError("请指定独立的乐句验收 JSON")
        report["phrases"] = check_phrases(chart, read_json(phrases), difficulty, duration)
        for row in report["phrases"]:
            for issue in row["review"]:
                risks.append(f"乐句 {row['id']}（第 {row['startBeat']} 拍起）{issue}")
    if level is not None:
        level = expected_level(level)
        actual = meta.get("level")
        if actual is None or not math.isclose(actual, level, rel_tol=0, abs_tol=1e-6):
            risks.append(f"定数与约定不符，期望 {level:g}，实际 {actual}")
    if initial_arena is not None:
        if initial_arena and no_scenes:
            raise ValueError("指定初始场景与禁止绑定场景冲突")
        if meta.get("initialArena") != initial_arena:
            risks.append("初始场景与约定不符，核对默认平台和稳定 ID")
    if no_effects and (chart["effects"] or chart["meta"].get("initialState")):
        risks.append("关闭特效后仍有事件、开场状态或片段")
    if no_scenes and (chart["meta"].get("initialArena") or "arenaRefs" in chart["meta"] or
                      any(e["effectType"] == "ARENA" for e in chart["effects"])):
        risks.append("所选难度仍绑定场景或保留引用")
    if no_entrance and (report["entranceTracks"] or chart.get("noteAnimations") or
                        any("animation" in n for t in chart["tracks"] for n in t["notes"])):
        risks.append("仍有入场定义、绑定或单音覆盖")
    if grid is not None:
        w, h = map(int, grid_size(grid).split("x"))
    for track in chart["tracks"]:
        tid, speed = track["id"], track["speedEvents"]
        if fixed_space and not static_tracks and tid in report["manualPoseTracks"]:
            risks.append(f"轨道 {tid} 仍有空间通道")
        if constant_speed is not None and not static_tracks and (not speed or any(
                abs(e[key] - constant_speed) > 1e-6 for e in speed for key in ("startValue", "endValue"))):
            risks.append(f"轨道 {tid} 未保持约定恒速 {constant_speed:g}")
        if static_tracks and (not speed or tid in report["manualPoseTracks"] or any(
                e["startValue"] != 1 or e["endValue"] != 1 for e in speed)):
            risks.append(f"轨道 {tid} 未保持基础匀速静轨")
        if grid is not None:
            outside = [n["beat"] for n in track["notes"] if abs(n["pos"][0]) > w // 2 or
                       not 0 <= n["pos"][1] <= (0 if n["noteType"] == 2 else h - 1)]
            if outside:
                risks.append(f"轨道 {tid} 有 {len(outside)} 个节点超出新作网格，首处 {outside[0]} 拍")
    return risks


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("file", type=Path)
    ap.add_argument("--duration-ms", type=int, help="实际音频总毫秒")
    add_runtime_arguments(ap)
    args = ap.parse_args()
    path = args.file.resolve()
    if args.file.name not in NAMES or path.name != args.file.name or args.file.is_symlink():
        ap.error("仅检查明确指定的 world、nether、end 难度文件")
    if args.duration_ms is not None and args.duration_ms <= 0:
        ap.error("音长必须为正")
    try:
        chart = read_json(path)
        report = review(chart, args.duration_ms, tap=args.tap, all_findings=args.all_findings)
        for issue in runtime_risks(chart, report, duration=args.duration_ms, grid=args.grid, no_effects=args.no_effects,
                                   static_tracks=args.static_tracks, no_entrance=args.no_entrance,
                                   no_scenes=args.no_scenes, level=args.level,
                                   initial_arena=args.initial_arena, fixed_space=args.fixed_space,
                                   constant_speed=args.constant_speed, phrases=args.phrases, difficulty=path.stem):
            report["review"][issue] = {"count": 1, "examples": []}
    except (OSError, ValueError, KeyError, IndexError, TypeError, AttributeError, OverflowError, RecursionError) as exc:
        print("检查中止", exc, file=sys.stderr)
        return 2
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 1 if report["review"] else 0


if __name__ == "__main__":
    sys.exit(main())
