"""Makes the level of demo-platformer3d (F3-071): a valley of 80 x 80 m with a brook, a ruin and a tower. Run:

python make_valley_level.py terrain    the ground, the buildings and the scenery, core/assets/models/valley-terrain.glb
python make_valley_level.py map        the first version of core/assets/maps/valley.map.json; what was changed in the map
                                       editor since then is lost

X goes to the left of a hero who looks along +Z, from the start in the south to the buildings in the north.
"""
import math
import random
import sys
from pathlib import Path

from gltf_writer import join, polygon
from level_parts import LevelMap, Terrain

ASSETS = Path(__file__).parent / "core" / "assets"
TERRAIN, MAP = ASSETS / "models" / "valley-terrain.glb", ASSETS / "maps" / "valley.map.json"

HALF = 40                        # the valley reaches from -40 to 40 along X and Z
PIECE = 20                       # the ground is drawn and culled in squares of this size
METAL_LAYER = 2                  # walls the hero can jump off (WallMoves.mask in prefab.hero)
WATER = -0.7
BROOK_HALF_WIDTH = 2.6
RUIN_FLOOR, TOWER_FLOOR, ROOF = 1.0, 2.0, 24.0

# Level ground: from x, to x, from z, to z, height, and how far it blends into the land.
PADS = [(-33.5, -6.5, 10.5, 29.5, RUIN_FLOOR, 4.0), (10.5, 32.5, 12.5, 33, TOWER_FLOOR, 5.0),
        (22, 33, -27, -17, 0.5, 4.0)]
HILL_X, HILL_Z, HILL_RADIUS, HILL_HEIGHT = -20, -25, 13, 7
PATHS = [[(0, -32), (2, -20), (10, -14), (10, 0), (2, 5), (-6, 7), (-14, 10)],
         [(2, 5), (9, 10), (17, 13)], [(2, -20), (-9, -22)], [(2, -20), (14, -21), (23, -22)],
         [(2, -20), (-6, -14), (-12, -11)]]


def clamp(value):
    return max(0.0, min(1.0, value))


def smooth(value):
    value = clamp(value)
    return value * value * (3 - 2 * value)


def brook_z(x):
    return -6 + 3 * math.sin(x / 13)


def height(x, z):
    """The ground at a place."""
    land = 0.9 + 0.5 * math.sin(x * 0.17) + 0.4 * math.cos(z * 0.21 + 1) + 0.3 * math.sin((x + z) * 0.11)
    hill = math.hypot(x - HILL_X, z - HILL_Z) / HILL_RADIUS
    if hill < 1:
        land += HILL_HEIGHT * (0.5 + 0.5 * math.cos(math.pi * hill))
    border = max(abs(x), abs(z))
    land += (13 + 2 * math.sin(x * 0.4) + 2 * math.cos(z * 0.37)) * smooth((border - 34) / 6)
    for x0, x1, z0, z1, level, blend in PADS:
        distance = math.hypot(max(x0 - x, 0, x - x1), max(z0 - z, 0, z - z1))
        land += (level - land) * smooth(1 - distance / blend)
    from_brook = abs(z - brook_z(x))
    land += (0.3 - land) * smooth((8 - from_brook) / 3.5) * (1 - smooth((border - 34) / 6))
    return land + (-1.9 - land) * smooth((BROOK_HALF_WIDTH + 1.1 - from_brook) / 2.3)


def from_path(x, z):
    """Metres to the next path."""
    nearest = 99.0
    for path in PATHS:
        for (ax, az), (bx, bz) in zip(path, path[1:]):
            t = clamp(((x - ax) * (bx - ax) + (z - az) * (bz - az)) / ((bx - ax) ** 2 + (bz - az) ** 2))
            nearest = min(nearest, math.hypot(x - ax - t * (bx - ax), z - az - t * (bz - az)))
    return nearest


def in_pad(x, z, margin):
    return any(x0 - margin < x < x1 + margin and z0 - margin < z < z1 + margin for x0, x1, z0, z1, _, _ in PADS)


def inner_trees():
    """Trees that stand where the hero runs; their trunks get bodies in the map."""
    chance = random.Random(71)
    places = []
    while len(places) < 24:
        x, z = chance.uniform(-33, 33), chance.uniform(-33, 33)
        if (from_path(x, z) > 2.5 and abs(z - brook_z(x)) > 5.5 and not in_pad(x, z, 1.5)
                and math.hypot(x - HILL_X, z - HILL_Z) > 5 and math.hypot(x, z + 30) > 4
                and all(math.hypot(x - ox, z - oz) > 4 for ox, oz, _ in places)):
            places.append((x, z, chance.uniform(1.1, 1.7)))
    return places


# ---- the ground and the buildings ----

def build_ground(terrain):
    """The height field, flat triangles of one metre coloured by what they are."""
    colors = {name: terrain.file.material(name, color) for name, color in (
        ("meadow", (0.4, 0.66, 0.28)), ("meadow-dark", (0.35, 0.6, 0.26)), ("path", (0.66, 0.54, 0.36)),
        ("slope", (0.47, 0.44, 0.42)), ("shore", (0.6, 0.54, 0.4)), ("paving", (0.55, 0.53, 0.5)))}

    def look(points):
        x, y, z = (sum(p[i] for p in points) / 3 for i in range(3))
        steep = polygon(points)[1][1]
        if steep < 0.74 and abs(z - brook_z(x)) > 5:
            return "slope"
        if y < -0.1:
            return "shore"
        if -20.6 < x < -7.4 and 11.4 < z < 26.6 or -32.5 < x < -20 and 16 < z < 28.5:
            return "paving"
        if from_path(x, z) < 1.1:
            return "path"
        return "meadow" if (math.floor(x) * 7 + math.floor(z) * 13) % 5 else "meadow-dark"

    for column in range(-HALF, HALF, PIECE):
        for row in range(-HALF, HALF, PIECE):
            middle_x, middle_z = column + PIECE / 2, row + PIECE / 2
            shapes = {}
            for x in range(column, column + PIECE):
                for z in range(row, row + PIECE):
                    a, b, c, d = ([i, height(i, k), k] for i, k in ((x, z), (x, z + 1), (x + 1, z + 1), (x + 1, z)))
                    for points in ((a, b, c), (a, c, d)):
                        local = polygon([[p[0] - middle_x, p[1], p[2] - middle_z] for p in points])
                        shapes.setdefault(look(points), []).append(local)
            name = "ground-%d-%d" % ((column + HALF) // PIECE + 1, (row + HALF) // PIECE + 1)
            terrain.file.node(name, terrain.file.mesh(*((join(*faces), colors[key])
                                                        for key, faces in sorted(shapes.items()))),
                              (middle_x, 0, middle_z), body="mesh", RigidBody__friction=0.8)


def build_brook(terrain):
    water = terrain.file.material("water", (0.3, 0.6, 0.75), asset="material.water")
    strips = []
    for x in range(-HALF, HALF, 2):
        near, far = (brook_z(x) - 4, brook_z(x + 2) - 4), (brook_z(x) + 4, brook_z(x + 2) + 4)
        strips.append(polygon([[x, WATER, near[0]], [x, WATER, far[0]], [x + 2, WATER, far[1]], [x + 2, WATER, near[1]]]))
    terrain.file.node("brook-water", terrain.file.mesh((join(*strips), water)))
    for number, x in enumerate((-12, -15.5, -19, -22.5)):
        z = brook_z(x)
        terrain.block("brook-stone-%d" % (number + 1), "stone", x - 1.1, x + 1.1, -2.5, 0.2, z - 1.1, z + 1.1)


def build_ruin(terrain):
    """A hall with a gallery in the north, and a corridor that leads round a corner to stairs up to its roof."""
    def wall(name, x0, x1, z0, z1, top, bottom=RUIN_FLOOR - 1):
        building = "ruin-hall" if name.startswith(("hall", "pillar")) else "ruin-corridor"
        terrain.block("ruin-" + name, "rock-side", x0, x1, bottom, top, z0, z1, building=building)

    wall("hall-south-left", -20.6, -15.35, 11.4, 12, 9)
    wall("hall-south-right", -12.65, -7.4, 11.4, 12, 9)
    wall("hall-south-lintel", -15.35, -12.65, 11.4, 12, 9, 3.6)
    wall("hall-east", -8, -7.4, 12, 26.6, 9)
    wall("hall-north", -20.6, -8, 26, 26.6, 9)
    wall("hall-west-front", -20.6, -20, 12, 16.65, 9)
    wall("hall-west-back", -20.6, -20, 19.35, 26, 9)
    wall("hall-west-lintel", -20.6, -20, 16.65, 19.35, 9, 3.6)
    for number, (x, z) in enumerate(((-17.5, 15.5), (-10.5, 15.5), (-17.5, 20.5), (-10.5, 20.5))):
        wall("pillar-%d" % (number + 1), x - 0.5, x + 0.5, z - 0.5, z + 0.5, 7.5 - number)
    terrain.block("ruin-gallery", "rock-side", -20, -8, 0, 6.4, 23, 26, slab="rock-top", building="ruin-hall")

    wall("corridor-south", -32.5, -20.6, 16, 16.5, 5)
    wall("corridor-north", -29, -20.6, 19.5, 20, 5)
    wall("corridor-west", -32.5, -32, 16.5, 28.5, 5)
    wall("corridor-east", -29, -28.5, 20, 25, 5)
    wall("corridor-ceiling", -32.5, -20.6, 16, 20, 5.4, 5)
    wall("corridor-ceiling-corner", -32.5, -28.5, 20, 25, 5.4, 5)
    wall("stairs-ceiling", -32.5, -29, 25, 28.5, 5.4, 5)
    wall("stairs-south", -28.5, -20.6, 24.5, 25, 5)
    wall("stairs-north", -32, -20, 28, 28.5, 5)
    steps = 16
    for step in range(steps):
        wall("stair-%d" % (step + 1), -29 + step * 6 / steps, -23, 25, 28, RUIN_FLOOR + (step + 1) * 4 / steps,
             RUIN_FLOOR + step * 4 / steps)
    wall("landing", -23, -20.6, 25, 28, 5)
    terrain.block("ruin-lone-pillar", "rock-side", -23.1, -20.5, -1, 5, 34, 36.6, slab="rock-top")


def build_tower(terrain):
    """A block whose way up leads once around it: south, east, north, west, roof."""
    def platform(name, x0, x1, z0, z1, top, thickness=1.2):
        terrain.block("tower-" + name, "rock-side", x0, x1, top - thickness, top, z0, z1, slab="rock-top", building="tower")

    platform("core", 16, 26, 18, 28, ROOF, ROOF)
    platform("south", 20, 26, 14.9, 18, 8)
    platform("north-east", 23, 26, 28, 31.2, 12)
    platform("north-west", 12.5, 16, 25, 31.2, 12)
    platform("west-low", 12.5, 16, 21, 24.5, 15)
    platform("west-high", 12.2, 16, 16.5, 20.5, 18)
    terrain.block("tower-steel-outer", "steel", 12.2, 13, 18, 25.4, 16.5, 20.5, building="tower", RigidBody__layer=METAL_LAYER)
    terrain.block("tower-steel-inner", "steel", 15.9, 16, 18.4, 23.6, 18, 20.5, building="tower", RigidBody__layer=METAL_LAYER)
    top = ROOF + 5.2
    for name, x0, x1, z0, z1, bottom in (("south", 21, 25.6, 22, 22.5, ROOF), ("north", 21, 25.6, 27.2, 27.7, ROOF),
                                         ("east", 25.6, 26, 22, 27.7, ROOF), ("west-front", 21, 21.5, 22.5, 23.9, ROOF),
                                         ("west-back", 21, 21.5, 25.9, 27.2, ROOF),
                                         ("west-lintel", 21, 21.5, 23.9, 25.9, ROOF + 2.8)):
        terrain.block("tower-chamber-" + name, "rock-side", x0, x1, bottom, top, z0, z1, building="tower")


def build_scenery(terrain):
    terrain.block("crag", "rock-side", 27, 31, -1, 9.5, -24, -20, slab="rock-top")
    for x, z, size in inner_trees():
        terrain.tree(x, height(x, z) - 0.1, z, size)
    for _ in range(70):
        along, across, side = random.uniform(-39, 39), random.uniform(35.5, 39), random.choice((-1, 1))
        x, z = (along, across * side) if random.random() < 0.5 else (across * side, along)
        if abs(z - brook_z(x)) > 5:
            terrain.tree(x, height(x, z) - 0.2, z, random.uniform(1.2, 2.2))
    for number in range(14):
        angle = 2 * math.pi * number / 14
        terrain.rock_spire(62 * math.sin(angle), -5, 62 * math.cos(angle), random.uniform(22, 38), random.uniform(20, 30))


def write_terrain():
    random.seed(71)
    terrain = Terrain(piece_depth=24.0)
    for build in (build_ground, build_brook, build_ruin, build_tower, build_scenery):
        build(terrain)
    terrain.write(TERRAIN)


# ---- the map ----

def on_ground(x, z, above=0.0):
    return x, height(x, z) + above, z


def valley(level):
    level.box_zone("environment-valley", (-45, -12, -45), (45, 60, 45), **{
        "RigidBody.trigger": True, "EnvironmentZone.environment": "env.valley"})
    level.add("hero-start", on_ground(0, -31), spawn="player")
    for x, z in ((2, -28), (-3, 4), (13.5, 13.5)):
        level.prefab("checkpoint", *on_ground(x, z), rotation=[90, 0, 0])
    for side, (low, high) in {"west": ((-40, -5, -40), (-39, 40, 40)), "east": ((39, -5, -40), (40, 40, 40)),
                              "south": ((-40, -5, -40), (40, 40, -39)), "north": ((-40, -5, 39), (40, 40, 40))}.items():
        level.box_zone("border-" + side, low, high, **{"RigidBody.friction": 0})
    for number, (x, z, _) in enumerate(inner_trees()):
        y = height(x, z)
        level.box_zone("tree-trunk-%d" % (number + 1), (x - 0.25, y - 1, z - 0.25), (x + 0.25, y + 4, z + 0.25),
                       **{"RigidBody.friction": 0.5})
    for number, x in enumerate(range(-HALF, HALF, 8)):
        z = brook_z(x + 4)
        level.trigger_zone("brook-%d" % (number + 1), (x, -3, z - 4), (x + 8, -1, z + 4), **{
            "Hazard.damage": 1, "Hazard.returnsToBank": True})

    x, z = 10, brook_z(10)
    for name, way in (("south", z - 5), ("north", z + 5)):
        level.slab("bridge-" + name, "stone", (x, 0.75, way), (2.8, 1.0, 2))
    level.hanging_bridge("bridge", z - 4, z + 4, 0.75, 0.6, 10, "bridge-south", "bridge-north", along_z_at=x)

    level.prefab("crystal", *on_ground(HILL_X, HILL_Z, 1.1))
    level.prefab("crystal", -22.5, 1.3, brook_z(-22.5))
    level.prefab("spring-pad", *on_ground(24.6, -22), set={"SpringPad.height": 11.5})
    level.prefab("crystal", 29, 10.6, -22)
    for place in ((-6, -26), (-9, -22), (-12, -23.5), (-6, -14), (-12, brook_z(-12)), (-15.5, brook_z(-15.5)),
                  (14, -21), (18, -21.5), (10, 1.5), (5, 4), (-9, 8), (9, 10)):
        level.prefab("coin", *(on_ground(*place, 0.9) if abs(place[1] - brook_z(place[0])) > 3
                               else (place[0], 1.1, place[1])))
    for x, z in ((4, 11), (5.3, 11.6), (4.4, 12.6)):
        level.prefab("barrel", *on_ground(x, z, 0.75))
    for x, z in ((6, -24), (-2, 12)):
        level.prefab("ball", *on_ground(x, z, 0.8))
    for x, z in ((-4, 15), (-5.4, 16)):
        level.prefab("crate", *on_ground(x, z, 0.75))


def ruin(level):
    level.trigger_zone("environment-ruin", (-32.5, 0, 11.4), (-7.4, 9.5, 28.5),
                       **{"EnvironmentZone.environment": "env.ruin", "EnvironmentZone.blendSeconds": 1.5})
    level.swinging_door("ruin-door", -14, RUIN_FLOOR, 11.7, along_z=True)
    level.swinging_door("corridor-door", -20.3, RUIN_FLOOR, 18)
    level.prefab("crate", -14, RUIN_FLOOR + 0.56, 19)
    level.prefab("crystal", -14, 7.5, 24.5)
    level.slab("narrow-board", "wood", (-21.8, 5, 31.3), (0.6, 0.2, 5.6), **{"NarrowBoard.easing": 0.7})
    level.prefab("crystal", -21.8, 6.1, 35.3)
    for x, y, z in ((-24, 1.9, 18), (-28, 1.9, 18), (-30.5, 1.9, 22), (-26, 4, 26.5), (-18, 7.3, 24.5), (-10, 7.3, 24.5)):
        level.prefab("coin", x, y, z)
    for x, z in ((-25, 18), (-30.5, 23)):
        level.prefab("lamp", x, 5, z, rotation=[0, 90, 0], set={"LightCone.length": 3.5})
    level.box_zone("view-hall", (-20, 0, 12), (-8, 9, 26), **{"CameraZone.distance": 4.5})
    level.box_zone("view-corridor", (-32, 0, 16.5), (-20.6, 5, 19.5), **{"CameraZone.distance": 2.6,
                                                                       "CameraZone.priority": 1})
    level.box_zone("view-corridor-corner", (-32, 0, 19.5), (-29, 5, 28), **{"CameraZone.distance": 2.6,
                                                                          "CameraZone.priority": 1})


def tower(level):
    level.trigger_zone("environment-tower", (11, 6, 12), (32, 60, 34),
                       **{"EnvironmentZone.environment": "env.tower"})
    level.moving_slab("tower-lift", (18.2, TOWER_FLOOR + 0.1, 16.3), (3, 0.3, 3), **{
        "PathMover.by": [0, 5.9, 0], "PathMover.speed": 2.5, "PathMover.onCall": True, "PathMover.running": False})
    level.trigger_zone("call-tower-lift", (16, TOWER_FLOOR - 1, 14), (21, 10, 18), **{"LiftCall.lift": "tower-lift"})
    level.moving_slab("tower-ferry", (27.75, 8, 16.4), (3, 0.3, 3), **{
        "PathMover.path": "tower-ferry-way", "PathMover.speed": 2.5, "PathMover.wait": 2})
    level.path_3d("tower-ferry-way", (27.75, 10.35, 23), (27.75, 11.85, 29.6))
    level.add("tower-wheel", (19.5, 11.7, 29.6), model="model.wheel", body="hulls", set={
        "RigidBody.type": "KINEMATIC", "RigidBody.friction": 1, "PathMover.spin": [0, 0, 35]})
    level.box_zone("view-tower", (11, 6, 12), (32, 23.5, 34), **{"CameraZone.distance": 8, "CameraZone.blend": 1.5})
    level.box_zone("view-tower-walls", (12.2, 18.2, 16.5), (16, 24.6, 20.5), **{
        "CameraZone.distance": 8, "CameraZone.fixedYaw": True, "CameraZone.yaw": 180, "CameraZone.pitch": 12,
        "CameraZone.priority": 1})
    level.add("tower-gate", (20.8, ROOF + 1.4, 24.9), prefab="prefab.crystal-gate", scale=[0.3, 2.8, 2.2])
    level.prefab("goal", 23.6, ROOF, 24.9)
    for x, y, z in ((18.2, 6, 16.3), (23, 8.9, 16.4), (27.75, 12, 23), (24.5, 12.9, 29.6), (19.5, 15, 29.6),
                    (14.2, 12.9, 28), (14.2, 15.9, 22.7), (14.5, 20.5, 18.5), (14.5, 22.5, 18.5), (18, 24.9, 20)):
        level.prefab("coin", x, y, z)


def write_map():
    level = LevelMap()
    for part in (valley, ruin, tower):
        part(level)
    level.write(MAP, "level.valley-terrain", "env.valley")


if __name__ == "__main__":
    for what in sys.argv[1:]:
        {"terrain": write_terrain, "map": write_map}[what]()
