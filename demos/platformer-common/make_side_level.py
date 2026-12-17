"""Makes the side-view level of demo-platformer25d (F3-070). Run:

python make_side_level.py terrain    the ground and scenery, core/assets/models/side-terrain.glb
python make_side_level.py map        the first version of core/assets/maps/side-level.map.json; what was changed in the
                                     map editor since then is lost

The level runs along +X in four parts; the hero stays on z = 0 and the camera looks from +Z.
"""
import json
import math
import random
import sys
from pathlib import Path

from gltf_writer import GltfFile, box, cone, join

ASSETS = Path(__file__).parent / "core" / "assets"
TERRAIN, MAP = ASSETS / "models" / "side-terrain.glb", ASSETS / "maps" / "side-level.map.json"

# The ground's sides along Z. Little of it lies in front of the hero, or its walls would hide the hero.
FRONT, BACK = 1.0, -3.0
SCENERY_BACK = -16.0
METAL_LAYER = 2                  # walls the hero can jump off (WallMoves.mask in prefab.hero)
MEADOW_END, WORKS_END, SHAFT_END, LEVEL_END = 62, 122, 154, 232

# Solid ground: name, from x, to x, top, bottom, look.
GROUND = [
    ("meadow-cliff-start", -18, -12, 4.2, -8, "grass"),
    ("meadow-start", -12, 14, 0, -8, "grass"),
    ("meadow-step", 8.5, 10.5, 1.0, -1, "grass"),
    ("meadow-crates", 16.5, 30, 0.5, -8, "grass"),
    ("meadow-high", 30, 44, 5.5, -8, "grass"),
    ("meadow-end", 56, 62, 5.5, -8, "grass"),
    ("works-entry", 62, 74, 5.5, -2, "floor"),
    ("works-lift-pit", 74, 78, 5.1, -2, "floor"),
    ("works-upper", 78, 88, 11.5, -2, "floor"),
    ("works-spike-pit", 88, 101, 5.5, -2, "floor"),
    ("works-wheel-landing", 101, 106, 11.5, -2, "floor"),
    ("works-wheel-pit", 106, 114, 6.5, -2, "floor"),
    ("works-exit", 114, 122, 11.5, -2, "floor"),
    ("shaft-ledge", 122, 128, 11.5, -2, "rock"),
    ("shaft-bottom", 136, 144, 11.5, -2, "rock"),
    ("shaft-tower", 144.4, 152, 19, -2, "rock"),
    ("ridge-start", 154, 164, 23.5, -2, "rock"),
    ("ridge-second", 170, 176, 26.5, 8, "rock"),
    ("ridge-third", 188, 197, 27.5, 8, "rock"),
    ("ridge-tower", 197.4, 203, 34, 8, "rock"),
    ("ridge-end", 217, 232, 34, 8, "rock"),
]

COLORS = {
    "grass": ((0.42, 0.68, 0.28), (0.5, 0.36, 0.23)),
    "floor": ((0.45, 0.47, 0.53), (0.33, 0.34, 0.4)),
    "rock": ((0.5, 0.48, 0.5), (0.37, 0.34, 0.38)),
}


class Terrain:
    """Builds the .glb: blocks with a body of their own, and scenery in pieces that are drawn as one."""

    PIECE_LENGTH = 24.0          # along X; what is out of the picture is not drawn, piece by piece

    def __init__(self):
        self.file = GltfFile()
        self.colors = {}
        for look, (top, side) in COLORS.items():
            self.colors[look + "-top"] = self.file.material(look + "-top", top)
            self.colors[look + "-side"] = self.file.material(look + "-side", side)
        self.colors["steel"] = self.file.material("steel", (0.36, 0.5, 0.66))
        self.colors["wall"] = self.file.material("wall", (0.3, 0.31, 0.37))
        self.colors["window"] = self.file.material("window", (0.75, 0.85, 1.0), (0.45, 0.55, 0.7))
        self.colors["bark"] = self.file.material("bark", (0.4, 0.27, 0.17))
        self.colors["stone"] = self.file.material("stone", (0.42, 0.4, 0.44))
        self.leaves = [self.file.material("leaves-%d" % i, color)
                       for i, color in enumerate(((0.26, 0.5, 0.24), (0.36, 0.58, 0.25), (0.22, 0.44, 0.3)))]
        self.pieces = {}

    def _scenery(self, x, *parts):
        self.pieces.setdefault(int(x // self.PIECE_LENGTH), []).extend(parts)

    def block(self, name, look, x0, x1, y0, y1, z0=BACK, z1=FRONT, slab=None, **properties):
        """A block with a body: a node at its middle whose mesh has the block's size."""
        x, y, z = (x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2
        parts = [(box(-x, -y, -z, x, y, z), self.colors[look])]
        if slab:
            parts.append((box(-x - 0.06, y - 0.35, -z, x + 0.06, y + 0.01, z + 0.08), self.colors[slab]))
        self.file.node(name, self.file.mesh(*parts), ((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), None, None,
                       body="box", RigidBody__halfExtents=[x, y, z], **properties)

    def decoration(self, look, x0, x1, y0, y1, z0, z1):
        self._scenery((x0 + x1) / 2, (box(x0, y0, z0, x1, y1, z1), self.colors[look]))

    def ground(self, name, x0, x1, top, bottom, look):
        """One block to stand on, under a slab in the colour of its top that reaches over the edges a little."""
        self.block(name, look + "-side", x0, x1, bottom, top, slab=look + "-top", RigidBody__friction=0.8)

    def tree(self, x, y, z, size):
        height = size * random.uniform(0.9, 1.25)
        crown = join(*(cone(x, z, y + low * height, y + high * height, radius * size, 7)
                       for low, high, radius in ((0.8, 2.4, 1.1), (1.6, 3.2, 0.85), (2.4, 3.9, 0.6))))
        self._scenery(x, (cone(x, z, y, y + height, 0.2 * size, 6, 0.15 * size), self.colors["bark"]),
                      (crown, random.choice(self.leaves)))

    def rock_spire(self, x, y, z, height, width):
        self._scenery(x, (cone(x, z, y, y + height, 0.5 * width, 6, 0.12 * width), self.colors["stone"]))

    def write(self, path):
        for number, piece in enumerate(sorted(self.pieces)):
            self.file.node("scenery-%d" % (number + 1), self.file.mesh(*self.pieces[piece]))
        self.file.write(path)


def build_meadow(terrain):
    for x0, x1, top in ((-30, 15, -0.6), (15, 33, -0.2), (33, MEADOW_END, 3.5)):
        terrain.decoration("grass-top", x0, x1, top - 12, top, SCENERY_BACK, BACK)
    for i in range(34):
        x = random.uniform(-22, MEADOW_END - 3)
        y = -0.6 if x < 15 else -0.2 if x < 33 else 3.5
        terrain.tree(x, y, random.uniform(-15, -4.5), random.uniform(0.9, 1.8))
    for i in range(7):
        terrain.rock_spire(-25 + i * 14, -8, random.uniform(-45, -35), random.uniform(18, 32), random.uniform(22, 34))


def build_works(terrain):
    """A hall, open towards the camera: back wall with windows, roof, and walls over its doors."""
    roof = 18.0
    terrain.decoration("wall", MEADOW_END, WORKS_END, -2, roof, BACK - 1, BACK)
    terrain.block("works-roof", "wall", MEADOW_END, WORKS_END, roof, roof + 1)
    terrain.block("works-front-wall", "wall", MEADOW_END, MEADOW_END + 1, 8.4, roof)
    terrain.block("works-back-wall", "wall", WORKS_END - 1, WORKS_END, 14.4, roof)
    terrain.block("works-door-lintel", "wall", 68, 69, 8.0, roof)
    for x in range(66, 120, 8):
        terrain.decoration("window", x, x + 3, 13.5, 16.5, BACK, BACK + 0.05)
        terrain.decoration("steel", x - 2.2, x - 1.8, -2, roof, BACK, BACK + 0.35)
    for y in (9.3, 12.6):
        terrain.decoration("steel", MEADOW_END + 1, WORKS_END - 1, y, y + 0.3, BACK, BACK + 0.3)


def build_shaft_and_ridge(terrain):
    terrain.block("shaft-steel-left", "steel", 140.2, 141.2, 14, 21, RigidBody__layer=METAL_LAYER)
    terrain.block("shaft-steel-right", "steel", 144, 144.4, 13, 18.6, RigidBody__layer=METAL_LAYER)
    terrain.block("ridge-steel-left", "steel", 193.2, 194.2, 30, 36, RigidBody__layer=METAL_LAYER)
    terrain.block("ridge-steel-right", "steel", 197, 197.4, 29, 33.6, RigidBody__layer=METAL_LAYER)
    for i in range(12):
        terrain.rock_spire(126 + i * 9.5, -2, random.uniform(-30, -11), random.uniform(14, 36), random.uniform(7, 14))


def write_terrain():
    random.seed(70)
    terrain = Terrain()
    for piece in GROUND:
        terrain.ground(*piece)
    build_meadow(terrain)
    build_works(terrain)
    build_shaft_and_ridge(terrain)
    terrain.write(TERRAIN)


# ---- the map ----

class LevelMap:
    """Collects the map's objects; numbers names by kind."""

    def __init__(self):
        self.objects = []
        self._counts = {}

    def add(self, name, position, **keys):
        self.objects.append({"name": name, **keys, "position": [round(v, 3) for v in position]})

    def numbered(self, kind, position, **keys):
        self._counts[kind] = self._counts.get(kind, 0) + 1
        self.add("%s-%d" % (kind, self._counts[kind]), position, **keys)

    def prefab(self, kind, x, y, z=0.0, **keys):
        self.numbered(kind, (x, y, z), prefab="prefab." + kind, **keys)

    def coins(self, *places):
        for x, y in places:
            self.prefab("coin", x, y)

    def hidden_coin(self, part, x, y):
        self.add("coin-hidden-" + part, (x, y, 0), prefab="prefab.coin", set={"Coin.hidden": True})

    def block(self, name, look, x0, x1, top, height=0.16, depth=3.0, **values):
        """A block given by its sides and its top."""
        keys = {"set": values} if values else {}
        self.add(name, ((x0 + x1) / 2, top - height / 2, 0), model="model.block-" + look,
                 scale=[round(x1 - x0, 3), height, depth], body="box", **keys)

    def board(self, name, x0, x1, top):
        self.block(name, "wood", x0, x1, top, **{"RigidBody.oneWay": True})

    def mover(self, name, x0, x1, top, **values):
        self.block(name, "lift", x0, x1, top, 0.3, **{"RigidBody.type": "KINEMATIC", "RigidBody.friction": 0.8,
                                                      **values})

    def zone(self, name, x0, x1, y0, y1, **values):
        self.add(name, ((x0 + x1) / 2, (y0 + y1) / 2, 0), scale=[x1 - x0, y1 - y0, 10],
                 set={"RigidBody.trigger": True, **values})

    def camera_zone(self, name, x0, x1, y0, y1, distance):
        self.add(name, ((x0 + x1) / 2, (y0 + y1) / 2, 0), scale=[x1 - x0, y1 - y0, 10],
                 set={"CameraZone.distance": distance, "CameraZone.blend": 1.5})

    def swinging_door(self, name, x, floor):
        """Across the way, hinged at its far side; it swings both ways and back."""
        height, width = 2.3, 2.2
        self.add(name + "-post", (x, floor + 1.2, -width / 2 - 0.12), model="model.block-steel",
                 scale=[0.2, 2.4, 0.2], body="box")
        self.add(name, (x, floor + 0.08 + height / 2, 0), model="model.block-wood", scale=[0.1, height, width],
                 body="box", set={"RigidBody.type": "DYNAMIC", "RigidBody.mass": 25, "Joint.to": name + "-post",
                                  "Joint.anchor": [0, 0, -0.5], "Joint.min": -100, "Joint.max": 100,
                                  "Joint.spring": 0.4})

    def hanging_bridge(self, name, x0, x1, top, sag, planks, left, right):
        """Planks on hinges between two bodies, hanging in the form of a parabola."""
        middle, half = (x0 + x1) / 2, (x1 - x0) / 2
        points = []
        for i in range(planks + 1):
            x = x0 + (x1 - x0) * i / planks
            points.append((x, top - 0.05 - sag * (1 - ((x - middle) / half) ** 2)))
        for i in range(planks):
            (ax, ay), (bx, by) = points[i], points[i + 1]
            length, angle = math.hypot(bx - ax, by - ay), math.degrees(math.atan2(by - ay, bx - ax))
            self.add("%s-%d" % (name, i + 1), ((ax + bx) / 2, (ay + by) / 2, 0), model="model.block-wood",
                     rotation=[0, 0, round(angle, 2)], scale=[round(length, 3), 0.08, 2.2], body="box",
                     set={"RigidBody.type": "DYNAMIC", "RigidBody.mass": 25,
                          "Joint.to": left if i == 0 else "%s-%d" % (name, i), "Joint.anchor": [-0.5, 0, 0],
                          "Joint.axis": [0, 0, 1], "Joint.friction": 1})
        self.add(name + "-end", (points[-1][0], points[-1][1], 0),
                 set={"Joint.body": "%s-%d" % (name, planks), "Joint.to": right, "Joint.axis": [0, 0, 1]})

    def path(self, name, *places):
        for i, place in enumerate(places):
            self.add("%s-%d" % (name, i + 1), (place[0], place[1], 0),
                     set={"PathPoint.path": name, "PathPoint.order": i + 1})

    def lamp(self, x, y):
        self.prefab("lamp", x, y, -0.6, rotation=[0, 90, 0])


def meadow(level):
    level.zone("environment-meadow", -30, MEADOW_END, -12, 40, **{"EnvironmentZone.environment": "env.meadow"})
    level.add("hero-start", (0, 0, 0), spawn="player")
    level.prefab("checkpoint", 1.5, 0, set={"Checkpoint.order": 1})
    level.zone("pit-meadow", -30, MEADOW_END, -7, -5, **{"Hazard.damage": 1})
    level.hidden_coin("meadow", -14.5, 5.1)
    level.coins((5, 0.8), (6.5, 0.8), (9.5, 1.9), (15.2, 2.2), (19, 1.3))
    level.prefab("crate", 24, 1.05)
    level.coins((29, 3.3), (33, 6.3), (34.5, 6.3), (36, 6.3))
    level.board("meadow-board-1", 46, 49, 5.5)
    level.board("meadow-board-2", 46.8, 49, 7.1)
    level.board("meadow-board-3", 51, 54, 6.6)
    level.coins((47.8, 7.9), (52, 7.4), (53, 7.4), (58, 6.3))
    level.prefab("spikes", 40, 5.5)
    level.coins((40, 7.6),)


def works(level):
    level.zone("environment-works", MEADOW_END, WORKS_END, -12, 40, **{"EnvironmentZone.environment": "env.works"})
    level.prefab("checkpoint", 64.5, 5.5, set={"Checkpoint.order": 2})
    level.swinging_door("works-door", 68.5, 5.5)
    level.lamp(66, 11.5)
    level.lamp(72, 11.5)
    level.coins((71, 6.3), (76, 9.0), (76, 10.5))
    level.mover("works-lift", 74.1, 77.9, 5.5, **{"PathMover.by": [0, 6, 0], "PathMover.speed": 2.5,
                                                 "PathMover.onCall": True, "PathMover.running": False})
    level.zone("call-works-lift", 73, 79, 5, 14, **{"LiftCall.lift": "works-lift"})
    level.board("works-board", 80.5, 83.5, 14.2)
    level.hidden_coin("works", 82, 15.1)
    level.lamp(85, 17.8)
    level.prefab("checkpoint", 86, 11.5, set={"Checkpoint.order": 3})
    for x in (89, 91, 93, 95, 97, 99):
        level.prefab("spikes", x, 5.5)
    level.mover("works-ferry", 88.6, 91.2, 11.4, **{"PathMover.path": "works-ferry-way", "PathMover.speed": 2.8,
                                                   "PathMover.wait": 1.5})
    level.path("works-ferry-way", (94.5, 12.4), (99.2, 11.25))
    level.camera_zone("view-works-ferry", 86.5, 102, 5, 18, 15)
    level.coins((92, 12.6), (94.5, 13.6), (97, 12.9))
    for x in (107, 109, 111, 113):
        level.prefab("spikes", x, 6.5)
    level.add("works-wheel", (110, 11.2, 0), model="model.wheel", body="hulls",
              set={"RigidBody.type": "KINEMATIC", "RigidBody.friction": 1, "PathMover.spin": [0, 0, -35]})
    level.coins((110, 14.6), (116, 12.3))
    level.lamp(104, 17.8)
    level.lamp(117, 17.8)
    level.swinging_door("works-exit-door", 121.5, 11.5)


def shaft(level):
    level.zone("environment-shaft", WORKS_END, SHAFT_END, -12, 60, **{"EnvironmentZone.environment": "env.shaft"})
    level.prefab("checkpoint", 124, 11.5, set={"Checkpoint.order": 4})
    level.zone("pit-shaft", WORKS_END, SHAFT_END, 2, 4, **{"Hazard.damage": 1})
    level.hanging_bridge("shaft-bridge", 128, 136, 11.5, 0.6, 10, "shaft-ledge", "shaft-bottom")
    level.coins((130, 11.9), (132, 11.8), (134, 11.9), (142.6, 14.5), (142.6, 16.5), (142.6, 18.5))
    level.hidden_coin("shaft", 140.7, 21.9)
    level.camera_zone("view-shaft", 137, 152, 11, 30, 14)
    level.prefab("spring-pad", 150, 19, set={"SpringPad.height": 7})
    level.coins((151.3, 23.5), (152.8, 25.5))


def ridge(level):
    level.zone("environment-ridge", SHAFT_END, 240, -12, 60, **{"EnvironmentZone.environment": "env.ridge"})
    level.prefab("checkpoint", 156.5, 23.5, set={"Checkpoint.order": 5})
    level.zone("pit-ridge", SHAFT_END, 240, 13, 15, **{"Hazard.damage": 1})
    level.camera_zone("view-ridge", 160, 190, 15, 45, 15)
    level.mover("ridge-lift", 165.6, 168.4, 23.5, **{"PathMover.by": [0, 3, 0], "PathMover.speed": 1.6,
                                                    "PathMover.wait": 1.2})
    level.coins((167, 25), (172, 27.3))
    level.prefab("spikes", 173.5, 26.5)
    level.board("ridge-board-1", 178, 180.6, 26.5)
    level.board("ridge-board-2", 182.8, 185.4, 27.5)
    level.coins((179.3, 27.3), (184.1, 28.3))
    level.prefab("checkpoint", 189.5, 27.5, set={"Checkpoint.order": 6})
    level.coins((195.6, 30.5), (195.6, 32.5))
    level.board("ridge-low-board", 205.5, 208, 31.2)
    level.hidden_coin("ridge", 207, 32)
    level.camera_zone("view-ridge-ferry", 199, 219, 20, 45, 16)
    level.mover("ridge-ferry", 203.4, 206, 33.9, **{"PathMover.path": "ridge-ferry-way", "PathMover.speed": 3,
                                                   "PathMover.wait": 1.5})
    level.path("ridge-ferry-way", (210, 35.2), (215.4, 33.75))
    level.coins((208, 35.6), (210.5, 36.4), (213, 35.8))
    level.prefab("goal", 225, 34)


def write_map():
    level = LevelMap()
    for part in (meadow, works, shaft, ridge):
        part(level)
    objects = ",\n".join("    " + json.dumps(o) for o in level.objects)
    MAP.write_text('{\n  "version": 1,\n  "base": "level.side-terrain",\n  "environment": "env.meadow",\n'
                   '  "objects": [\n' + objects + "\n  ]\n}\n", newline="\n")
    print(MAP.name, len(level.objects), "objects")


if __name__ == "__main__":
    for what in sys.argv[1:]:
        {"terrain": write_terrain, "map": write_map}[what]()
