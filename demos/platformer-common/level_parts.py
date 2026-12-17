"""What the scripts for both platformer levels share: the ground with its scenery, and the map's objects (F3-070)."""
import json
import math
import random

from gltf_writer import GltfFile, box, cone, join

# The top and the sides of the ground, by look.
COLORS = {
    "grass": ((0.42, 0.68, 0.28), (0.5, 0.36, 0.23)),
    "floor": ((0.45, 0.47, 0.53), (0.33, 0.34, 0.4)),
    "rock": ((0.5, 0.48, 0.5), (0.37, 0.34, 0.38)),
}


class Terrain:
    """Builds the .glb: blocks with a body of their own, and scenery in pieces that are drawn as one."""

    PIECE_LENGTH = 24.0          # along X; what is out of the picture is not drawn, piece by piece

    def __init__(self, piece_depth=None):
        """piece_depth cuts the scenery along Z too, for a level that is open in all directions."""
        self.file = GltfFile()
        self.piece_depth = piece_depth
        self.buildings = {}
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

    def scenery(self, x, *parts, z=0.0):
        """Adds shapes without a body, in the level's own coordinates, to the piece around x (and z)."""
        piece = int(x // self.PIECE_LENGTH), int(z // self.piece_depth) if self.piece_depth else 0
        self.pieces.setdefault(piece, []).extend(parts)

    def block(self, name, look, x0, x1, y0, y1, z0, z1, slab=None, building=None, **properties):
        """A block with a body: a node at its middle with the block's size. Blocks of a building are drawn as one."""
        x, y, z = (x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2
        middle = (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2
        at_x, at_y, at_z = middle if building else (0, 0, 0)
        parts = [(box(at_x - x, at_y - y, at_z - z, at_x + x, at_y + y, at_z + z), self.colors[look])]
        if slab:
            parts.append((box(at_x - x - 0.06, at_y + y - 0.35, at_z - z, at_x + x + 0.06, at_y + y + 0.01,
                              at_z + z + 0.08), self.colors[slab]))
        if building:
            self.buildings.setdefault(building, []).extend(parts)
        self.file.node(name, None if building else self.file.mesh(*parts), middle, None, None,
                       body="box", RigidBody__halfExtents=[x, y, z], **properties)

    def decoration(self, look, x0, x1, y0, y1, z0, z1):
        self.scenery((x0 + x1) / 2, (box(x0, y0, z0, x1, y1, z1), self.colors[look]))

    def ground(self, name, x0, x1, top, bottom, look, z0, z1):
        """One block to stand on, under a slab in the colour of its top that reaches over the edges a little."""
        self.block(name, look + "-side", x0, x1, bottom, top, z0, z1, slab=look + "-top", RigidBody__friction=0.8)

    def tree(self, x, y, z, size):
        height = size * random.uniform(0.9, 1.25)
        crown = join(*(cone(x, z, y + low * height, y + high * height, radius * size, 7)
                       for low, high, radius in ((0.8, 2.4, 1.1), (1.6, 3.2, 0.85), (2.4, 3.9, 0.6))))
        self.scenery(x, (cone(x, z, y, y + height, 0.2 * size, 6, 0.15 * size), self.colors["bark"]),
                      (crown, random.choice(self.leaves)), z=z)

    def rock_spire(self, x, y, z, height, width):
        self.scenery(x, (cone(x, z, y, y + height, 0.5 * width, 6, 0.12 * width), self.colors["stone"]), z=z)

    def write(self, path):
        for number, piece in enumerate(sorted(self.pieces)):
            self.file.node("scenery-%d" % (number + 1), self.file.mesh(*self.pieces[piece]))
        for name, parts in self.buildings.items():
            self.file.node(name, self.file.mesh(*parts))
        self.file.write(path)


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

    def slab(self, name, look, place, size, **values):
        """A block given by the middle of its top and its size, for a level that is open in all directions."""
        keys = {"set": values} if values else {}
        self.add(name, (place[0], place[1] - size[1] / 2, place[2]), model="model.block-" + look, scale=list(size),
                 body="box", **keys)

    def moving_slab(self, name, place, size, **values):
        self.slab(name, "lift", place, size, **{"RigidBody.type": "KINEMATIC", "RigidBody.friction": 0.8, **values})

    def box_zone(self, name, low, high, **values):
        """A zone between two corners."""
        self.add(name, [(low[i] + high[i]) / 2 for i in range(3)], scale=[high[i] - low[i] for i in range(3)],
                 set=values)

    def trigger_zone(self, name, low, high, **values):
        self.box_zone(name, low, high, **{"RigidBody.trigger": True, **values})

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

    def swinging_door(self, name, x, floor, z=0.0, along_z=False):
        """Across the way along X or Z, hinged at one side; it swings both ways and back."""
        height, width = 2.3, 2.2
        hinge = width / 2 + 0.12
        turned = {"rotation": [90, 0, 0]} if along_z else {}
        self.add(name + "-post", (x - hinge, floor + 1.2, z) if along_z else (x, floor + 1.2, z - hinge),
                 model="model.block-steel", scale=[0.2, 2.4, 0.2], body="box")
        self.add(name, (x, floor + 0.08 + height / 2, z), model="model.block-wood", **turned,
                 scale=[0.1, height, width], body="box", set={"RigidBody.type": "DYNAMIC", "RigidBody.mass": 25, "Joint.to": name + "-post",
                                  "Joint.anchor": [0, 0, -0.5], "Joint.min": -100, "Joint.max": 100,
                                  "Joint.spring": 0.4})

    def hanging_bridge(self, name, x0, x1, top, sag, planks, left, right, along_z_at=None):
        """Planks on hinges between two bodies, hanging in the form of a parabola.

        It goes along X on the line z = 0, or along Z from x0 to x1 at the X of along_z_at.
        """
        along_z = along_z_at is not None

        def place(way, height):
            return (along_z_at, height, way) if along_z else (way, height, 0)
        axis = [1, 0, 0] if along_z else [0, 0, 1]
        middle, half = (x0 + x1) / 2, (x1 - x0) / 2
        points = []
        for i in range(planks + 1):
            x = x0 + (x1 - x0) * i / planks
            points.append((x, top - 0.05 - sag * (1 - ((x - middle) / half) ** 2)))
        for i in range(planks):
            (ax, ay), (bx, by) = points[i], points[i + 1]
            length, angle = math.hypot(bx - ax, by - ay), math.degrees(math.atan2(by - ay, bx - ax))
            self.add("%s-%d" % (name, i + 1), place((ax + bx) / 2, (ay + by) / 2), model="model.block-wood",
                     rotation=[0, round(-angle, 2), 0] if along_z else [0, 0, round(angle, 2)],
                     scale=[2.2, 0.08, round(length, 3)] if along_z else [round(length, 3), 0.08, 2.2], body="box",
                     set={"RigidBody.type": "DYNAMIC", "RigidBody.mass": 25,
                          "Joint.to": left if i == 0 else "%s-%d" % (name, i), "Joint.anchor": [0, 0, -0.5] if along_z else [-0.5, 0, 0], "Joint.axis": axis, "Joint.friction": 1})
        self.add(name + "-end", place(points[-1][0], points[-1][1]),
                 set={"Joint.body": "%s-%d" % (name, planks), "Joint.to": right, "Joint.axis": axis})

    def path(self, name, *places):
        for i, place in enumerate(places):
            self.add("%s-%d" % (name, i + 1), (place[0], place[1], 0),
                     set={"PathPoint.path": name, "PathPoint.order": i + 1})

    def path_3d(self, name, *places):
        for i, place in enumerate(places):
            self.add("%s-%d" % (name, i + 1), place, set={"PathPoint.path": name, "PathPoint.order": i + 1})

    def lamp(self, x, y):
        self.prefab("lamp", x, y, -0.6, rotation=[0, 90, 0])

    def write(self, path, base, environment):
        objects = ",\n".join("    " + json.dumps(o) for o in self.objects)
        path.write_text('{\n  "version": 1,\n  "base": "%s",\n  "environment": "%s",\n  "objects": [\n'
                        % (base, environment) + objects + "\n  ]\n}\n", newline="\n")
        print(path.name, len(self.objects), "objects")
