"""Makes the assets of the heights prototype (F3-075, I3-820). Run:

python make_area.py models   the blocks, markers and the shot, core/assets/models
python make_area.py sounds   the shot and the hit, core/assets/sounds
python make_area.py map      the first version of core/assets/maps/heights.map.json; what was changed in the map
                             editor since then is lost

The area is 40 x 40 m, from -20 to 20 along X and Z, with its floor at y = 0. The player starts in the south (-Z).
The pit is a lower floor 7 m wide and 4 m down, with a ramp up at its east end.
It uses the glTF writer of the platformer demos, which stays where it is.
"""
import json
import math
import random
import struct
import sys
import wave
from pathlib import Path

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE.parent / "platformer-common"))
from gltf_writer import GltfFile, box, join, polygon  # noqa: E402  (the path is set just above)

ASSETS = HERE / "core" / "assets"
MODELS, SOUNDS, MAP = ASSETS / "models", ASSETS / "sounds", ASSETS / "maps" / "heights.map.json"

GRASS, STONE, DARK_STONE = (0.42, 0.62, 0.32), (0.58, 0.58, 0.6), (0.42, 0.42, 0.46)
WOOD, STEEL, WALL = (0.66, 0.47, 0.27), (0.4, 0.54, 0.68), (0.36, 0.38, 0.42)
EDGE, MARKER, AIM, SHOT = (0.97, 0.93, 0.72), (0.98, 0.84, 0.25), (1.0, 0.35, 0.25), (1.0, 0.85, 0.3)

HALF = 20
TERRACE_TOP, LEDGE_TOP, STEP_TOP, LOOKOUT_TOP, PIT_FLOOR = 2.0, 3.5, 1.0, 2.0, -4.0
PIT_SOUTH, PIT_NORTH = 4.5, 11.5   # the pit runs along X between these, metres along Z
RAMP_THICKNESS, EDGE_WIDTH, EDGE_THICKNESS = 0.4, 0.16, 0.04


# ---- models ----

def unit_block(name, color):
    """A cube of one metre, to be scaled in the map."""
    file = GltfFile()
    file.node(name, file.mesh((box(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5), file.material(name, color))))
    file.write(MODELS / ("block-%s.gltf" % name))


def flat_ring(inner, outer, sides=24, y=0.0):
    parts = []
    for i in range(sides):
        a, b = 2 * math.pi * i / sides, 2 * math.pi * (i + 1) / sides
        parts.append(polygon([[inner * math.sin(a), y, inner * math.cos(a)], [outer * math.sin(a), y, outer * math.cos(a)],
                              [outer * math.sin(b), y, outer * math.cos(b)], [inner * math.sin(b), y, inner * math.cos(b)]]))
    return join(*parts)


def glowing(name, shape, color):
    file = GltfFile()
    file.node(name, file.mesh((shape, file.material(name, color, emissive=color))))
    file.write(MODELS / (name + ".gltf"))


def models():
    MODELS.mkdir(parents=True, exist_ok=True)
    for name, color in (("grass", GRASS), ("stone", STONE), ("dark-stone", DARK_STONE), ("wood", WOOD),
                        ("steel", STEEL), ("wall", WALL)):
        unit_block(name, color)
    # A strip along the top edge of a step, scaled in the map; light, so it reads from above.
    glowing("ledge-edge", box(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5), EDGE)
    # Where a jump lands: a flat ring, its origin on the ground.
    glowing("landing-ring", flat_ring(0.38, 0.52), MARKER)
    # Where the pointer aims: a flat cross with a ring.
    arm, width = 0.35, 0.05
    glowing("aim-cross", join(box(-arm, 0, -width, arm, 0.02, width), box(-width, 0, -arm, width, 0.02, arm),
                              flat_ring(0.22, 0.27, 16, 0.01)), AIM)
    # Where a stick aims: one metre along +Z from the gun, scaled along Z to the length wanted.
    glowing("aim-line", box(-0.03, -0.03, 0, 0.03, 0.03, 1), AIM)
    glowing("shot", box(-0.07, -0.07, -0.16, 0.07, 0.07, 0.16), SHOT)


# ---- sounds ----

RATE = 22050


def tone(seconds, start_hertz, end_hertz, decay, noise=0.0):
    """A tone that slides from one pitch to another and fades; noise from 0 to 1 is mixed in."""
    samples, phase, low = [], 0.0, 0.0
    count = int(RATE * seconds)
    for i in range(count):
        hertz = start_hertz + (end_hertz - start_hertz) * i / count
        phase += 2 * math.pi * hertz / RATE
        low += (random.uniform(-1, 1) - low) * 0.3
        fade = math.exp(-i / RATE * decay) * min(1.0, (count - i) / 200)
        samples.append((math.sin(phase) * (1 - noise) + low * noise) * fade)
    return samples


def write_sound(name, samples, volume):
    peak = max(abs(s) for s in samples)
    with wave.open(str(SOUNDS / (name + ".wav")), "wb") as file:
        file.setnchannels(1)
        file.setsampwidth(2)
        file.setframerate(RATE)
        file.writeframes(b"".join(struct.pack("<h", int(s / peak * 0.8 * volume * 32767)) for s in samples))


def sounds():
    random.seed(75)
    SOUNDS.mkdir(parents=True, exist_ok=True)
    write_sound("shot", tone(0.09, 900, 300, 35, noise=0.35), 0.35)
    write_sound("hit", tone(0.16, 220, 90, 22, noise=0.5), 0.7)


# ---- the map ----

class Area:
    def __init__(self):
        self.objects = []

    def block(self, name, kind, x0, x1, y0, y1, z0, z1):
        """A box from corner to corner, with a box body."""
        self.objects.append({"name": name, "model": "model.block-" + kind, "body": "box",
                             "scale": [x1 - x0, y1 - y0, z1 - z0],
                             "position": [round((x0 + x1) / 2, 3), round((y0 + y1) / 2, 3), round((z0 + z1) / 2, 3)]})

    def ramp(self, name, kind, start, end, across, along_x):
        """A slab whose top runs from start (x or z, y) to end, both on its middle line; across is (where, width)."""
        (a0, y0), (a1, y1) = start, end
        run, rise = a1 - a0, y1 - y0
        length, angle = math.hypot(run, rise), math.degrees(math.atan2(rise, run))
        mid_a, mid_y, c, s = (a0 + a1) / 2, (y0 + y1) / 2, math.cos(math.atan2(rise, run)), math.sin(math.atan2(rise, run))
        centre_a, centre_y = mid_a + s * RAMP_THICKNESS / 2, mid_y - c * RAMP_THICKNESS / 2
        where, width = across
        if along_x:
            self.objects.append({"name": name, "model": "model.block-" + kind, "body": "box",
                                 "rotation": [0, 0, round(angle, 3)], "scale": [round(length, 3), RAMP_THICKNESS, width],
                                 "position": [round(centre_a, 3), round(centre_y, 3), where]})
        else:
            self.objects.append({"name": name, "model": "model.block-" + kind, "body": "box",
                                 "rotation": [0, round(-angle, 3), 0], "scale": [width, RAMP_THICKNESS, round(length, 3)],
                                 "position": [where, round(centre_y, 3), round(centre_a, 3)]})

    def edge(self, name, x0, x1, z0, z1, top, drop):
        """A light strip lying on a step's top edge; the edge runs from (x0, z0) to (x1, z1)."""
        self.objects.append({"name": name, "model": "model.ledge-edge",
                             "scale": [max(x1 - x0, EDGE_WIDTH), EDGE_THICKNESS, max(z1 - z0, EDGE_WIDTH)],
                             "set": {"LedgeEdge.drop": drop},
                             "position": [round((x0 + x1) / 2, 3), round(top + EDGE_THICKNESS / 2, 3),
                                          round((z0 + z1) / 2, 3)]})

    def box_edges(self, name, x0, x1, z0, z1, top, drop, sides="nesw"):
        w = EDGE_WIDTH / 2
        if "s" in sides:
            self.edge(name + "-south", x0, x1, z0 + w, z0 + w, top, drop)
        if "n" in sides:
            self.edge(name + "-north", x0, x1, z1 - w, z1 - w, top, drop)
        if "w" in sides:
            self.edge(name + "-west", x0 + w, x0 + w, z0, z1, top, drop)
        if "e" in sides:
            self.edge(name + "-east", x1 - w, x1 - w, z0, z1, top, drop)

    def target(self, name, x, y, z, yaw=180):
        self.objects.append({"name": name, "prefab": "prefab.target", "rotation": [yaw, 0, 0], "position": [x, y, z]})


def area_map():
    a = Area()
    a.objects.append({"name": "player-start", "spawn": "player", "position": [0, 0.05, -16]})
    # The floor, around a pit 7 m wide and 4 m deep in the west: wide enough that the camera sees its floor over
    # the south lip. The pit is a lower floor; a ramp of 22 degrees leads up from it at its east end.
    a.block("floor-south", "grass", -HALF, HALF, -1, 0, -HALF, PIT_SOUTH)
    a.block("floor-pit-east", "grass", 0, HALF, -1, 0, PIT_SOUTH, PIT_NORTH)
    a.block("floor-north", "grass", -HALF, HALF, -1, 0, PIT_NORTH, HALF)
    a.block("pit-floor", "dark-stone", -HALF, 0, PIT_FLOOR - 1, PIT_FLOOR, PIT_SOUTH, PIT_NORTH)
    a.ramp("pit-ramp", "wood", (-10, PIT_FLOOR), (0, 0), ((PIT_SOUTH + PIT_NORTH) / 2, PIT_NORTH - PIT_SOUTH),
           along_x=True)
    a.box_edges("pit-edge", -HALF, -10, PIT_NORTH, HALF, 0, 4, "s")
    a.box_edges("pit-edge", -HALF, -10, -HALF, PIT_SOUTH, 0, 4, "n")
    # Walls around the area.
    a.block("wall-south", "wall", -HALF - 1, HALF + 1, -1, 3, -HALF - 1, -HALF)
    a.block("wall-north", "wall", -HALF - 1, HALF + 1, -1, 3, HALF, HALF + 1)
    a.block("wall-west", "wall", -HALF - 1, -HALF, PIT_FLOOR - 1, 3, -HALF, HALF)
    a.block("wall-east", "wall", HALF, HALF + 1, -1, 3, -HALF, HALF)
    # The terrace, 2 m high, with a ramp from the south and one from the west.
    a.block("terrace", "stone", 4, 18, 0, TERRACE_TOP, 4, 18)
    a.box_edges("terrace-edge", 4, 18, 4, 18, TERRACE_TOP, TERRACE_TOP)
    a.ramp("ramp-south", "wood", (-2, 0), (4, TERRACE_TOP), (9.5, 3), along_x=False)
    a.ramp("ramp-west", "wood", (-2, 0), (4, TERRACE_TOP), (13.5, 3), along_x=True)
    # The ledge, 3.5 m high, reached only by a jump from the crate beside it.
    a.block("ledge", "dark-stone", -16, -10, 0, LEDGE_TOP, -16, -10)
    a.box_edges("ledge-edge", -16, -10, -16, -10, LEDGE_TOP, LEDGE_TOP)
    a.block("crate-step", "wood", -9.6, -7.8, 0, 1.8, -14, -12.2)
    a.box_edges("crate-step-edge", -9.6, -7.8, -14, -12.2, 1.8, 1.8)
    # A step 1 m high in the south-east.
    a.block("step", "steel", 12, 18, 0, STEP_TOP, -16, -6)
    a.box_edges("step-edge", 12, 18, -16, -6, STEP_TOP, STEP_TOP)
    # A slope of 25 degrees up to a lookout 2 m high.
    run = LOOKOUT_TOP / math.tan(math.radians(25))
    a.block("lookout", "stone", 0.3, 4, 0, LOOKOUT_TOP, -7, -1)
    a.box_edges("lookout-edge", 0.3, 4, -7, -1, LOOKOUT_TOP, LOOKOUT_TOP, "nse")
    a.ramp("slope", "grass", (0.3 - run, 0), (0.3, LOOKOUT_TOP), (-4, 6), along_x=True)
    # Targets on every height.
    a.target("target-floor-1", -4, 0, -10)
    a.target("target-floor-2", -12, 0, 15)
    a.target("target-terrace-1", 9, TERRACE_TOP, 10)
    a.target("target-terrace-2", 15, TERRACE_TOP, 15)
    a.target("target-ledge", -13, LEDGE_TOP, -13)
    a.target("target-step", 15, STEP_TOP, -11)
    a.target("target-lookout", 2.5, LOOKOUT_TOP, -4)
    a.target("target-pit", -14, PIT_FLOOR, 8)
    MAP.parent.mkdir(parents=True, exist_ok=True)
    with MAP.open("w", newline="\n") as out:
        out.write('{"version": 1, "environment": "env.heights", "objects": [\n')
        out.write(",\n".join(json.dumps(o) for o in a.objects))
        out.write("\n]}\n")
    print(MAP.name, len(a.objects), "objects")


if __name__ == "__main__":
    jobs = {"models": models, "sounds": sounds, "map": area_map}
    for job in sys.argv[1:] or jobs:
        jobs[job]()
