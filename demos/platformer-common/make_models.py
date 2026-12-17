"""Makes the platformer demos' own models (F3-070) into core/assets/models. Run: python make_models.py

Their origin is what a level designer places: the middle for blocks that are scaled, the ground for things that stand.
"""
import math
from pathlib import Path

from gltf_writer import GltfFile, box, cone, join, polygon, turn_z

MODELS = Path(__file__).parent / "core" / "assets" / "models"

WOOD, DARK_WOOD = (0.62, 0.43, 0.24), (0.42, 0.28, 0.15)
STONE, STEEL, YELLOW = (0.52, 0.52, 0.55), (0.36, 0.5, 0.66), (0.93, 0.7, 0.2)
RED, GREY, WHITE, GREEN = (0.82, 0.22, 0.18), (0.45, 0.46, 0.5), (0.92, 0.92, 0.9), (0.3, 0.75, 0.4)
GOLD = (0.98, 0.76, 0.2)


def unit_block(name, color):
    """A cube of one metre to be scaled, as for boards, walls and lifts."""
    file = GltfFile()
    file.node(name, file.mesh((box(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5), file.material(name, color))))
    file.write(MODELS / ("block-%s.gltf" % name))


def crate():
    file = GltfFile()
    boards, frame = file.material("boards", WOOD), file.material("frame", DARK_WOOD)
    e, w = 0.5, 0.1
    edges = []
    for a in (-e, e - w):
        for b in (-e, e - w):
            edges += [box(-e, a, b, e, a + w, b + w), box(a, -e, b, a + w, e, b + w), box(a, b, -e, a + w, b + w, e)]
    inner = e - 0.03
    file.node("crate", file.mesh((box(-inner, -inner, -inner, inner, inner, inner), boards), (join(*edges), frame)))
    file.write(MODELS / "crate.gltf")


def coin():
    """A disc of eight sides that stands upright, so that it shimmers when it turns around Y."""
    file = GltfFile()
    sides, radius, half = 10, 0.5, 0.07
    ring = [(radius * math.sin(2 * math.pi * i / sides), radius * math.cos(2 * math.pi * i / sides))
            for i in range(sides)]
    faces = [polygon([[x, y, half] for x, y in reversed(ring)]), polygon([[x, y, -half] for x, y in ring])]
    for i in range(sides):
        (ax, ay), (bx, by) = ring[i], ring[(i + 1) % sides]
        faces.append(polygon([[ax, ay, half], [ax, ay, -half], [bx, by, -half], [bx, by, half]]))
    file.node("coin", file.mesh((join(*faces), file.material("gold", GOLD, (0.35, 0.22, 0.03)))))
    file.write(MODELS / "coin.gltf")


def spikes():
    """A strip of 2 m along X."""
    file = GltfFile()
    cones = [cone(-0.75 + 0.5 * i, -0.75 + 0.5 * k, 0.0, 0.55, 0.2, 6) for i in range(4) for k in range(4)]
    file.node("spikes", file.mesh((join(*cones), file.material("steel", GREY)),
                                  (box(-1, 0, -1, 1, 0.08, 1), file.material("base", DARK_WOOD))))
    file.write(MODELS / "spikes.gltf")


def spring_pad():
    file = GltfFile()
    file.node("spring-pad", file.mesh(
        (box(-0.7, 0.0, -0.7, 0.7, 0.1, 0.7), file.material("base", GREY)),
        (cone(0, 0, 0.1, 0.24, 0.35, 10, 0.35), file.material("coil", WHITE)),
        (box(-0.65, 0.24, -0.65, 0.65, 0.34, 0.65), file.material("plate", RED))))
    file.write(MODELS / "spring-pad.gltf")


def checkpoint(name, color, glow):
    file = GltfFile()
    file.node("checkpoint", file.mesh(
        (cone(0, -1.2, 0.0, 0.2, 0.35, 8, 0.3), file.material("foot", STONE)),
        (cone(0, -1.2, 0.2, 2.3, 0.07, 6, 0.07), file.material("pole", DARK_WOOD)),
        (box(-0.2, 2.3, -1.4, 0.2, 2.75, -1.0), file.material("lamp", color, glow))))
    file.write(MODELS / ("%s.gltf" % name))


def goal_flag():
    file = GltfFile()
    file.node("flag", file.mesh(
        (cone(0, -1.0, 0.0, 0.3, 0.6, 8, 0.45), file.material("foot", STONE)),
        (cone(0, -1.0, 0.3, 4.6, 0.09, 8, 0.07), file.material("pole", WHITE)),
        (box(0.08, 3.2, -1.04, 1.8, 4.4, -0.96), file.material("cloth", RED))))
    file.write(MODELS / "goal-flag.gltf")


def wheel():
    """Four arms around the Z axis, each a node of its own, for the body word 'hulls'."""
    file = GltfFile()
    wood, hub = file.material("wood", WOOD), file.material("hub", DARK_WOOD)
    arm = file.mesh((box(0.1, -0.09, -1.2, 2.5, 0.09, 1.2), wood))
    for i in range(4):
        file.node("arm-%d" % (i + 1), arm, rotation=turn_z(90 * i))
    file.node("hub", file.mesh((box(-0.25, -0.25, -1.3, 0.25, 0.25, 1.3), hub)))
    file.write(MODELS / "wheel.gltf")


def crystal():
    file = GltfFile()
    up = cone(0, 0, 0, 0.75, 0.38, 6)
    down = ([v for i in range(0, len(up[0]), 3) for v in (up[0][i], -up[0][i + 1], -up[0][i + 2])],
            [v for i in range(0, len(up[1]), 3) for v in (up[1][i], -up[1][i + 1], -up[1][i + 2])])
    file.node("crystal", file.mesh((join(up, down), file.material("crystal", (0.35, 0.8, 1.0), (0.1, 0.45, 0.7)))))
    file.write(MODELS / "crystal.gltf")


def barrel():
    file = GltfFile()
    sides, rings = 10, ((-0.55, 0.34), (-0.2, 0.42), (0.2, 0.42), (0.55, 0.34))
    staves = []
    for (low, wide), (high, narrow) in zip(rings, rings[1:]):
        staves.append(cone(0, 0, low, high, wide, sides, narrow))
    floor = polygon([[0.34 * math.sin(-2 * math.pi * i / sides), -0.55, 0.34 * math.cos(2 * math.pi * i / sides)]
                     for i in range(sides)])
    hoops = [cone(0, 0, y - 0.04, y + 0.04, 0.44, sides, 0.44) for y in (-0.2, 0.2)]
    file.node("barrel", file.mesh((join(*staves, floor), file.material("wood", WOOD)),
                                  (join(*hoops), file.material("hoop", GREY))))
    file.write(MODELS / "barrel.gltf")


def ball():
    """A sphere of 12 slices in two colours."""
    file = GltfFile()
    radius, slices, stacks = 0.6, 12, 8

    def point(i, k):
        around, down = 2 * math.pi * i / slices, math.pi * k / stacks
        return [radius * math.sin(down) * math.sin(around), radius * math.cos(down),
                radius * math.sin(down) * math.cos(around)]
    halves = ([], [])
    for i in range(slices):
        for k in range(stacks):
            corners = [point(i, k), point(i, k + 1), point(i + 1, k + 1), point(i + 1, k)]
            if k == 0:
                corners = corners[:3]
            elif k == stacks - 1:
                corners = [corners[0], corners[1], corners[3]]
            halves[i // 2 % 2].append(polygon(corners))
    file.node("ball", file.mesh((join(*halves[0]), file.material("red", RED)),
                                (join(*halves[1]), file.material("white", WHITE))))
    file.write(MODELS / "ball.gltf")


def forward(shape):
    """Lays a hanging shape along +Z, the way lights shine."""
    def lay(values):
        return [v for i in range(0, len(values), 3) for v in (values[i], values[i + 2], -values[i + 1])]
    positions, normals = shape
    return lay(positions), lay(normals)


def lamp():
    """Hangs from its origin along +Z; turned down by a pitch of 90 degrees, as its light."""
    file = GltfFile()
    file.node("lamp", file.mesh(
        (forward(box(-0.03, -0.8, -0.03, 0.03, 0, 0.03)), file.material("rope", DARK_WOOD)),
        (forward(cone(0, 0, -1.1, -0.8, 0.4, 8, 0.1)), file.material("shade", STEEL)),
        (forward(box(-0.12, -1.16, -0.12, 0.12, -1.04, 0.12)),
         file.material("bulb", (1.0, 0.9, 0.6), (1.0, 0.8, 0.4)))))
    file.write(MODELS / "lamp.gltf")


if __name__ == "__main__":
    MODELS.mkdir(parents=True, exist_ok=True)
    for block, block_color in (("wood", WOOD), ("stone", STONE), ("steel", STEEL), ("lift", YELLOW)):
        unit_block(block, block_color)
    crate()
    coin()
    crystal()
    barrel()
    ball()
    spikes()
    spring_pad()
    checkpoint("checkpoint", GREY, None)
    checkpoint("checkpoint-lit", GREEN, (0.15, 0.7, 0.25))
    goal_flag()
    wheel()
    lamp()
