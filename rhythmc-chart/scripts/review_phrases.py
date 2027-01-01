"""Optional phrase-level checks shared by the RMCC and Maker project readers."""
from bisect import bisect_left, bisect_right
from collections import defaultdict
from math import ulp

from review_chart import KINDS, NAMES, REGISTERED, beat, clock, effect_span, fraction, mask_events

COLUMNS = {"id", "startBeat", "requireNotes", "forbidNotes", "allowEvents", "requireEvents",
           "arena", "noEntrance"}


def selection(row, name, valid):
    items = row.get(name, [])
    if not isinstance(items, list) or any(not isinstance(x, str) or x not in valid for x in items):
        raise ValueError(f"乐句 {row['id']} 的 {name} 含未知类型或不是数组")
    if len(set(items)) != len(items):
        raise ValueError(f"乐句 {row['id']} 的 {name} 有重复项")
    return set(items)


def carry_states(chart, rows, items):
    """Report declared state immediately after each boundary's same-beat events."""
    arena = chart["meta"].get("initialArena", "")
    masks = {i: (sorted(kinds), sorted(tracks)) for i, _, kinds, tracks in mask_events(chart, with_index=True)}
    hidden, live = ([], []), set()
    events = sorted(enumerate(chart["effects"]), key=lambda pair: pair[1]["beat"])
    cursor = 0
    for row, item in zip(rows, items):
        expected = item.get("arena")
        if "arena" in item and (not isinstance(expected, str) or expected != expected.strip()):
            raise ValueError("arena 应为稳定 ID 或表示默认平台的空串")
        start, end = row["startBeat"], row["endBeat"]
        switches = []
        while cursor < len(events):
            idx, e = events[cursor]
            if end is not None and e["beat"] >= end:
                break
            if e["beat"] > start:
                break
            cursor += 1
            kind, props = e["effectType"], e["properties"]
            if idx in masks:
                hidden = masks[idx]
            if kind == "ARENA" and idx in masks:
                arena = props["arena"].strip()
            elif kind == "TEXT_DISPLAY":
                live.add(props["id"])
            elif kind == "TEXT_DISPLAY_REMOVE":
                live.discard(props["id"])
        row["atStart"] = dict(arena=arena, textIds=sorted(live), hiddenTypes=hidden[0], hiddenTracks=hidden[1])
        # Only real changes after the boundary disturb a phrase's fixed arena.
        pos = cursor
        while pos < len(events) and (end is None or events[pos][1]["beat"] < end):
            idx, e = events[pos]
            if e["effectType"] == "ARENA" and idx in masks:
                switches.append(idx)
            pos += 1
        row["laterSwitches"] = switches
        if expected is not None and (expected != arena or switches):
            row["review"].append("场景与本句约定不符或句中另有切换")


def check_phrases(chart, plan, difficulty, duration=None):
    """Use exact runtime beats. The final row extends through every remaining object."""
    if (not isinstance(plan, dict) or set(plan) != {"difficulty", "rows"}
            or not isinstance(difficulty, str) or difficulty + ".rmcc" not in NAMES
            or plan["difficulty"] != difficulty):
        raise ValueError("乐句表只接受 difficulty 和 rows，且须与当前难度相符")
    items = plan["rows"]
    if not isinstance(items, list) or not items:
        raise ValueError("乐句表需要连续的非空分段")
    starts, ids, rows, checks = [], set(), [], []
    ms = clock(chart["meta"])
    for item in items:
        if not isinstance(item, dict) or set(item) - COLUMNS:
            raise ValueError("乐句表列名错误，不能忽略未知约定")
        key, b = item["id"], beat(item["startBeat"])
        if not isinstance(key, str) or not key.strip() or key != key.strip() or key in ids:
            raise ValueError("乐句 ID 缺失、含首尾空格或重复")
        if (not starts and b != 0) or (starts and b <= starts[-1]):
            raise ValueError("乐句表须从第 0 拍起严格递增")
        starts.append(b)
        ids.add(key)
        required = selection(item, "requireNotes", KINDS)
        forbidden = selection(item, "forbidNotes", KINDS)
        allowed = selection(item, "allowEvents", REGISTERED) if "allowEvents" in item else REGISTERED
        events = selection(item, "requireEvents", REGISTERED)
        if required & forbidden or events - allowed:
            raise ValueError(f"乐句 {key} 同时禁止并要求同一类型")
        if type(item.get("noEntrance", False)) is not bool:
            raise ValueError("noEntrance 必须是布尔值")
        checks.append((required, forbidden, allowed, events))
        rows.append(dict(id=key, startBeat=b, startMs=round(ms(b), 3), endBeat=None,
                         nodes=dict.fromkeys(KINDS, 0), eventStarts={}, lookGroups=0,
                         crossingHolds=[], crossingEvents=[], entranceCount=0, violations=[], review=[]))
        if len(rows) > 1:
            rows[-2]["endBeat"] = b
        if duration is not None and ms(b) > duration+1e-5:
            rows[-1]["review"].append("乐句起点超过音频末尾")
    carry_states(chart, rows, items)
    groups = defaultdict(list)
    looks = set()
    for track in chart["tracks"]:
        tid = track["id"]
        binding = track.get("noteAnimation")
        if binding:
            lead = -fraction(binding.get("startOffsetBeats", -4))
            length = fraction(binding.get("durationBeats", 1))
        for index, note in enumerate(track["notes"]):
            b, kind = note["beat"], KINDS[note["noteType"]]
            i = bisect_right(starts, b)-1
            row = rows[i]
            row["nodes"][kind] += 1
            if kind == "LOOK" and b not in looks:
                looks.add(b)
                row["lookGroups"] += 1
            if kind == "HOLD" and "holdGroup" in note:
                groups[tid, note["holdGroup"]].append(b)
            if kind in checks[i][1]:
                row["violations"].append(dict(track=tid, index=index, beat=b, kind=kind))
            override = note.get("animation", {})
            if binding and not override.get("disabled", False):
                delay = fraction(override.get("delayBeats", 0))
                begin = b - lead + min(delay, lead-length)
                finish = begin + length
                # Roundoff in calculated interval edges must not leak into an adjacent
                # phrase. Never round authored note beats or merge distinct LOOK groups.
                tolerance = min(length / 4, 4 * max(map(ulp, (b, lead, length, delay, begin, finish))))
                first = max(0, bisect_right(starts, begin + tolerance) - 1)
                # Assign pre-beat-zero animation to the opening phrase, even with a positive offset.
                stop = max(first + 1, bisect_left(starts, finish - tolerance))
                for j in range(first, stop):
                    rows[j]["entranceCount"] += 1
                    if items[j].get("noEntrance"):
                        rows[j]["violations"].append(dict(track=tid, index=index, beat=b, kind="entrance",
                                                          startBeat=begin, endBeat=finish))
    for ref, times in groups.items():
        for i in range(bisect_right(starts, min(times)), bisect_right(starts, max(times))):
            rows[i]["crossingHolds"].append(list(ref))
    for index, event in enumerate(chart["effects"]):
        b, kind = event["beat"], event["effectType"]
        i = bisect_right(starts, b)-1
        row = rows[i]
        counts = row["eventStarts"]
        counts[kind] = counts.get(kind, 0)+1
        if kind not in checks[i][2]:
            row["violations"].append(dict(event=index, beat=b, kind=kind))
        # Declared intervals only. Persistent states, overwrites and clears require playback.
        end = b + effect_span(kind, event["properties"])
        for j in range(i+1, len(rows)):
            if end <= starts[j] + 1e-9:
                break
            rows[j]["crossingEvents"].append(index)
    for row, (required, _, allowed, events) in zip(rows, checks):
        missing = sorted(k for k in required if not row["nodes"][k])
        if missing:
            row["review"].append("缺少指定音符 " + ", ".join(missing))
        if events - row["eventStarts"].keys():
            row["review"].append("缺少指定起始事件 " + ", ".join(sorted(events - row["eventStarts"].keys())))
        if row["violations"]:
            row["review"].append(f"出现 {len(row['violations'])} 个约定外的节点、入场或事件，见 violations")
        if any(chart["effects"][j]["effectType"] not in allowed for j in row["crossingEvents"]):
            row["review"].append("前句事件声明时长跨入本句，核对实际退出与允许范围")
    return rows
