"""demo-world's ten room modules (F3-043), built and exported with the Ember add-on (F3-037).

Runs inside Blender, headless:
    blender --background --factory-startup --python-exit-code 1 --python world_rooms.py -- <assets folder> <schema>
(the Gradle task :demos:demo-world:core:worldRooms does this). Each room is built in an empty scene from boxes and
empties carrying the add-on's markers, checked against the demo's manifest and component schema, and exported to
rooms/<name>.gltf with the add-on's own export (which refuses a room with errors).

Coordinates below are the engine's (x right, z towards the camera's bottom, y up), metres, with cell (i, j) centred at
(12 i, 12 j); `blender()` turns them into Blender's (z up). Socket sides: 0 = +Z, 1 = +X, 2 = -Z, 3 = -X.
"""

import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path[:0] = [os.path.join(ROOT, "tools", "blender-addon"), HERE]

import bpy  # noqa: E402

import ember_tools  # noqa: E402
from ember_tools import export, preferences  # noqa: E402
from ember_tools import properties as P  # noqa: E402
import sample_scenes as S  # noqa: E402  (clear, box, empty, marker, socket helpers)

CELL = 12.0
HALF = CELL / 2
WALL = 0.4       # wall thickness, inside the room's footprint
HEIGHT = 2.0     # wall height: the top-down camera sees over it (as demo-arena's walls)
GAP = 3.0        # door gap, the width of the door pieces
STEP = {0: (0, 1), 1: (1, 0), 2: (0, -1), 3: (-1, 0)}

COLOURS = {"floor.safe": (0.30, 0.42, 0.32), "floor.normal": (0.36, 0.34, 0.32), "floor.boss": (0.42, 0.26, 0.26),
           "floor.treasure": (0.44, 0.38, 0.22), "wall": (0.62, 0.60, 0.56)}


def blender(x, y, z):
    return (x, -z, y)


def material(name):
    mat = bpy.data.materials.get(name)
    if mat is None:
        mat = bpy.data.materials.new(name)
        mat.use_nodes = True
        bsdf = mat.node_tree.nodes.get("Principled BSDF")
        bsdf.inputs["Base Color"].default_value = (*COLOURS[name], 1.0)
        bsdf.inputs["Roughness"].default_value = 0.9
    return mat


def slab(name, x, z, sx, sz, y0, y1, mat):
    obj = S.box(name, blender(x, (y0 + y1) / 2, z), (sx, sz, y1 - y0))
    obj.data.materials.append(material(mat))
    return obj


class Room:
    def __init__(self, role, width, depth, sockets, weight=1.0):
        self.role, self.width, self.depth, self.sockets = role, width, depth, sockets
        S.room(width, depth, room=role, weight=float(weight))
        floor = "floor." + (role if role in ("safe", "boss", "treasure") else "normal")
        slab("floor", (width - 1) * HALF, (depth - 1) * HALF, width * CELL, depth * CELL, -0.2, 0.0, floor)
        self._walls()
        for n, (i, j, side) in enumerate(sockets):
            dx, dz = STEP[side]
            S.socket("socket-%d" % n, blender(i * CELL + dx * (HALF - 0.3), 0, j * CELL + dz * (HALF - 0.3)),
                     width, depth)
        self.count = {}

    def _walls(self):
        """A wall along every outer cell edge, inside the footprint, with a door gap where a socket is."""
        n = 0
        for i in range(self.width):
            for j in range(self.depth):
                for side, (dx, dz) in STEP.items():
                    ni, nj = i + dx, j + dz
                    if 0 <= ni < self.width and 0 <= nj < self.depth:
                        continue   # an inner edge
                    cx = i * CELL + dx * (HALF - WALL / 2)
                    cz = j * CELL + dz * (HALF - WALL / 2)
                    along_x = side % 2 == 0
                    pieces = [(0.0, CELL)]
                    if (i, j, side) in self.sockets:
                        part = (CELL - GAP) / 2
                        pieces = [(-(GAP + part) / 2, part), ((GAP + part) / 2, part)]
                    for offset, length in pieces:
                        x, z = (cx + offset, cz) if along_x else (cx, cz + offset)
                        sx, sz = (length, WALL) if along_x else (WALL, length)
                        wall = slab("wall-%d" % n, x, z, sx, sz, 0.0, HEIGHT, "wall")
                        wall["collider"] = "box"
                        n += 1

    def _name(self, kind):
        self.count[kind] = self.count.get(kind, 0) + 1
        return "%s-%d" % (kind, self.count[kind])

    def prop(self, prefab, x, z, y=0.0, **fields):
        obj = S.marker(S.empty(self._name(prefab.split(".")[-1]), blender(x, y, z)), "prefab", prefab=prefab)
        for key, value in fields.items():
            obj[key] = value
        return obj

    def barrel(self, x, z):
        return self.prop("prefab.barrel", x, z, y=0.5)

    def enemy(self, kind, x, z, delay=0.4):
        return self.prop("prefab.spawner", x, z, **{"Spawner.prefab": "prefab." + kind, "Spawner.delay": delay})

    def lamp(self, x, z, power=25.0, height=4.0):
        light = bpy.data.objects.new(self._name("lamp"), bpy.data.lights.new("lamp", 'POINT'))
        light.location = blender(x, height, z)
        light.data.energy = power   # exported RAW: the engine's PointLight.intensity
        bpy.context.scene.collection.objects.link(light)


# ---- the ten modules ----

def safe():
    r = Room("safe", 1, 1, [(0, 0, 0), (0, 0, 1), (0, 0, 2), (0, 0, 3)])
    r.lamp(0, 0)
    for x, z in ((-3.5, -3.5), (3.5, -3.5), (-3.5, 3.5), (3.5, 3.5)):
        r.prop("prefab.pillar", x, z)


def cross():
    r = Room("normal", 1, 1, [(0, 0, 0), (0, 0, 1), (0, 0, 2), (0, 0, 3)])
    for x, z in ((-2.5, -2.5), (2.5, -2.5), (-2.5, 2.5), (2.5, 2.5)):
        r.prop("prefab.pillar", x, z)
    r.enemy("chaser", -3.5, 0)
    r.enemy("chaser", 3.5, 0, delay=0.8)


def corridor():
    r = Room("normal", 1, 1, [(0, 0, 0), (0, 0, 2)], weight=2.0)
    for x, z in ((-4, -3), (-4.2, -1.8), (4, 2.5), (3.6, 3.6), (-4, 4)):
        r.barrel(x, z)
    r.prop("prefab.crate", 4, -3.5)


def corner():
    r = Room("normal", 1, 1, [(0, 0, 0), (0, 0, 1)])
    for x, z in ((-4, -4), (-2.6, -4), (-4, -2.6)):
        r.prop("prefab.crate", x, z)
    r.prop("prefab.block", 0, 0)
    r.enemy("shooter", -3.5, -1)


def tee():
    r = Room("normal", 1, 1, [(0, 0, 0), (0, 0, 1), (0, 0, 3)])
    r.prop("prefab.block", -2.5, -1)
    r.prop("prefab.block", 2.5, -1)
    r.barrel(0, -4.2)
    r.enemy("chaser", -3, 3)
    r.enemy("chaser", 3, 3, delay=0.8)
    r.enemy("shooter", 0, -3)


def hall():
    r = Room("normal", 2, 1, [(0, 0, 3), (1, 0, 1), (0, 0, 0), (1, 0, 2)], weight=1.5)
    for x in (0, 6, 12):
        r.prop("prefab.pillar", x, -2.5)
        r.prop("prefab.pillar", x, 2.5)
    r.barrel(-4, 4)
    r.barrel(16, -4)
    r.enemy("chaser", 3, 0)
    r.enemy("chaser", 9, 0, delay=0.7)
    r.enemy("chaser", 15, 3, delay=1.0)
    r.enemy("spreader", 14, -2, delay=1.4)


def yard():
    r = Room("normal", 2, 2, [(0, 0, 2), (1, 0, 1), (1, 1, 0), (0, 1, 3), (0, 0, 3), (1, 1, 1)], weight=0.7)
    for x, z in ((3, 3), (9, 9), (3, 9)):
        r.prop("prefab.block", x, z)
    for x, z in ((-4, 16), (-3, 15), (16, -4), (15.2, -3), (10, 2), (2, 10)):
        r.barrel(x, z)
    r.prop("prefab.crate", 9, 3)
    for n, (x, z) in enumerate(((0, 6), (12, 6), (6, 0), (6, 12))):
        r.enemy("chaser", x, z, delay=0.4 + 0.3 * n)
    r.enemy("shooter", 14, 14, delay=1.0)
    r.enemy("shooter", -2, -2, delay=1.3)


def nook():
    r = Room("normal", 1, 1, [(0, 0, 2)], weight=0.5)
    for x, z in ((-4, 4), (-2.8, 4.2), (4, 4), (4.2, 2.8), (0, 4.3)):
        r.barrel(x, z)
    r.prop("prefab.crate", -4, -1)


def boss():
    r = Room("boss", 2, 2, [(0, 0, 2)])
    r.lamp(6, 6, power=40.0, height=5.0)
    for x, z in ((2, 2), (10, 2), (2, 10), (10, 10)):
        r.prop("prefab.pillar", x, z)
    r.prop("prefab.block", 6, 6)
    r.enemy("spreader", 3, 13, delay=0.6)
    r.enemy("spreader", 9, 13, delay=0.9)
    r.enemy("shooter", -2, 8, delay=1.2)
    r.enemy("shooter", 14, 8, delay=1.5)
    for n, (x, z) in enumerate(((6, 1), (0, 4), (12, 4))):
        r.enemy("chaser", x, z, delay=2.0 + 0.5 * n)


def treasure():
    r = Room("treasure", 1, 1, [(0, 0, 2)])
    r.lamp(0, 1, power=30.0)
    r.prop("prefab.pillar", 0, 1.5)
    r.prop("prefab.heart", 0, 1.5, y=1.9)
    for x, z in ((-4, 4), (4, 4)):
        r.barrel(x, z)


ROOMS = [("safe", safe), ("cross", cross), ("corridor", corridor), ("corner", corner), ("tee", tee),
         ("hall", hall), ("yard", yard), ("nook", nook), ("boss", boss), ("treasure", treasure)]


def main(assets_dir, schema_file):
    ember_tools.register()
    preferences.override(assets_dir, schema_file)
    scene = bpy.context.scene
    failures = []
    for name, build in ROOMS:
        S.clear()
        for mat in list(bpy.data.materials):
            bpy.data.materials.remove(mat)
        build()
        bpy.context.view_layer.update()
        scene.gltf_ember.export_path = "rooms/%s.gltf" % name
        scene.gltf_ember.cell_size = CELL
        problems, written = export.export_scene(scene)
        bad = [str(p) for p in problems]
        print("%-10s %s %s" % (name, "ok  " if written and not bad else "FAIL", bad))
        if not written or bad:
            failures.append(name)
    if failures:
        print("FAILED:", ", ".join(failures))
        sys.exit(1)
    print("Exported %d rooms to %s" % (len(ROOMS), os.path.join(assets_dir, "rooms")))


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    if len(args) != 2:
        sys.exit("usage: blender --background --python world_rooms.py -- <assets folder> <schema file>")
    main(os.path.abspath(args[0]), os.path.abspath(args[1]))
