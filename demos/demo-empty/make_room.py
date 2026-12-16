"""demo-empty (F3-021): writes small glTF levels as self-contained .gltf files (buffers as data URIs). Each node is a
unit box (x, z -0.5..0.5, y 0..1) placed and scaled by its node transform, the way a level authored in Blender with
custom properties exports ("Include > Custom Properties" ticked, "+Y up").

room.gltf        demo-empty's test room: floor, four walls, a column, a crate prefab node, a player spawn point and a
                 point light
level-test.gltf  ember-core's LevelLoaderTest level (every node rule, nested nodes, all three light types)
level-words.gltf ember-core's LevelWordTest level (F3-062)
level-bad.gltf   ember-core's LevelLoaderTest level with invalid properties
room-*.gltf      ember-core's RoomModulesTest room modules (F3-035, 12 m cells): a 1 x 1 room with four sockets, a
                 2 x 1 hall with a socket under a turned parent, and two broken rooms

Usage: python make_room.py room <output folder>
       python make_room.py test <output folder>
       python make_room.py rooms <output folder>
"""
import base64
import json
import math
import struct
import sys
from pathlib import Path

FLOAT = 5126


def box():
    """A unit box with flat normals: x, z -0.5..0.5, y 0..1."""
    lo, hi = -0.5, 0.5
    faces = [  # (normal, four corners counter-clockwise seen from outside)
        ((0, 0, 1), [(lo, 0, hi), (hi, 0, hi), (hi, 1, hi), (lo, 1, hi)]),
        ((0, 0, -1), [(hi, 0, lo), (lo, 0, lo), (lo, 1, lo), (hi, 1, lo)]),
        ((1, 0, 0), [(hi, 0, hi), (hi, 0, lo), (hi, 1, lo), (hi, 1, hi)]),
        ((-1, 0, 0), [(lo, 0, lo), (lo, 0, hi), (lo, 1, hi), (lo, 1, lo)]),
        ((0, 1, 0), [(lo, 1, hi), (hi, 1, hi), (hi, 1, lo), (lo, 1, lo)]),
        ((0, -1, 0), [(lo, 0, lo), (hi, 0, lo), (hi, 0, hi), (lo, 0, hi)]),
    ]
    pos, nor = [], []
    for n, (a, b, c, d) in faces:
        for p in (a, b, c, a, c, d):
            pos += list(p)
            nor += list(n)
    return pos, nor


def material(name, color):
    return {"name": name, "pbrMetallicRoughness": {"baseColorFactor": color + [1.0], "metallicFactor": 0.0,
                                                   "roughnessFactor": 0.85}}


def yaw(degrees):
    """A rotation quaternion (x, y, z, w) about +Y."""
    h = math.radians(degrees) / 2
    return [0.0, math.sin(h), 0.0, math.cos(h)]


def pitch(degrees):
    """A rotation quaternion (x, y, z, w) about +X."""
    h = math.radians(degrees) / 2
    return [math.sin(h), 0.0, 0.0, math.cos(h)]


def level(nodes, roots, materials, lights, generator):
    """nodes: dicts with an optional "mat" (material index) for mesh nodes."""
    pos, nor = box()
    data = struct.pack("<%df" % len(pos), *pos) + struct.pack("<%df" % len(nor), *nor)
    count = len(pos) // 3
    meshes = []
    out = []
    for node in nodes:
        node = dict(node)
        mat = node.pop("mat", None)
        if mat is not None:
            meshes.append({"primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1}, "material": mat}]})
            node["mesh"] = len(meshes) - 1
        out.append(node)
    doc = {
        "asset": {"version": "2.0", "generator": "Ember3D demo-empty make_room.py (" + generator + ")"},
        "scene": 0, "scenes": [{"nodes": roots}], "nodes": out, "meshes": meshes, "materials": materials,
        "buffers": [{"byteLength": len(data),
                     "uri": "data:application/octet-stream;base64," + base64.b64encode(data).decode()}],
        "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": count * 12, "target": 34962},
                        {"buffer": 0, "byteOffset": count * 12, "byteLength": count * 12, "target": 34962}],
        "accessors": [{"bufferView": 0, "componentType": FLOAT, "count": count, "type": "VEC3",
                       "min": [-0.5, 0.0, -0.5], "max": [0.5, 1.0, 0.5]},
                      {"bufferView": 1, "componentType": FLOAT, "count": count, "type": "VEC3"}],
    }
    if lights:
        doc["extensionsUsed"] = ["KHR_lights_punctual"]
        doc["extensions"] = {"KHR_lights_punctual": {"lights": lights}}
    return doc


def room():
    mats = [material("floor", [0.45, 0.42, 0.38]), material("wall", [0.75, 0.68, 0.55]),
            material("column", [0.55, 0.6, 0.7]), material("placeholder", [1.0, 0.0, 1.0])]
    outline = {"Outline.width": 2.5}
    nodes = [
        {"name": "floor", "mat": 0, "translation": [0, -0.21, 0], "scale": [12, 0.2, 12],
         "extras": {"collider": "box"}},
        {"name": "wall-n", "mat": 1, "translation": [0, 0, -6], "scale": [12, 2, 0.4],
         "extras": dict(outline, collider="box")},
        {"name": "wall-s", "mat": 1, "translation": [0, 0, 6], "scale": [12, 1, 0.4],
         "extras": dict(outline, collider="box")},
        {"name": "wall-e", "mat": 1, "translation": [6, 0, 0], "rotation": yaw(90), "scale": [12, 2, 0.4],
         "extras": dict(outline, collider="box")},
        {"name": "wall-w", "mat": 1, "translation": [-6, 0, 0], "rotation": yaw(90), "scale": [12, 1, 0.4],
         "extras": dict(outline, collider="box")},
        {"name": "column", "mat": 2, "translation": [2.5, 0, -2], "rotation": yaw(45), "scale": [0.8, 3, 0.8],
         "extras": {"Outline.width": 3, "collider": "box"}},
        {"name": "crate-1", "mat": 3, "translation": [-2, 0, 1.5], "rotation": yaw(30),
         "extras": {"prefab": "prefab.crate"}},
        {"name": "spawn-player", "translation": [0, 0, 3], "extras": {"spawn": "player"}},
        {"name": "lamp", "translation": [0, 3, 0], "extensions": {"KHR_lights_punctual": {"light": 0}}},
    ]
    lights = [{"name": "lamp", "type": "point", "color": [1.0, 0.85, 0.6], "intensity": 25.0, "range": 12.0}]
    return level(nodes, list(range(len(nodes))), mats, lights, "room")


def test_level():
    mats = [material("grey", [0.5, 0.5, 0.5])]
    nodes = [
        {"name": "floor", "mat": 0, "translation": [0, -0.1, 0], "scale": [10, 0.1, 10]},              # 0
        {"name": "wall", "mat": 0, "translation": [0, 0, 5], "scale": [10, 2, 0.5],                     # 1
         "extras": {"Outline.width": 3, "collider": "box", "note": "north"}},
        {"name": "group", "translation": [2, 0, 0], "rotation": yaw(90), "children": [3]},             # 2
        {"name": "pillar", "mat": 0, "translation": [1, 0, 0], "scale": [1, 3, 2]},                    # 3
        {"name": "crate-1", "mat": 0, "translation": [3, 0, 3], "rotation": yaw(90),                    # 4
         "scale": [0.5, 0.5, 0.5], "extras": {"prefab": "prefab.box", "Outline.width": 5}},
        {"name": "spawn-player", "translation": [-3, 0, -3], "rotation": yaw(180),                    # 5
         "extras": {"spawn": "player"}},
        {"name": "spawn-enemy", "translation": [4, 0, -4], "extras": {"spawn": "enemy"}},             # 6
        {"name": "lamp", "translation": [0, 3, 0], "extensions": {"KHR_lights_punctual": {"light": 0}}},  # 7
        {"name": "sun", "rotation": pitch(-90), "extensions": {"KHR_lights_punctual": {"light": 1}}},  # 8
        {"name": "torch", "translation": [1, 2, 1], "extensions": {"KHR_lights_punctual": {"light": 2}}},  # 9
        {"name": "blocker", "mat": 0, "translation": [-4, 0, 0], "extras": {"hidden": True, "collider": "box"}},  # 10
        {"name": "door-trigger", "translation": [0, 0, 4], "extras": {"trigger": "door"}},           # 11
        {"name": "empty", "translation": [9, 9, 9]},                                                   # 12
    ]
    lights = [
        {"name": "lamp", "type": "point", "color": [1.0, 0.5, 0.25], "intensity": 12.0, "range": 8.0},
        {"name": "sun", "type": "directional", "color": [1.0, 1.0, 0.9], "intensity": 2.5},
        {"name": "torch", "type": "spot", "color": [0.2, 0.4, 1.0], "intensity": 30.0,
         "spot": {"innerConeAngle": math.radians(10), "outerConeAngle": math.radians(30)}},
    ]
    return level(nodes, [0, 1, 2, 4, 5, 6, 7, 8, 9, 10, 11, 12], mats, lights, "test")


def words_level():
    """The made-up level word "coat" on a drawn, a hidden, an empty and a prefab node."""
    mats = [material("grey", [0.5, 0.5, 0.5])]
    nodes = [
        {"name": "wall", "mat": 0, "translation": [1, 1, 0], "scale": [1, 2, 3],
         "extras": {"coat": "thick", "Coat.size": 7}},
        {"name": "hidden", "mat": 0, "translation": [4, 0, 0], "extras": {"coat": "fur", "hidden": True}},
        {"name": "marker", "extras": {"coat": "thin"}},
        {"name": "box", "mat": 0, "extras": {"prefab": "prefab.box", "coat": "thin"}},
    ]
    return level(nodes, list(range(len(nodes))), mats, [], "words")


def bad_level():
    mats = [material("grey", [0.5, 0.5, 0.5])]
    nodes = [
        {"name": "good", "mat": 0},
        {"name": "typo-prefab", "mat": 0, "extras": {"prefab": "prefab.crat"}},
        {"name": "typo-component", "mat": 0, "extras": {"Outlin.width": 0.1}},
        {"name": "typo-field", "mat": 0, "extras": {"Outline.widht": 0.1}},
        {"name": "wrong-type", "mat": 0, "extras": {"Outline.width": "wide"}},
    ]
    return level(nodes, list(range(len(nodes))), mats, [], "bad")


def room_modules():
    """F3-035 test rooms on 12 m cells. A socket's +Z points out of the room: yaw 0, 90, 180 and 270 face +Z, +X, -Z
    and -X."""
    mats = [material("floor", [0.6, 0.6, 0.6])]

    def floor(x, w, d):
        return {"name": "floor", "mat": 0, "translation": [x, -0.1, (d - 1) * 6.0], "scale": [w * 12.0, 0.1, d * 12.0]}

    def socket(name, x, z, degrees, extras):
        return {"name": name, "translation": [x, 0, z], "rotation": yaw(degrees), "extras": extras}

    cross = [floor(0, 1, 1),
             {"name": "room", "extras": {"room": "normal", "width": 1, "depth": 1, "weight": 2,
                                         "tags": "cave, small, cave"}},
             socket("door-n", 0, 6, 0, {"socket": "door"}),
             socket("door-e", 6, 0, 90, {"socket": "door.small", "width": 2}),
             socket("door-s", 0, -6, 180, {"socket": "door"}),
             socket("door-w", -6, 0, 270, {"socket": "door"})]
    hall = [floor(6, 2, 1),
            {"name": "room", "extras": {"room": "normal", "width": 2, "depth": 1}},
            socket("door-west", -6, 0, 270, {"socket": "door", "width": 3}),
            {"name": "north-wall", "translation": [12, 0, 0], "rotation": yaw(180), "children": [4]},
            socket("door-north", 0, 6, 0, {"socket": "door"})]
    bad = [floor(0, 1, 1),
           {"name": "room", "extras": {"room": "", "width": 0, "depth": "two", "weight": -1, "tags": 3}},
           {"name": "room-2", "extras": {"room": "normal", "width": 1, "depth": 1}},
           {"name": "both", "extras": {"room": "normal", "socket": "door"}},
           socket("empty-tag", 0, 6, 0, {"socket": ""}),
           socket("bad-width", 0, -6, 180, {"socket": "door", "width": "wide"})]
    bad_sockets = [floor(6, 2, 1),
                   {"name": "room", "extras": {"room": "normal", "width": 2, "depth": 1}},
                   socket("off-middle", 0.4, 6, 0, {"socket": "door"}),
                   socket("inward", 0, -6, 0, {"socket": "door"}),
                   socket("inner", 6, 0, 90, {"socket": "door"}),
                   socket("dup-a", 12, 6, 0, {"socket": "door"}),
                   socket("dup-b", 12, 6.02, 5, {"socket": "door"}),
                   socket("tilted", 18, 0, 105, {"socket": "door"})]
    return {"room-cross.gltf": level(cross, list(range(len(cross))), mats, [], "room cross"),
            "room-hall.gltf": level(hall, [0, 1, 2, 3], mats, [], "room hall"),
            "room-bad.gltf": level(bad, list(range(len(bad))), mats, [], "room bad"),
            "room-bad-sockets.gltf": level(bad_sockets, list(range(len(bad_sockets))), mats, [], "room bad sockets")}


def write(path, doc):
    path.write_text(json.dumps(doc), encoding="utf-8")
    print("wrote", path)


if __name__ == "__main__":
    if len(sys.argv) != 3 or sys.argv[1] not in ("room", "test", "rooms"):
        sys.exit(__doc__)
    folder = Path(sys.argv[2])
    folder.mkdir(parents=True, exist_ok=True)
    if sys.argv[1] == "room":
        write(folder / "room.gltf", room())
    elif sys.argv[1] == "rooms":
        for name, doc in room_modules().items():
            write(folder / name, doc)
    else:
        write(folder / "level-test.gltf", test_level())
        write(folder / "level-words.gltf", words_level())
        write(folder / "level-bad.gltf", bad_level())
