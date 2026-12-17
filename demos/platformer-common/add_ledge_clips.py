"""Adds the clips Ledge_Hang and Ledge_Climb to the hero (F3-070). Run: python add_ledge_clips.py

The KayKit dummy has no clips for ledges. These are made of a few poses, each given by where the upper arms and legs
point; running the script again replaces them.
"""
import json
import math
import struct
from pathlib import Path

HERO = Path(__file__).parent / "core" / "assets" / "models" / "hero.glb"
CLIPS = ("Ledge_Hang", "Ledge_Climb")
FLOAT = 5126


def multiply(a, b):
    ax, ay, az, aw = a
    bx, by, bz, bw = b
    return [aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx,
            aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz]


def normalized(v):
    size = math.sqrt(sum(x * x for x in v))
    return [x / size for x in v]


def between(a, b):
    """The shortest turn from one direction to another."""
    a, b = normalized(a), normalized(b)
    cross = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
    return normalized(cross + [1 + sum(a[i] * b[i] for i in range(3))])


def turn_x(degrees):
    half = math.radians(degrees) / 2
    return [math.sin(half), 0, 0, math.cos(half)]


class Hero:
    """The hero's .glb file with its skeleton's rest pose."""

    def __init__(self, path):
        raw = path.read_bytes()
        length = struct.unpack("<I", raw[12:16])[0]
        self.document = json.loads(raw[20:20 + length])
        self.data = raw[28 + length:28 + length + self.document["buffers"][0]["byteLength"]]
        self.joints = {node.get("name"): i for i, node in enumerate(self.document["nodes"])}

    def rest(self, joint):
        return self.document["nodes"][self.joints[joint]].get("rotation", [0, 0, 0, 1])

    def accessor(self, values, width):
        self.data += b"\0" * (-len(self.data) % 4)
        raw = struct.pack("<%df" % len(values), *values)
        document = self.document
        document["bufferViews"].append({"buffer": 0, "byteOffset": len(self.data), "byteLength": len(raw)})
        accessor = {"bufferView": len(document["bufferViews"]) - 1, "componentType": FLOAT,
                    "count": len(values) // width, "type": {1: "SCALAR", 3: "VEC3", 4: "VEC4"}[width]}
        if width == 1:
            accessor["min"], accessor["max"] = [min(values)], [max(values)]
        document["accessors"].append(accessor)
        self.data += raw
        return len(document["accessors"]) - 1

    def add_clip(self, name, times, poses):
        """Each pose maps a joint to its rotation, and 'height' to how far the hips are raised."""
        time = self.accessor(times, 1)
        samplers, channels = [], []

        def channel(joint, path, values, width):
            samplers.append({"input": time, "output": self.accessor(values, width), "interpolation": "LINEAR"})
            channels.append({"sampler": len(samplers) - 1, "target": {"node": self.joints[joint], "path": path}})
        for joint in poses[0]:
            if joint != "height":
                channel(joint, "rotation", [v for pose in poses for v in pose[joint]], 4)
        x, y, z = self.document["nodes"][self.joints["hips"]]["translation"]
        channel("hips", "translation", [v for pose in poses for v in (x, y + pose["height"], z)], 3)
        self.document["animations"].append({"name": name, "samplers": samplers, "channels": channels})

    def write(self, path):
        self.data += b"\0" * (-len(self.data) % 4)
        self.document["buffers"][0]["byteLength"] = len(self.data)
        text = json.dumps(self.document, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        path.write_bytes(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(self.data))
                         + struct.pack("<I4s", len(text), b"JSON") + text
                         + struct.pack("<I4s", len(self.data), b"BIN\0") + self.data)


def pose(hero, arms, elbows, thighs, knees, lean=0.0, height=0.0):
    """Arms: a direction of the left one, the right one mirrored. Angles in degrees: thighs forward, knees bent."""
    x, y, z = arms
    rotations = {"height": height, "spine": turn_x(lean), "chest": turn_x(lean * 0.5), "head": turn_x(-lean)}
    for side, sign in ((".l", 1), (".r", -1)):
        rotations["upperarm" + side] = multiply(between([sign, 0, 0], [sign * x, y, z]), hero.rest("upperarm" + side))
        rotations["lowerarm" + side] = multiply(hero.rest("lowerarm" + side), turn_x(elbows))
        rotations["upperleg" + side] = multiply(turn_x(-thighs), hero.rest("upperleg" + side))
        rotations["lowerleg" + side] = multiply(hero.rest("lowerleg" + side), turn_x(knees))
        for joint in ("wrist", "hand", "foot", "toes"):
            rotations[joint + side] = hero.rest(joint + side)
    return rotations


if __name__ == "__main__":
    dummy = Hero(HERO)
    dummy.document["animations"] = [a for a in dummy.document["animations"] if a["name"] not in CLIPS]
    hang = pose(dummy, (0.2, 1.0, 0.25), 0, -4, 12, lean=-3, height=0.15)
    swing = pose(dummy, (0.2, 1.0, 0.25), 0, 8, 18, lean=2, height=0.15)
    push = pose(dummy, (0.35, -0.5, 0.8), 0, 75, 95, lean=25, height=-0.02)
    stand = pose(dummy, (0.3, -1.0, 0.05), 0, 0, 0)
    dummy.add_clip("Ledge_Hang", [0.0, 0.7, 1.4], [hang, swing, hang])
    dummy.add_clip("Ledge_Climb", [0.0, 0.25, 0.5], [hang, push, stand])
    dummy.write(HERO)
    print(HERO.name, HERO.stat().st_size)
