"""Read-only static checks for one difficulty in a newly exported Maker project."""
import argparse
import hashlib
import json
import math
import re
import sys
from pathlib import Path
from zipfile import ZipFile, BadZipFile
from zlib import error as CompressionError

from review_chart import CHANNELS, NAMES, add_runtime_arguments, check_entrances, runtime_risks, beat, fraction, integer, number, read_json, review, unique

SECTIONS = ("workspace", "track-editor", "effect-editor", "effect-studio")
ARENA = r"arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}"


def require(ok, message):
    if not ok:
        raise ValueError(message)


def text(value):
    return isinstance(value, str) and value.strip()


def resource(base, relative):
    # Only canonical paths constructed here or validated by fullmatch.
    path = base
    for part in relative.split("/"):
        path = path / part
        require(not path.is_symlink() and path.resolve(strict=True).parts == path.parts,
                f"路径大小写不符或链接 {relative}")
    require(path.is_file() and path.stat().st_size, f"资源缺失或为空 {relative}")
    return path


def checked_json(raw):
    # parse_constant alone does not catch a finite literal overflowing to infinity.
    return json.loads(raw.decode("utf-8-sig"), object_pairs_hook=unique,
                      parse_float=lambda v: number(float(v)), parse_constant=number)


def manifest(path):
    try:
        import yaml
    except ImportError as exc:
        raise ValueError("完整工程检查需要 PyYAML，单谱检查可单独运行") from exc

    class Reader(yaml.SafeLoader):
        def construct_mapping(self, node, deep=False):
            pairs = self.construct_pairs(node, deep=deep)
            require(all(isinstance(k, str) for k, _ in pairs), "清单键需为字符串")
            require(len(dict(pairs)) == len(pairs), "清单键重复")
            return dict(pairs)

    try:
        data = yaml.load(path.read_text(encoding="utf-8-sig"), Loader=Reader)
    except yaml.YAMLError as exc:
        raise ValueError("manifest.yml 解析失败") from exc
    require(isinstance(data, dict) and text(data.get("name")) and text(data.get("composer")),
            "清单缺少曲名或曲师")
    require(1 <= integer(data["length"]) <= 2147483647, "清单音长无效")
    return data


def arena_changes(events):
    result = []
    for e in events:
        if e.get("effectType", e.get("eventType", "")).upper() in ("ARENA", "CHANGE_ARENA"):
            name = e.get("properties", e).get("arena")
            require(text(name), "切场缺少有效的场景引用")
            result.append((beat(e["beat"]), name.strip()))
    return sorted(result, key=lambda item: item[0])


def scene_geometry(info, risks):
    """Check the geometry declared by arena.json. Reading actual block data belongs to Maker."""
    require("namespace" not in info and "publisher" not in info, "RMA v2 不接受 namespace 或 publisher")
    if not all(k in info for k in ("name", "size", "anchor", "createdAt", "updatedAt")):
        if risks is not None:
            risks.append(f"场景 {info['id']} 的名称、尺寸、锚点或日期缺失，不能确认可导入")
    if "name" in info:
        require(text(info["name"]) and len(info["name"].encode("utf-16-le")) <= 128, "场景名称无效")
    if "size" not in info:
        return
    size = [integer(info["size"][k]) for k in ("width", "height", "length")]
    require(all(1 <= n <= 256 for n in size), "场景尺寸无效")
    def inside(point):
        return all(integer(point[k]) < n for k, n in zip("xyz", size))
    if "anchor" in info:
        require(inside(info["anchor"]), "场景锚点超出结构范围")
    colors = info.get("colors") or {}
    blocks = colors.get("frameBlocks") or []
    require(isinstance(blocks, list) and len(blocks) <= 16384 and all(inside(b) for b in blocks),
            "判定框坐标超出结构范围或数量过多")


def scenes(base, index, chart, source=None, risks=None):
    files = index["arenas"]
    require(isinstance(files, list) and all(isinstance(p, str) and
            re.fullmatch(r"arenas/[A-Za-z0-9_-]+\.r[1-9][0-9]*\.rma", p) for p in files)
            and len(set(files)) == len(files), "场景索引无效")
    meta = chart["meta"]
    used = {e["properties"]["arena"] for e in chart["effects"] if e["effectType"] == "ARENA"}
    if meta["initialArena"]:
        used.add(meta["initialArena"])
    refs = meta.get("arenaRefs", [])
    edited = set()
    if source is not None:
        # V2 also needs scenes in the editable source, even after compiler tail clipping.
        edited = {name for _, name in arena_changes(source["effects"])}
        initial = (source.get("initialArena") or "").strip()
        if initial:
            edited.add(initial)
    declared = {ref["ref"] for ref in refs}
    require(isinstance(refs, list) and len(declared) == len(refs) and
            used <= declared <= (used | edited), "场景引用与实际使用不一致")
    # Rhythmc3Files.discover/validateScenes opens the entire shared arena list even for
    # a single selected difficulty. Never open a neighbouring RMCC to infer its bindings.
    indexed = {}
    for filename in files:
        name, revision = filename[7:-4].split(".r")
        require(re.fullmatch(ARENA, name) and 0 < int(revision) <= 2147483647, "场景 ID 或修订无效")
        require(name not in indexed, "场景索引重复使用同一稳定 ID，不能并列多个修订")
        indexed[name] = (int(revision), filename)
    require(edited <= indexed.keys(), "编辑源引用的场景缺失或修订不唯一")
    expected = {}
    for ref in refs:
        name, rev = ref["ref"], integer(ref["revision"])
        require(indexed.get(name) == (rev, ref["file"]), "场景文件与索引不一致")
        expected[name] = ref["structureHash"]
    for name, (rev, filename) in indexed.items():
        path = resource(base, filename)
        require(path.stat().st_size <= 64 * 1024**2, "场景包过大")
        with ZipFile(path) as pack:
            limits = {"arena.json": 1024**2, "structure.schem": 256 * 1024**2,
                      "preview.png": 2 * 1024**2, "LICENSE.txt": 16384}
            require(len(set(pack.namelist())) == len(pack.namelist()) and
                    all(i.filename in limits and i.file_size <= limits[i.filename] for i in pack.infolist()),
                    "场景包条目重复、未知或过大")
            info = checked_json(pack.read("arena.json"))
            require(info["format"] == "rma" and integer(info["version"]) == 2 and
                    info["id"] == name and integer(info["revision"]) == rev, "场景包身份不一致")
            scene_geometry(info, risks)
            digest = hashlib.sha256()
            with pack.open("structure.schem") as stream:
                while chunk := stream.read(65536):
                    digest.update(chunk)
            require(pack.getinfo("structure.schem").file_size > 0 and digest.hexdigest() == info["structureHash"]
                    and (name not in expected or info["structureHash"] == expected[name]), "场景结构哈希不一致")
    return len(refs)


def authored_points(channel, lane, events):
    """Compare the authored row with its RMCD point segments, never with optimized RMCC."""
    authored = bool(events and events[0].get("pointDivision") is not None)
    if lane["authored"] != authored:
        return False
    if not authored:
        return True
    points = lane["points"]
    if not lane["fixedStart"] or not 1 <= len(points) <= 4097 or len(events) != len(points):
        return False
    expected = re.sub(r"([a-z])([A-Z])", r"\1_\2", channel.removesuffix("Events")).upper()
    for i, (p, segment) in enumerate(zip(points, events)):
        at = beat(p["beat"])
        if (p["channel"] != expected or at != beat(segment["startBeat"]) or
                (at != 0 if i == 0 else at <= points[i - 1]["beat"])):
            return False
        outgoing = number(segment["startValue"])
        incoming = number(events[i - 1]["endValue"]) if i else outgoing
        jump = incoming != outgoing or segment.get("pointJump") is True
        if (number(p["out"]) != outgoing or number(p["in"]) != incoming or p["jump"] is not jump
                or integer(p["curve"]) != integer(segment["easingType"])):
            return False
        pos = p.get("position")
        if pos is not None:
            whole, num, den = (integer(pos[k]) for k in ("whole", "numerator", "denominator"))
            if not (1 <= den <= 1000 and num < den and abs(whole + num / den - at) < 1e-9):
                return False
        if (pos["denominator"] if pos else 0) != integer(segment["pointDivision"]):
            return False
    return True


def editors(parts, chart, risks, studio_required, with_source=False):
    ws, tr, classic, studio = (parts[k] for k in SECTIONS)
    w, h = integer(ws["trackWidth"]), integer(ws["trackHeight"])
    require(w in (1, 3, 5, 7, 9) and 3 <= h <= 5 and 1 <= integer(ws["divisionsPerBeat"]) <= 32,
            "工作区网格或细分无效")
    require(isinstance(ws["chartVersion"], str), "缺少谱面版本字符串")
    beat(ws.get("playbackStartBeat", 0))
    tracks = {str(t["id"]): t for t in chart["tracks"]}
    ids = {t["id"] for t in chart["tracks"]}
    nxt = integer(tr["nextTrackId"])
    require(integer(tr["activeTrack"]) in ids and 0 < nxt < 2147483647 and nxt not in ids,
            "当前轨或下一轨号无效")
    keys = set(map(str, ids))
    for key, name in tr["trackNames"].items():
        require(key in keys and text(name) and len(name.encode("utf-16-le")) <= 96 and
                not re.search(r"[\x00-\x1f\x7f-\x9f]", name), "轨道名称或归属无效")
    points = tr["trackPoints"]
    require(integer(points["version"]) == 1 and isinstance(points["tracks"], dict)
            and isinstance(tr.get("unitSpeedTracks", {}), dict), "轨道控制点结构无效")
    beat(points["throughBeat"])
    if set(points["tracks"]) != keys:
        risks.append("控制点分区未与轨号逐一对应")
    for key, lanes in points["tracks"].items():
        for channel in CHANNELS:
            lane = lanes.get(channel, {})
            if lane.get("preserveOriginal") is True:
                continue
            if not (type(lane.get("authored")) is bool and type(lane.get("fixedStart")) is bool
                    and isinstance(lane.get("points"), list)):
                risks.append(f"轨道 {key} 的 {channel} 源控制点缺失或结构异常")
            elif with_source and key in tracks and not authored_points(channel, lane, tracks[key].get(channel, [])):
                risks.append(f"轨道 {key} 的 {channel} 控制点与编辑源不符")
    require("groups" not in classic and "second" not in classic, "经典特效分区混入二代数据")
    groups, layout = studio.get("groups", []), studio.get("layout", {})
    require(isinstance(groups, list) and isinstance(layout, dict), "二代分组或布局类型无效")
    if studio_required and (not groups or not layout):
        risks.append("要求特效编辑器 2.0，缺少分组或布局")
    end = 0
    for group in groups:
        first, events, draft = integer(group["first"]), group["events"], group["draft"]
        require(first >= end and isinstance(events, list) and events and isinstance(draft, dict) and draft,
                "二代分组重叠、乱序或内容为空")
        end = first + len(events)
        require(end <= len(chart["effects"]), "二代分组越界")
        for i, e in enumerate(events, first):
            event = chart["effects"][i]
            require(e["effectType"] == event.get("eventType", event.get("effectType")), f"二代事件类型错位 {i}")
            if with_source:
                # EffectClips.groups compares the source event after codec normalization.
                # Do not compare milliseconds in these groups with beat durations in RMCC.
                require(beat(e["beat"]) == beat(event["beat"]), f"二代事件拍点错位 {i}")
                saved, original = e["properties"], event["properties"]
                if any(saved.get(k) != original[k] for k in
                       ("id", "text", "contents", "arena", "duration", "targetOpacity")
                       if k in original and (k != "text" or k in saved)):
                    risks.append(f"二代事件参数与编辑源不同 {i}，核对参数迁移及重开时是否过滤")
    return f"{w}x{h}", len(groups)


def compound_leaves(draft, track_ids, depth=0, origin=0, lo=0, hi=float("inf"), saved=False):
    """Count active text leaves after clipping to every ancestor's window."""
    require(isinstance(draft, dict) and draft.get("eventType") == "TEXT_DISPLAY"
            and isinstance(draft.get("frames"), list) and isinstance(draft.get("properties"), dict),
            "复合片段只允许有参数与关键帧列表的文本展示实体")
    start = number(origin + beat(draft["beat"]))
    span = number(draft["span"])
    require(span > 0, "文本图层时长无效")
    lo, hi = max(lo, start), min(hi, number(start + span))
    for key in ("cutSource", "cutLeft", "cutRight"):
        if key in draft:
            require(not saved, "切分关联不能递归引用切分")
            compound_leaves(draft[key], track_ids, depth, saved=True)
    if "compound" not in draft:
        return int(hi - lo >= 1e-8)

    meta = draft["compound"]
    require(depth < 8 and isinstance(meta, dict) and text(meta.get("name")), "复合片段超过八层或名称无效")
    base = number(start - number(meta.get("in", 0)))
    pivot = meta.get("pivot")
    require(isinstance(pivot, list) and len(pivot) == 3, "复合片段旋转中心无效")
    for v in pivot:
        number(v)
    follow = number(meta.get("follow", -1))
    require(follow == -1 or follow in track_ids, "复合片段跟随轨不存在")
    for key in ("frames", "trimKeys"):
        keys = draft.get(key, [])
        require(isinstance(keys, list), "复合片段关键帧列表无效")
        for frame in keys:
            require(re.fullmatch(r"(?:position|rotation|scale)(?:\.[XYZ])?|targetOpacity", frame["channel"]),
                    "复合片段整体仅支持变换与不透明度")
    motions = draft.get("motions", [])
    require(isinstance(motions, list) and all(m["preset"] != "TYPEWRITER" for m in motions),
            "整体动画无效，打字机只能用于单个文本图层")
    rows, layers = meta["layout"], meta["layers"]
    require(isinstance(rows, dict) and not any(rows.get(k) is not None for k in ("groups", "second"))
            and isinstance(layers, list) and layers and isinstance(rows.get("positions"), list)
            and len(rows["positions"]) == len(layers) and isinstance(rows.get("tracks"), list),
            "复合片段内部布局与图层数量不符")
    ids = set()
    for row in rows["tracks"]:
        require(row["type"] == "TEXT_DISPLAY" and text(row["id"]) and row["id"] not in ids,
                "复合片段内部轨道无效或重复")
        ids.add(row["id"])
    total = 0
    for pos, child in zip(rows["positions"], layers):
        require(pos["trackId"] in ids and 1 <= integer(pos["denominator"]) <= 32
                and abs(number(pos["beat"]) - beat(child["beat"])) <= 1e-7,
                "复合片段图层位置或局部拍点错位")
        total += compound_leaves(child, track_ids, depth + 1, base, lo, hi)
    return total


def section_value(value):
    """MakerRmcd serializes null fields, MakerProject omits them in JSON objects."""
    if isinstance(value, dict):
        return {k: section_value(v) for k, v in value.items() if v is not None}
    if isinstance(value, list):
        return [section_value(v) for v in value]
    if isinstance(value, bool):
        return ("boolean", value)  # JSON false and numeric zero are different settings.
    return value


def check_compounds(source, studio, runtime, version, required, risks):
    ids = {t["id"] for t in source["tracks"]}

    def trees(groups):
        result = []
        for group in groups:
            draft = group["draft"]
            if "compound" in draft:
                leaves = compound_leaves(draft, ids)
                require(leaves, "复合片段裁剪范围内没有文本图层")
                result.append((integer(group["first"]), section_value(draft), leaves))
        return result

    sections = trees(studio.get("groups", []))
    if version == 2:
        layout = source.get("effectEditorLayout") or {}
        originals = trees(layout.get("groups") or [])
        require(originals == sections, "编辑源和二代分区的复合片段不一致")
        require(section_value(layout.get("groups") or []) == section_value(studio.get("groups", [])),
                "编辑源和二代分区的片段、事件或关联组不一致")
    for event in runtime["effects"]:
        require("compound" not in event and "compound" not in event.get("properties", {}),
                "运行谱误含复合片段草稿")
    if required and not sections:
        risks.append("要求保留文本复合片段，未找到对应草稿")
    if sections and not any(e["effectType"] == "TEXT_DISPLAY" for e in runtime["effects"]):
        risks.append("复合片段缺少运行谱文本创建事件，请复核展开与优化")
    return dict(groups=len(sections), visibleLeaves=sum(count for _, _, count in sections))


def verified_json(path, expected):
    raw = path.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == expected, f"{path.name} 校验失败")
    return checked_json(raw)


def source_bindings(src, parts, runtime, risks):
    """Check the data Maker actually reopens, before reviewing compiler-dependent differences."""
    meta = runtime["meta"]
    if "level" in src and number(src["level"]) != meta["level"]:
        risks.append("编辑源和运行谱定数不同")
    if "offsetMillis" in src and number(src["offsetMillis"]) != meta["offset"]:
        risks.append("编辑源和运行谱偏移不同")
    bpms = src.get("bpms") or [dict(beat=0, bpm=src["bpm"])]
    if [(beat(p["beat"]), number(p["bpm"])) for p in bpms] != [
            (p["beat"], p["bpm"]) for p in meta["bpms"]]:
        risks.append("编辑源和运行谱的分段 BPM 不同")
    if (src.get("initialArena") or "").strip() != meta["initialArena"]:
        risks.append("编辑源和运行谱初始场景不同")

    if arena_changes(src["effects"]) != arena_changes(runtime["effects"]):
        risks.append("编辑源和运行谱切场拍点、顺序或目标不同，核对曲尾裁剪及资源")
    if "version" in src and src["version"] != parts["workspace"]["chartVersion"]:
        risks.append("编辑源和工作区的谱面版本不同")
    tr = parts["track-editor"]
    names = {str(t["id"]): t["name"] for t in src["tracks"] if text(t.get("name"))}
    if names != tr["trackNames"] or src.get("editorNextTrackId", tr["nextTrackId"]) != tr["nextTrackId"]:
        risks.append("编辑源和轨道分区的轨道名称或下一轨号不同")
    layout = src.get("effectEditorLayout") or {}
    classic = {k: v for k, v in layout.items() if k not in ("groups", "second")}
    saved = {k: v for k, v in parts["effect-editor"].items() if k not in ("section", "difficulty", "formatVersion")}
    if section_value(classic) != section_value(saved):
        risks.append("编辑源和经典特效分区的布局不同")
    studio = parts["effect-studio"].get("layout", {})
    if (layout.get("second") is not None or any(studio.values())) and (
            section_value(layout.get("second")) != section_value(studio)):
        risks.append("编辑源和二代特效分区的布局不同")


def source_position(note):
    # Local Z is the editor timeline. Only sourceZ supplies a spatial Z.
    height = 65 if note["type"] == 2 else 66
    return tuple(number(note.get("source" + axis) if note.get("source" + axis) is not None else fallback)
                 for axis, fallback in (("X", note.get("x", 0)), ("Y", note.get("y", height) - height), ("Z", 0)))


def song_details(src, meta, song, risks):
    """Compare portable fields as written by Rhythmc3Exporter, including YAML line separators."""
    def yaml_text(value):
        return re.sub("[\u0085\u2028\u2029]", " ", value or "")

    for key, field, label in (("artist", "composer", "曲师"), ("description", "description", "描述"),
                              ("alias", "alias", "别名")):
        if key in src and yaml_text(src[key]) != song.get(field, ""):
            risks.append(f"编辑源与共享清单的{label}不同")
    if "comments" in src:
        comments = src["comments"] or []
        if comments != meta.get("comments", []) or [yaml_text(c) for c in comments] != song.get("comments", []):
            risks.append("编辑源、运行谱与共享清单的注释不同，核对各档提示")
    if "charter" in src:
        charter = src["charter"] if text(src["charter"]) else "Unknown"
        if meta.get("charters") != [charter]:
            risks.append("编辑源与运行谱谱师不同，保留多人署名原件并核对重导")
    if "durationSeconds" in src:
        duration = math.floor(number(src["durationSeconds"]) * 1000 + 0.5)
        if max(1, min(2147483647, duration)) != song["length"]:
            risks.append("编辑源与共享清单音长不同，核对音频版本")
    item = src["coverItemId"]
    if not re.fullmatch(r"(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+", item):
        risks.append("编辑源曲绘物品标识格式异常，核对导出回退值")
    elif "icon" in song and item.split(":")[-1].upper() != song["icon"]:
        risks.append("编辑源曲绘物品与共享清单图标不同")


def note_relationships(src, runtime, risks):
    """Check grouped membership and entrance timing independently of optimized track/group IDs."""
    def signatures(source):
        holds, entrances = {}, []
        if source:
            tracks = {t["id"]: t for t in src["tracks"]}
            pairs = ((tracks[n["trackId"]], n) for n in src["notes"] if not n.get("visualOnly", False))
        else:
            pairs = ((t, n) for t in runtime["tracks"] for n in t["notes"])
        for track, note in pairs:
            kind = note["type" if source else "noteType"]
            pos = source_position(note) if source else tuple(note["pos"])
            if kind == 2 and note.get("holdGroup", -1) >= 0:
                key = track["id"], integer(note["holdGroup"])
                holds.setdefault(key, []).append((*pos, note["beat"]))
            binding = track.get("entrance" if source else "noteAnimation")
            if binding is None:
                continue
            if source:
                lead, span = number(binding.get("lead", 4)), number(binding.get("duration", 1))
                disabled, delay = note.get("animationDisabled", False), number(note.get("animationDelayBeats", 0))
            else:
                lead = -fraction(binding.get("startOffsetBeats", -4))
                span = fraction(binding.get("durationBeats", 1))
                override = note.get("animation", {})
                disabled, delay = override.get("disabled", False), fraction(override.get("delayBeats", 0))
            # LosslessPasses.cleanOverride truncates delay and clears it on disabled notes.
            delay = 0 if disabled else max(0, min(lead - span, delay))
            entrances.append((kind, *pos, note["beat"], disabled, binding.get("hideBeforeStart", True),
                              lead, span, delay))
        return sorted(sorted(group) for group in holds.values()), sorted(entrances)

    def same_rows(left, right):
        return len(left) == len(right) and all(abs(x - y) <= 1e-9
                for row, other in zip(left, right) for x, y in zip(row, other))

    source_groups, source_entrances = signatures(True)
    groups, entrances = signatures(False)
    if len(source_groups) != len(groups) or not all(same_rows(a, b) for a, b in zip(source_groups, groups)):
        risks.append("编辑源与运行谱 HOLD 分组成员不同，核对拆组、合轨与去重")
    if not same_rows(source_entrances, entrances):
        risks.append("编辑源与运行谱的入场时序或单音覆盖不同，核对绑定、禁用及延迟")


def source_chart(base, key, entry):
    """Use the same checked v2 source for delivery and scene binding."""
    require(key + ".rmcc" in NAMES, "编辑源难度未确认")
    target = f"maker/{key}/chart.rmcd"
    require(entry["source"] == target, "编辑源路径不符")
    doc = verified_json(resource(base, target), entry["sha256"])
    require(doc["format"] == "rhythmc-maker-rmcd" and integer(doc["formatVersion"]) == 1
            and isinstance(doc["fractions"], dict), "Maker 编辑源格式不符")
    src = doc["chart"]
    for field in ("tracks", "notes", "effects", "speedEvents"):
        require(isinstance(src[field], list) and len(src[field]) == integer(doc[field]),
                f"编辑源 {field} 计数不符")
    require(text(src["title"]) and number(src["bpm"]) > 0 and
            src.get("difficulty") == {"world": "WD", "nether": "NR", "end": "ED"}[key],
            "编辑源曲名、BPM 或难度缺失或不符")
    return src


def maker_source(base, key, entry, parts, runtime, risks):
    workspace = parts["workspace"]
    src = source_chart(base, key, entry)
    for a, b in (("laneCount", "trackWidth"), ("trackHeight", "trackHeight"),
                 ("divisionsPerBeat", "divisionsPerBeat")):
        require(integer(src[a]) == integer(workspace[b]), "编辑源工作区不符")
    require(text(src["coverItemId"]), "编辑源缺少曲绘物品")
    ids = {integer(t["id"]) for t in src["tracks"]}
    require(0 in ids, "编辑源缺少轨道 0")
    for track in src["tracks"]:
        entrance = track.get("entrance")
        if entrance is None:
            continue
        # Maker NoteEntranceAnimation.definition uses an inline definition first,
        # otherwise a built-in preset. The exporter can rename presets on conflict.
        preset = entrance.get("preset", "grow")
        definition = entrance.get("definition")
        if definition is None:
            require(preset in ("pop", "drop", "rise", "spin", "grow"),
                    f"编辑源轨道 {track['id']} 缺少自定义入场关键帧")
        else:
            check_entrances({preset: definition})
        require(0 < number(entrance.get("duration", 1)) <= number(entrance.get("lead", 4))
                and type(entrance.get("hideBeforeStart", True)) is bool, "编辑源入场时长或隐藏设置无效")
    require(len(ids) == len(src["tracks"]) and all(integer(n["trackId"]) in ids for n in src["notes"]),
            "编辑源轨号重复或音符轨道不存在")
    source_bindings(src, parts, runtime, risks)
    # IDs can change and the writer reconstructs fractions within 1e-9 beat. Keep
    # multiplicity and compare positions separately so reordering cannot mask a moved note.
    notes = [n for n in src["notes"] if not n.get("visualOnly", False)]
    actual = [n for t in runtime["tracks"] for n in t["notes"]]

    def match(left, right):
        return len(left) == len(right) and all(k == j and abs(b - a) <= 1e-9
                for (k, b), (j, a) in zip(sorted(left), sorted(right)))

    if not match([(integer(n["type"]), beat(n["beat"])) for n in notes],
                 [(n["noteType"], n["beat"]) for n in actual]):
        risks.append("编辑源与运行谱的拍点或音符类型计数不同，复核分数拍、长按与编译结果")
    elif not match([((n["type"], source_position(n)), n["beat"]) for n in notes],
                   [((n["noteType"], tuple(n["pos"])), n["beat"]) for n in actual]):
        risks.append("编辑源与运行谱的音符局部落点不同，复核编译变换和真实判定面")
    else:
        note_relationships(src, runtime, risks)
    if ids != {t["id"] for t in runtime["tracks"]}:
        risks.append("源轨与运行轨集合不同，核对合轨、显隐、文字跟随和绑轨记录")
    return src


def inspect(path, duration=None, grid=None, no_effects=False, static_tracks=False,
            no_entrance=False, no_scenes=False, require_studio=False, require_compound=False, *, tap=None,
            level=None, initial_arena=None, all_findings=False, fixed_space=False, constant_speed=None, phrases=None,
            require_source=False):
    require(path.name in NAMES, "仅指定 world.rmcc、nether.rmcc 或 end.rmcc")
    require(duration is None or integer(duration) > 0, "音长必须为正")
    base, key = path.parent.resolve(strict=True), path.stem
    chart = read_json(resource(base, path.name))
    require(not any((base / x).exists() for x in ("export.json", "layout.json", "maker/layout.json")),
            "新工程混入旧布局")
    index = read_json(resource(base, "maker/project.json"))
    version = integer(index["formatVersion"])
    require(index["format"] == "rhythmc-maker" and version in (1, 2) and
            index["manifest"] == "manifest.yml" and text(index["chartId"]) and text(index["exportedAt"]),
            "工程索引或版本无效")
    song = manifest(resource(base, "manifest.yml"))
    require(index["title"] == song["name"], "曲名与索引不一致")
    require(re.fullmatch(r"audio\.(?i:mp3|flac|ogg|wav|m4a|aac)", index["audio"]), "音频索引无效")
    resource(base, index["audio"])
    entry = index["difficulties"][key]
    require(entry["chart"] == path.name, "难度文件索引不符")
    require(version == 2 or not ("sections" in entry or "source" in entry), "索引版本混用")
    require(not require_source or version == 2, "完整交付需要 v2 索引和独立编辑源，旧工程请另存后再验")
    parts = {}
    for section in SECTIONS:
        target = f"maker/{key}/{section}.json"
        require(entry[section] == target, f"{section} 路径不符")
        file = resource(base, target)
        data = verified_json(file, entry["sections"][section]) if version == 2 else read_json(file)
        require(integer(data["formatVersion"]) == version and data["difficulty"] == key and
                data["section"] == section, f"{section} 分区头不符")
        parts[section] = data

    report = review(chart, duration or song["length"], tap=tap, all_findings=all_findings)
    risks = []
    source = maker_source(base, key, entry, parts, chart, risks) if version == 2 else chart
    actual, count = editors(parts, source, risks, require_studio or require_compound, version == 2)
    compounds = check_compounds(source, parts["effect-studio"], chart, version, require_compound, risks)
    if version == 2:
        song_details(source, chart["meta"], song, risks)
        if source["title"] != index["title"]:
            risks.append("编辑源与工程索引曲名不同，复核所选版本及共享清单")
    scene_count = scenes(base, index, chart, source if version == 2 else None, risks)
    if duration and duration != song["length"]:
        risks.append("实测音长与清单不一致")
    if grid and grid != actual:
        risks.append("工作区与指定网格不一致")
    risks.extend(runtime_risks(chart, report, duration=duration or song["length"], grid=actual, no_effects=no_effects,
                               static_tracks=static_tracks, no_entrance=no_entrance,
                               no_scenes=no_scenes, level=level, initial_arena=initial_arena,
                               fixed_space=fixed_space, constant_speed=constant_speed, phrases=phrases, difficulty=key))
    if version == 2 and no_effects and source["effects"] and not chart["effects"]:
        risks.append("编辑源仍有特效事件")
    if version == 2 and no_effects and any(
            (source.get(k) or "").strip().upper() not in ("", "不设置", "UNSET")
            for k in ("initialTime", "initialWeather", "initialGlowColor")):
        risks.append("编辑源仍有开场表现")
    if no_effects and count:
        risks.append("关闭特效后仍有二代片段")
    if version == 2 and (static_tracks or fixed_space or constant_speed is not None):
        for track in source["tracks"]:
            tid = track["id"]
            if (static_tracks or fixed_space) and any(track.get(ch) for ch in CHANNELS[1:]):
                risks.append(f"编辑源轨道 {tid} 仍有空间运动")
            required_speed = 1 if static_tracks else constant_speed
            if required_speed is not None:
                events = track.get("speedEvents") or (source["speedEvents"] if tid == 0 else [])
                if any(abs(number(e[k]) - required_speed) > 1e-6 for e in events for k in ("startValue", "endValue")):
                    risks.append(f"编辑源轨道 {tid} 未保持约定恒速 {required_speed:g}")
    source_entrance = version == 2 and (source.get("noteAnimations") or
            any(t.get("entrance") for t in source["tracks"]) or
            any(n.get("animationDisabled") or n.get("animationDelayBeats") for n in source["notes"]))
    if no_entrance and source_entrance:
        risks.append("编辑源仍有入场绑定或单音覆盖")
    report["project"] = dict(difficulty=key, formatVersion=version, grid=actual, studioGroups=count, scenes=scene_count,
                             indexedScenes=len(index["arenas"]),
                             compounds=compounds, declaredMs=song["length"], measuredMs=duration, review=risks)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path", type=Path)
    parser.add_argument("--duration-ms", dest="duration", type=int, help="外部实测音长毫秒")
    add_runtime_arguments(parser)
    parser.add_argument("--require-compound", action="store_true", help="要求保留文本复合片段及二代布局")
    parser.add_argument("--require-studio", action="store_true")
    parser.add_argument("--require-source", action="store_true", help="完整交付要求 v2 索引及可移植编辑源")
    try:
        result = inspect(**vars(parser.parse_args()))
    except (OSError, ValueError, KeyError, IndexError, TypeError, AttributeError, OverflowError,
            RuntimeError, BadZipFile, CompressionError, EOFError) as exc:
        print("工程检查中止", exc, file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 1 if result["review"] or result["project"]["review"] else 0


if __name__ == "__main__":
    sys.exit(main())
