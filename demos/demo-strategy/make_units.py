"""Makes the units of the strategy demo (F3-151) from the KayKit dummy (CC0, see models/KayKit-License.txt): painted by
part, dressed with boxes, the rider on a horse and the ram with bones of their own. No libraries are needed.

1. blender -b --factory-startup -P tools/dev-scripts/unit_levels.py -- demos/demo-rpg3d/core/assets/models/dummy.glb
   <folder>/base Idle,Running_A,1H_Melee_Attack_Chop,1H_Melee_Attack_Slice_Diagonal,2H_Ranged_Shoot,Death_A 0.27 0.08
2. python make_units.py <folder>      (in this folder)

A vertex colour's alpha is its share of the team's colour: material.team has "tinted" at 2.
"""
import json
import math
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
MODELS = os.path.join(HERE, "core", "assets", "models")
DUMMY = os.path.join(HERE, "..", "demo-rpg3d", "core", "assets", "models", "dummy.glb")
TEAM = (.92, .92, .92, 1.0)
SKIN, HAIR, DARK, BOOT = (.90, .73, .60), (.33, .22, .14), (.13, .13, .15), (.27, .19, .13)
WOOD, PLANK, IRON, STEEL = (.50, .34, .20), (.60, .43, .26), (.42, .45, .50), (.74, .78, .82)
STRAW, CLOTH, GOLD, CREAM = (.84, .70, .40), (.48, .42, .36), (.86, .68, .26), (.90, .86, .78)
HORSE, MANE = (.52, .34, .21), (.20, .14, .10)


# ---- Matrices, by rows ---------------------------------------------------------------------------------------------

def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def point(m, p, w=1.0):
    return [sum(m[i][k] * p[k] for k in range(3)) + m[i][3] * w for i in range(3)]


def moved(x, y, z):
    return [[1, 0, 0, x], [0, 1, 0, y], [0, 0, 1, z], [0, 0, 0, 1]]


def inverse(m):
    """Of a matrix that turns, moves and scales evenly."""
    s = sum(m[i][0] ** 2 for i in range(3))
    r = [[m[j][i] / s for j in range(3)] for i in range(3)]
    t = [-sum(r[i][k] * m[k][3] for k in range(3)) for i in range(3)]
    return [r[0] + [t[0]], r[1] + [t[1]], r[2] + [t[2]], [0, 0, 0, 1]]


# ---- Files ---------------------------------------------------------------------------------------------------------

SIZES = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}
KINDS = {5120: "b", 5121: "B", 5122: "h", 5123: "H", 5125: "I", 5126: "f"}


class Source:
    def __init__(self, path):
        with open(path, "rb") as f:
            data = f.read()
        size = struct.unpack("<I", data[12:16])[0]
        self.j = json.loads(data[20:20 + size])
        self.bin = data[28 + size:]

    def read(self, index):
        a = self.j["accessors"][index]
        v = self.j["bufferViews"][a["bufferView"]]
        n, kind = SIZES[a["type"]], KINDS[a["componentType"]]
        one = struct.calcsize("<%d%s" % (n, kind))
        stride = v.get("byteStride", one)
        at = v.get("byteOffset", 0) + a.get("byteOffset", 0)
        rows = [struct.unpack_from("<%d%s" % (n, kind), self.bin, at + i * stride) for i in range(a["count"])]
        if a.get("normalized"):
            top = {5121: 255.0, 5123: 65535.0}[a["componentType"]]
            rows = [tuple(x / top for x in r) for r in rows]
        return rows

    def binds(self):
        """Where each joint is in the rest pose, by name."""
        skin = self.j["skins"][0]
        out = {}
        for joint, m in zip(skin["joints"], self.read(skin["inverseBindMatrices"])):
            back = [[m[c * 4 + r] for c in range(4)] for r in range(4)]
            out[self.j["nodes"][joint]["name"]] = (inverse(back), back)
        return out


class Unit:
    """Nodes, one mesh and clips, on the way to a file."""

    def __init__(self):
        self.nodes, self.back, self.clips = [], [], {}
        self.pos, self.nor, self.col, self.joi, self.wei, self.idx = [], [], [], [], [], []

    def joint(self, name, parent, back, at=None, turn=None, scale=None):
        node = {"name": name}
        if at:
            node["translation"] = list(at)
        if turn:
            node["rotation"] = list(turn)
        if scale:
            node["scale"] = list(scale)
        self.nodes.append(node)
        self.back.append(back)
        if parent is not None:
            self.nodes[self.of(parent)].setdefault("children", []).append(len(self.nodes) - 1)

    def of(self, name):
        return next(i for i, n in enumerate(self.nodes) if n["name"] == name)

    def boxes(self, joint, bind, boxes):
        """Boxes in the joint's own space, moved by it alone."""
        j = self.of(joint)
        for low, high, colour in boxes:
            for axis in range(3):
                for side in (0, 1):
                    normal = [0.0] * 3
                    normal[axis] = 1.0 if side else -1.0
                    u, v = (axis + 1) % 3, (axis + 2) % 3
                    first = len(self.pos)
                    for a, b in ((0, 0), (1, 0), (1, 1), (0, 1)):
                        p = [0.0] * 3
                        p[axis], p[u], p[v] = (low, high)[side][axis], (low, high)[a][u], (low, high)[b][v]
                        n = point(bind, normal, 0.0)
                        length = math.sqrt(sum(x * x for x in n))
                        self.vertex(point(bind, p), [x / length for x in n], colour, (j, 0, 0, 0), (1, 0, 0, 0))
                    self.idx += [first + i for i in ((0, 1, 2, 0, 2, 3) if side else (0, 2, 1, 0, 3, 2))]

    def vertex(self, p, n, colour, joints, weights):
        self.pos.append(p)
        self.nor.append(n)
        self.col.append(tuple(colour) if len(colour) == 4 else tuple(colour) + (0.0,))
        self.joi.append(joints)
        self.wei.append(weights)

    def turns(self, clip, joint, times, degrees, axis=0):
        """Turns a joint round one of its axes."""
        rows = []
        for d in degrees:
            q = [0.0, 0.0, 0.0, math.cos(math.radians(d) / 2)]
            q[axis] = math.sin(math.radians(d) / 2)
            rows.append(tuple(q))
        self.clips.setdefault(clip, []).append((joint, "rotation", times, rows))

    def moves(self, clip, joint, times, places):
        self.clips.setdefault(clip, []).append((joint, "translation", times, places))

    def save(self, name):
        data, views, accessors = bytearray(), [], []

        def put(rows, kind, code, target=None, low=False):
            while len(data) % 4:
                data.append(0)
            flat = [x for r in rows for x in r]
            views.append({"buffer": 0, "byteOffset": len(data), "byteLength": len(flat) * struct.calcsize(KINDS[code]),
                          **({"target": target} if target else {})})
            data.extend(struct.pack("<%d%s" % (len(flat), KINDS[code]), *flat))
            a = {"bufferView": len(views) - 1, "componentType": code, "count": len(rows), "type": kind}
            if code == 5121 and kind == "VEC4" and not low:
                a["normalized"] = True
            if low:
                a["min"] = [min(r[i] for r in rows) for i in range(len(rows[0]))]
                a["max"] = [max(r[i] for r in rows) for i in range(len(rows[0]))]
            accessors.append(a)
            return len(accessors) - 1
        attributes = {"POSITION": put(self.pos, "VEC3", 5126, 34962, True),
                      "NORMAL": put(self.nor, "VEC3", 5126, 34962),
                      "COLOR_0": put(self.col, "VEC4", 5126, 34962)}
        attributes["JOINTS_0"] = put(self.joi, "VEC4", 5123, 34962)
        attributes["WEIGHTS_0"] = put(self.wei, "VEC4", 5126, 34962)
        index = put([(i,) for i in self.idx], "SCALAR", 5123, 34963)
        back = put([[m[r][c] for c in range(4) for r in range(4)] for m in self.back], "MAT4", 5126)
        clips = []
        for clip, channels in self.clips.items():
            samplers, targets, times_at = [], [], {}
            for joint, path, times, rows in channels:
                if all(max(abs(x - y) for x, y in zip(rows[0], r)) < 1e-5 for r in rows):
                    times, rows = (times[0], times[-1]), (rows[0], rows[-1])
                key = tuple(times)
                if key not in times_at:
                    times_at[key] = put([(t,) for t in key], "SCALAR", 5126, None, True)
                samplers.append({"input": times_at[key], "interpolation": "LINEAR",
                                 "output": put(rows, "VEC4" if path == "rotation" else "VEC3", 5126)})
                targets.append({"sampler": len(samplers) - 1, "target": {"node": self.of(joint), "path": path}})
            clips.append({"name": clip, "samplers": samplers, "channels": targets})
        n = len(self.nodes)
        j = {"asset": {"version": "2.0", "generator": "make_units.py"}, "scene": 0, "scenes": [{"nodes": [n + 1]}],
             "nodes": self.nodes + [{"name": "body", "mesh": 0, "skin": 0}, {"name": "Rig", "children": [0, n]}],
             "materials": [{"name": "unit", "pbrMetallicRoughness": {"metallicFactor": 0, "roughnessFactor": 1}}],
             "meshes": [{"name": name, "primitives": [{"attributes": attributes, "indices": index, "material": 0}]}],
             "skins": [{"joints": list(range(n)), "inverseBindMatrices": back}],
             "animations": clips, "accessors": accessors, "bufferViews": views, "buffers": [{"byteLength": len(data)}]}
        text = json.dumps(j, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        data += b"\0" * (-len(data) % 4)
        with open(os.path.join(MODELS, name + ".glb"), "wb") as f:
            f.write(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(data)))
            f.write(struct.pack("<I4s", len(text), b"JSON") + text)
            f.write(struct.pack("<I4s", len(data), b"BIN\0") + bytes(data))
        print("%-16s %5d triangles %4d KB" % (name, len(self.idx) // 3, (len(text) + len(data)) // 1024))


# ---- People --------------------------------------------------------------------------------------------------------

def figure(base, clips, paint, legs=True, seat=False):
    """The dummy with the bones that move it, painted by what moves each corner most."""
    u, s = Unit(), Source(base)
    j, binds = s.j, s.binds()
    keep = lambda name: not any(w in name for w in ("IK", "control", "Dummy"))
    parents = {c: i for i, node in enumerate(j["nodes"]) for c in node.get("children", ())}
    order, waiting = [], [next(i for i, node in enumerate(j["nodes"]) if node["name"] == "root")]
    while waiting:
        i = waiting.pop(0)
        order.append(i)
        waiting += [c for c in j["nodes"][i].get("children", ()) if keep(j["nodes"][c]["name"])]
    for i in order:
        node = j["nodes"][i]
        name = node["name"]
        parent = j["nodes"][parents[i]]["name"] if name != "root" else None
        if seat and name == "hips":
            u.joint("horse", "root", moved(0, 0, 0))
            u.joint("seat", "horse", moved(0, 0, 0), (0, .98, -.12))
            parent = "seat"
        u.joint(name, parent, binds[name][1], node.get("translation"), node.get("rotation"), node.get("scale"))
    skin = [j["nodes"][i]["name"] for i in j["skins"][0]["joints"]]
    for node in j["nodes"]:
        if "mesh" not in node or not legs and "Leg" in node["name"]:
            continue
        for p in j["meshes"][node["mesh"]]["primitives"]:
            a = p["attributes"]
            first = len(u.pos)
            for pos, nor, joi, wei in zip(*(s.read(a[k]) for k in ("POSITION", "NORMAL", "JOINTS_0", "WEIGHTS_0"))):
                names = [skin[k] for k in joi]
                most = max(range(4), key=lambda k: wei[k])
                joints = [u.of(names[k]) if wei[k] > 0 else 0 for k in range(4)]
                u.vertex(pos, nor, paint(names[most], pos), joints, wei)
            u.idx += [first + i[0] for i in s.read(p["indices"])]
    have = {n["name"] for n in u.nodes}
    for clip in j["animations"]:
        if clip["name"] in clips:
            for c in clip["channels"]:
                name, path = j["nodes"][c["target"]["node"]]["name"], c["target"]["path"]
                if name in have and path != "scale":
                    k = clip["samplers"][c["sampler"]]
                    times = [t[0] for t in s.read(k["input"])]
                    rows = s.read(k["output"])
                    if len(rows) == 3 * len(times):
                        rows = rows[1::3]
                    u.clips.setdefault(clip["name"], []).append((name, path, times, rows))
    return u


def painted(body, sleeves, trousers, boots=BOOT):
    def paint(bone, at):
        if bone == "head":
            return SKIN
        if "hand" in bone or "wrist" in bone:
            return SKIN
        if "arm" in bone:
            return sleeves
        if "foot" in bone or "toes" in bone:
            return boots
        if "leg" in bone:
            return trousers
        return body
    return paint


EYES = [((-.26, .36, .44), (-.14, .54, .5), DARK), ((.14, .36, .44), (.26, .54, .5), DARK)]
HELMET = [((-.60, .5, -.60), (.60, 1.08, .56), STEEL), ((-.62, .1, -.6), (-.5, .6, .2), IRON),
          ((.5, .1, -.6), (.62, .6, .2), IRON), ((-.08, 1.0, -.62), (.08, 1.34, .4), TEAM)]
BELT = [((-.5, -.44, -.36), (.5, -.3, .36), BOOT)]
SWORD = [((-.05, -.2, -.05), (.05, .1, .05), BOOT), ((-.07, .1, -.24), (.07, .18, .24), GOLD),
         ((-.035, .18, -.09), (.035, 1.25, .09), STEEL)]
SHIELD = [((-.46, -.56, .1), (.46, .46, .18), TEAM), ((-.32, -.74, .1), (.32, -.56, .18), TEAM),
          ((-.5, .38, .08), (.5, .5, .2), IRON), ((-.13, -.16, .18), (.13, .12, .28), GOLD)]
HAMMER = [((-.05, -.35, -.05), (.05, .62, .05), WOOD), ((-.13, .55, -.3), (.13, .84, .3), IRON)]
BOW = [((-.05, -.18, -.05), (.05, .18, .05), BOOT), ((-.04, .18, -.14), (.04, .55, -.02), PLANK),
       ((-.04, .5, -.3), (.04, .85, -.12), PLANK), ((-.04, -.55, -.14), (.04, -.18, -.02), PLANK),
       ((-.04, -.85, -.3), (.04, -.5, -.12), PLANK), ((-.012, -.84, -.3), (.012, .84, -.28), CREAM)]
SPEAR = [((-.04, -.9, -.04), (.04, 1.5, .04), WOOD), ((-.1, 1.5, -.04), (.1, 1.95, .04), STEEL)]
KINDS_OF = {
    "worker": ("1H_Melee_Attack_Chop", painted(TEAM, CREAM, CLOTH), {
        "head": [((-.84, .74, -.84), (.84, .84, .84), STRAW), ((-.46, .84, -.46), (.46, 1.12, .46), STRAW),
                 ((-.52, .2, -.54), (.52, .76, -.2), HAIR)] + EYES,
        "chest": BELT, "handslot.r": HAMMER}),
    "swordsman": ("1H_Melee_Attack_Slice_Diagonal", painted(TEAM, IRON, DARK), {
        "head": HELMET + EYES, "chest": BELT, "handslot.r": SWORD, "handslot.l": SHIELD}),
    "archer": ("2H_Ranged_Shoot", painted((.36, .46, .27), TEAM, CLOTH), {
        "head": [((-.58, .62, -.6), (.58, 1.04, .5), TEAM), ((-.58, .0, -.62), (.58, .7, -.2), TEAM)] + EYES,
        "chest": BELT + [((-.1, -.4, -.62), (.26, .5, -.36), BOOT), ((-.04, .5, -.56), (.2, .74, -.42), CREAM)],
        "handslot.l": BOW}),
}


def people(folder):
    binds = Source(DUMMY).binds()
    for level in ("", "-middle", "-far"):
        base = os.path.join(folder, "base%s.glb" % level)
        for name, (strike, paint, props) in KINDS_OF.items():
            u = figure(base, ("Idle", "Running_A", strike, "Death_A"), paint)
            for joint, boxes in props.items():
                u.boxes(joint, binds[joint][0], boxes[:4] if level == "-far" and joint == "head" else boxes)
            u.save(name + level)
        rider(base, binds, level)


# ---- The rider -----------------------------------------------------------------------------------------------------

def rider(base, binds, level):
    u = figure(base, ("Idle", "Running_A", "1H_Melee_Attack_Slice_Diagonal", "Death_A"), painted(TEAM, IRON, DARK),
               legs=False, seat=True)
    for joint, boxes in (("head", HELMET + EYES), ("chest", BELT), ("handslot.r", SPEAR)):
        u.boxes(joint, binds[joint][0], boxes)
    u.boxes("horse", moved(0, 0, 0), [
        ((-.36, .82, -.95), (.36, 1.42, .85), HORSE), ((-.38, .9, -.45), (.38, 1.48, .25), TEAM),
        ((-.18, 1.2, .7), (.18, 2.05, 1.1), HORSE), ((-.2, 1.72, .85), (.2, 2.12, 1.62), HORSE),
        ((-.07, 1.3, .58), (.07, 2.2, .82), MANE), ((-.1, .7, -1.15), (.1, 1.36, -.95), MANE),
        ((-.52, .7, -.2), (-.36, 1.45, .12), DARK), ((.36, .7, -.2), (.52, 1.45, .12), DARK),
        ((-.52, .62, -.2), (-.36, .76, .3), BOOT), ((.36, .62, -.2), (.52, .76, .3), BOOT)])
    legs = {"leg.fl": (.22, .9, .62), "leg.fr": (-.22, .9, .62), "leg.bl": (.22, .9, -.74), "leg.br": (-.22, .9, -.74)}
    for name, at in legs.items():
        u.joint(name, "horse", moved(*[-v for v in at]), at)
        u.boxes(name, moved(*at), [((-.12, -.76, -.13), (.12, .06, .13), HORSE), ((-.13, -.9, -.14), (.13, -.76, .15),
                                                                               DARK)])
    lasts = {clip: max(t for c in channels for t in c[2]) for clip, channels in u.clips.items()}
    run, steps = lasts["Running_A"], 16
    times = [run * i / steps for i in range(steps + 1)]
    for name, phase in (("leg.fl", 0), ("leg.fr", 40), ("leg.bl", 180), ("leg.br", 220)):
        u.turns("Running_A", name, times, [38 * math.sin(math.radians(360 * t / run + phase)) for t in times])
    u.moves("Running_A", "horse", times, [(0, .1 + .09 * math.sin(math.radians(360 * t / run + 90)), 0) for t in times])
    u.turns("Running_A", "horse", times, [4 * math.sin(math.radians(360 * t / run)) for t in times])
    falls = [0, .15, .35, .5, .6, max(.7, lasts["Death_A"])]
    u.turns("Death_A", "horse", falls, [0, 6, 45, 82, 90, 90], 2)
    u.moves("Death_A", "horse", falls, [(0, 0, 0), (0, 0, 0), (.2, .1, 0), (.4, .3, 0), (.5, .36, 0), (.5, .36, 0)])
    u.save("rider" + level)


# ---- The ram -------------------------------------------------------------------------------------------------------

def ram():
    u = Unit()
    u.joint("root", None, moved(0, 0, 0))
    u.joint("frame", "root", moved(0, 0, 0))
    posts = [((x - .09, .4, z - .09), (x + .09, 1.75, z + .09), WOOD) for x in (-.72, .72) for z in (-1.1, 1.1)]
    u.boxes("frame", moved(0, 0, 0), posts + [
        ((-.82, .32, -1.35), (-.62, .5, 1.35), PLANK), ((.62, .32, -1.35), (.82, .5, 1.35), PLANK),
        ((-.98, 1.72, -1.4), (.98, 1.9, 1.4), TEAM), ((-.62, 1.9, -1.4), (.62, 2.08, 1.4), TEAM),
        ((-.22, 2.08, -1.4), (.22, 2.22, 1.4), WOOD)])
    wheels = {"wheel.fl": (.92, .36, .9), "wheel.fr": (-.92, .36, .9), "wheel.bl": (.92, .36, -.9),
              "wheel.br": (-.92, .36, -.9)}
    for name, at in wheels.items():
        u.joint(name, "frame", moved(*[-v for v in at]), at)
        u.boxes(name, moved(*at), [((-.08, -.36, -.2), (.08, .36, .2), BOOT), ((-.08, -.2, -.36), (.08, .2, .36), BOOT),
                                   ((-.11, -.09, -.09), (.11, .09, .09), IRON)])
    u.joint("log", "frame", moved(0, -1.0, 0), (0, 1.0, 0))
    u.boxes("log", moved(0, 1.0, 0), [((-.2, -.2, -1.2), (.2, .2, 1.5), WOOD), ((-.26, -.26, 1.5), (.26, .26, 1.9),
                                                                             IRON)]
            + [((-.03, .2, z - .03), (.03, .74, z + .03), CREAM) for z in (-.7, .8)])
    u.moves("Idle", "log", [0, 1], [(0, 1, 0), (0, 1, 0)])
    times = [i / 8 for i in range(9)]
    for name in wheels:
        u.turns("Running_A", name, times, [360 * t for t in times])
    u.moves("Running_A", "log", times, [(0, 1 + .03 * math.sin(math.radians(720 * t)), 0) for t in times])
    u.moves("1H_Melee_Attack_Chop", "log", [0, .45, .62, .75, 1.2],
            [(0, 1, 0), (0, 1.08, -.55), (0, 1.02, .55), (0, 1, .4), (0, 1, 0)])
    u.moves("Death_A", "frame", [0, .5, 1.5], [(0, 0, 0), (0, -.3, 0), (0, -.35, 0)])
    u.turns("Death_A", "frame", [0, .5, 1.5], [0, 14, 16], 2)
    u.turns("Death_A", "log", [0, .5, 1.5], [0, 20, 22])
    u.save("ram")


if __name__ == "__main__":
    people(sys.argv[1])
    ram()
