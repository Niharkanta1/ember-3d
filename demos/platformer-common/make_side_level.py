"""Makes the side-view level of demo-platformer25d (F3-070). Run:

python make_side_level.py terrain    the ground and scenery, core/assets/models/side-terrain.glb
python make_side_level.py map        the first version of core/assets/maps/side-level.map.json; what was changed in the
                                     map editor since then is lost

The level runs along +X in four parts; the hero stays on z = 0 and the camera looks from +Z.
"""
import random
import sys
from pathlib import Path

from level_parts import LevelMap, Terrain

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
    terrain.block("works-roof", "wall", MEADOW_END, WORKS_END, roof, roof + 1, BACK, FRONT)
    terrain.block("works-front-wall", "wall", MEADOW_END, MEADOW_END + 1, 8.4, roof, BACK, FRONT)
    terrain.block("works-back-wall", "wall", WORKS_END - 1, WORKS_END, 14.4, roof, BACK, FRONT)
    terrain.block("works-door-lintel", "wall", 68, 69, 8.0, roof, BACK, FRONT)
    for x in range(66, 120, 8):
        terrain.decoration("window", x, x + 3, 13.5, 16.5, BACK, BACK + 0.05)
        terrain.decoration("steel", x - 2.2, x - 1.8, -2, roof, BACK, BACK + 0.35)
    for y in (9.3, 12.6):
        terrain.decoration("steel", MEADOW_END + 1, WORKS_END - 1, y, y + 0.3, BACK, BACK + 0.3)


def build_shaft_and_ridge(terrain):
    terrain.block("shaft-steel-left", "steel", 140.2, 141.2, 14, 21, BACK, FRONT, RigidBody__layer=METAL_LAYER)
    terrain.block("shaft-steel-right", "steel", 144, 144.4, 13, 18.6, BACK, FRONT, RigidBody__layer=METAL_LAYER)
    terrain.block("ridge-steel-left", "steel", 193.2, 194.2, 30, 36, BACK, FRONT, RigidBody__layer=METAL_LAYER)
    terrain.block("ridge-steel-right", "steel", 197, 197.4, 29, 33.6, BACK, FRONT, RigidBody__layer=METAL_LAYER)
    for i in range(12):
        terrain.rock_spire(126 + i * 9.5, -2, random.uniform(-30, -11), random.uniform(14, 36), random.uniform(7, 14))


def write_terrain():
    random.seed(70)
    terrain = Terrain()
    for piece in GROUND:
        terrain.ground(*piece, BACK, FRONT)
    build_meadow(terrain)
    build_works(terrain)
    build_shaft_and_ridge(terrain)
    terrain.write(TERRAIN)


# ---- the map ----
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
    level.write(MAP, "level.side-terrain", "env.meadow")


if __name__ == "__main__":
    for what in sys.argv[1:]:
        {"terrain": write_terrain, "map": write_map}[what]()
