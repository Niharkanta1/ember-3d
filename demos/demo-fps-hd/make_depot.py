"""Makes the level of demo-fps-hd (F3-165): the Depot of demo-fps again, with the same places for everything that counts in a
fight, but with walls of brick and plaster, lamps with shadows and a range of 200 m.
Run it with any Python: python demos/demo-fps-hd/make_depot.py

It writes over the level. The pieces come from demos/fps-common/make_pieces.py. The navmesh is baked by the editor afterwards:
gradlew :ember-editor:runChecks -Ppart=make-fps-hd

As in demos/demo-fps/make_level.py the level is thought in cells of 2 m and storeys of 3 m, x to the left when one looks along z.
"""
import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).parent
COMMON = HERE.parent / "fps-common"
sys.path.insert(0, str(COMMON))
from level_parts import FIXED, bake_settings, piece, prefabs, put, slab, solid, thing, write_map  # noqa: E402
from make_people_data import ASSETS, prefab, text  # noqa: E402

CELL, STOREY = 2, 3
WIDE, DEEP = 22, 32
X0, X1, Z0, Z1 = 5, 19, 12, 25   # the hall's cells
OX, OZ = 12, 19                  # the office upstairs: from there to X1, Z1
STAIRS = (18, 24)
HALF = .12                       # half a wall's thickness


def people():
    """The rules are demo-fps's: the same numbers in its people, with other bodies."""
    old = json.loads((HERE.parent / "demo-fps/core/assets/prefabs/soldier.json").read_text())["components"]
    guard = json.loads((ASSETS / "prefabs/guard.json").read_text())
    parts = guard["components"]
    for name in ("Health", "Senses", "Recoil", "CoverUser"):
        parts[name] = old[name]
    parts["Weapon"] = {**old["Weapon"], "muzzleHeight": 1.42, "muzzleDistance": .45, "fireSound": "sfx.enemy-rifle"}
    parts["CharacterController"] = old["CharacterController"]
    prefab("depot-guard", parts, guard["children"])
    prefab("depot-player", {"Transform": {}, "CapsuleBody": {"radius": .3, "height": 1.78, "layer": 1, "mask": -17},
                            "CharacterController": {"speed": 4.6}, "Jump": {"height": 1.0}, "Crouch": {"height": 1.2, "speedShare": .5},
                            "Team": {"id": 1}, "Hurtbox": {}, "Health": {"max": 100, "invulnerableSeconds": 0}})
    prefab("target", {"Transform": {}, "Model": {"asset": "model.target", **FIXED}, "Hurtbox": {},
                      "Health": {"max": 1000000, "invulnerableSeconds": 0},
                      "HitParts": {"names": ["body", "head"], "from": [0, 1.4], "to": [1.4, 2], "factors": [1, 2]},
                      "RigidBody": {"type": "STATIC", "shape": "BOX", "halfExtents": [.3, .875, .05], "offset": [0, .875, 0]}})
    prefab("hall_lamp", {"Transform": {}, "Model": {"asset": "model.lamp"}}, [
        {"name": "light", "position": [0, -.05, 0], "rotation": [0, 90, 0], "components": {"SpotLight": {
            "color": "#ffd29a", "intensity": 95, "range": 13, "outerAngle": 62, "innerAngle": 34, "castsShadows": True}}}])


# ---- cells ----

def rectangles(cells):
    """As few rectangles as easily found that cover the cells."""
    left = set(cells)
    while left:
        x, z = min(left, key=lambda c: (c[1], c[0]))
        wide = 1
        while (x + wide, z) in left:
            wide += 1
        deep = 1
        while all((x + i, z + deep) in left for i in range(wide)):
            deep += 1
        left -= {(x + i, z + k) for i in range(wide) for k in range(deep)}
        yield x, z, x + wide, z + deep


def floor(name, cells, material, top=0.0, thick=1.0, nav="walk"):
    for x, z, x1, z1 in rectangles(cells):
        slab(name, x * CELL, x1 * CELL, top - thick, top, z * CELL, z1 * CELL, material, nav)


def box(name, along, x, z, a, b, y0, y1, material, nav, body="box", half=HALF):
    """A part of a wall that runs along x or z, from a to b, in metres."""
    if along == "x":
        slab(name, a, b, y0, y1, z - half, z + half, material, nav, body)
    else:
        slab(name, x - half, x + half, y0, y1, a, b, material, nav, body)


def walls(name, along, cells, windows=(), doors=(), storey=0, material="brick", nav="block"):
    """Cells beside each other in one row, with the openings of demo-fps: windows 1 m wide, doors 1.6 m."""
    low = storey * STOREY
    for fixed in sorted({c[1] if along == "x" else c[0] for c in cells}):
        row = sorted(c[0] if along == "x" else c[1] for c in cells if (c[1] if along == "x" else c[0]) == fixed)
        place = fixed * CELL
        start = None
        for at in row + [None]:
            here = None if at is None else (at, fixed) if along == "x" else (fixed, at)
            open_ = here in windows or here in doors
            if start is not None and (at is None or open_ or at != last + 1):
                box(name, along, place, place, start * CELL, (last + 1) * CELL, low, low + STOREY, material, nav)
                start = None
            if at is None:
                break
            if open_:
                a, b = at * CELL, (at + 1) * CELL
                side, bottom, top = (.5, .9, 2.1) if here in windows else (.2, 0, 2.3)
                box(name, along, place, place, a, a + side, low, low + STOREY, material, nav)
                box(name, along, place, place, b - side, b, low, low + STOREY, material, nav)
                box(name, along, place, place, a + side, b - side, low + top, low + STOREY, material, "ignore")
                if bottom:
                    box(name, along, place, place, a + side, b - side, low, low + bottom, material, nav)
                    box("sill", along, place, place, a + side - .06, b - side + .06, low + bottom - .05, low + bottom + .01, "concrete", "ignore", None, HALF + .06)
                    box("bar", along, place, place, a + side, b - side, low + 1.48, low + 1.52, "steel_dark", "ignore", None, .02)
                    box("bar", along, place, place, at * CELL + .98, at * CELL + 1.02, low + bottom, low + top, "steel_dark", "ignore", None, .02)
                else:
                    for x in (a + side, b - side):
                        box("frame", along, place, place, x - .05, x + .05, 0 + low, low + top, "steel_blue", "ignore", None, HALF + .04)
            elif start is None:
                start = at
            last = at


def ground():
    hall = [(x, z) for x in range(X0, X1 + 1) for z in range(Z0, Z1 + 1)]
    alley = [(x, z) for x in range(1, 4) for z in range(3, 30)]
    front = [(x, z) for x in range(1, 8) for z in range(1, 3)]
    paved = set(hall + alley + front)
    floor("hall-floor", hall, "hall_floor")
    floor("alley-floor", alley + front, "concrete")
    floor("yard", [(x, z) for x in range(WIDE) for z in range(DEEP) if (x, z) not in paved], "asphalt")
    # round everything, 3 m high
    for x0, x1, z0, z1 in ((0, 44, 1.4, 2), (42, 42.6, 2, 62), (1.4, 2, 2, 64), (8, 44, 62, 62.6), (8, 10, 60, 62), (8, 10, 24, 60), (40, 42, 24, 62)):
        slab("yard-wall", x0, x1, 0, STOREY, z0, z1, "brick", "block")
        slab("coping", x0 - .06, x1 + .06, STOREY, STOREY + .1, z0 - .06, z1 + .06, "concrete", "ignore", None)
    walls("alley-wall", "z", [(4, z) for z in range(4, Z0)])
    slab("coping", 7.8, 8.2, STOREY, STOREY + .1, 8, 24, "concrete", "ignore", None)


def hall():
    shell_x = [(x, z) for x in range(X0, X1 + 1) for z in (Z0, Z1 + 1)]
    shell_z = [(x, z) for x in (X0, X1 + 1) for z in range(Z0, Z1 + 1)]
    walls("hall-wall", "x", shell_x, windows=[(x, Z0) for x in (6, 10, 12, 14, 18)], doors=[(8, Z0), (16, Z0), (15, Z1 + 1)])
    walls("hall-wall", "z", shell_z)
    walls("hall-wall", "x", shell_x, [(x, Z0) for x in range(6, 19, 2)] + [(x, Z1 + 1) for x in (7, 9, 13, 17)], storey=1)
    walls("hall-wall", "z", shell_z, [(X0, z) for z in (14, 17, 20)] + [(X1 + 1, z) for z in (14, 17, 21)], storey=1)
    # the office upstairs
    open_ = {STAIRS, (STAIRS[0], STAIRS[1] - 1)}
    floor("office-floor", [(x, z) for x in range(OX, X1 + 1) for z in range(OZ, Z1 + 1) if (x, z) not in open_], "office_floor", STOREY, .2)
    walls("office-wall", "x", [(x, OZ) for x in range(OX, X1 + 1)], [(x, OZ) for x in (13, 14, 16, 17)], storey=1, material="office_wall")
    walls("office-wall", "z", [(x, z) for x in (OX, 15) for z in range(OZ, Z1 + 1)], [(OX, 21), (OX, 23)], [(15, 21)], 1, "office_wall")
    steps = 12
    for i in range(steps):   # up towards -z, over two cells
        z = (STAIRS[1] + 1) * CELL - (i + 1) * 4 / steps
        slab("step", 36.05, 37.95, max(0, (i - 1) * STOREY / steps), (i + 1) * STOREY / steps, z, z + 4 / steps, "steel_dark" if i % 2 else "deck")
    for x in (36.0, 38.0):
        slab("rail", x - .03, x + .03, 3.95, 4.0, 46, 50, "steel_yellow", "ignore", None)
        for z in (46.1, 48, 49.9):
            slab("rail", x - .02, x + .02, 3, 3.95, z - .02, z + .02, "steel_yellow", "ignore", None)
    # a roof with holes for the sky
    holes = {(x, z) for x in (7, 10, 13, 17) for z in (14, 15, 16)} | {(8, z) for z in (20, 21, 22)}
    floor("roof", [(x, z) for x in range(X0, X1 + 1) for z in range(Z0, Z1 + 1) if (x, z) not in holes], "roof_dark", 6.2, .2, "ignore")
    for z in range(26, 52, 4):   # beams under the roof and posts at the walls, to look at only
        slab("beam", 10, 40, 5.62, 5.9, z - .09, z + .09, "steel_dark", "ignore", None)
        slab("beam", 10, 40, 5.9, 6, z - .18, z + .18, "steel_dark", "ignore", None)
        for x in (10.25, 39.75):
            slab("post", x - .13, x + .13, 0, 5.62, z - .13, z + .13, "steel_dark", "ignore", None)
    for z in (38.2, 44.8, 51.5):
        slab("beam", 24, 40, 2.5, 2.8, z - .1, z + .1, "steel_dark", "ignore", None)


def lane():
    """Beyond the alley the range goes on to 200 m, over a wall to shoot across."""
    slab("parapet", 2, 8, 0, .95, 60, 60.4, "concrete", "block")
    slab("lane", 1, 9, -1, -.02, 60.4, 216, "gravel", "ignore")
    slab("waste", -60, 1, -1, -.05, -40, 230, "gravel", "ignore")
    slab("waste", 9, 110, -1, -.05, 62.6, 230, "gravel", "ignore")
    slab("waste", 42.6, 110, -1, -.05, -40, 62.6, "gravel", "ignore")
    slab("waste", 1, 42.6, -1, -.05, -40, 1.4, "gravel", "ignore")
    for i in range(16):
        for x in (.8, 9.2):
            slab("bank", x - .3, x + .3, 0, 2.4, 64 + i * 9.5, 73.4 + i * 9.5, "concrete", "ignore")
    slab("stop", .5, 9.5, 0, 5, 215, 216, "concrete", "ignore")
    slab("stop", 1.1, 8.9, 0, 3.4, 213.6, 215, "sack", "ignore")


def things():
    put("start", 11, .05, 5, 0, spawn="player", one=True)
    # from (5, 5) none hides another
    for far, aside in ((5, 1.8), (10, -2.2), (20, 2.2), (30, -2.3), (40, 2.3), (50, -2.4), (100, 2.5), (150, -1.6), (200, .6)):
        put(f"target-{far}", 5 + aside, 0, 5 + far, 180, prefab="prefab.target", one=True)
    single = [(17, 9), (25, 7.5), (34, 9.5), (20.5, 14.5), (30, 16), (38, 17, 20), (12.5, 18)]
    double = [(28.5, 11), (18, 12, 15), (35, 13.5), (24.5, 20), (12, 12.5)]
    single += [(15, 31), (24, 30, 10), (31, 32.5), (20.5, 36), (14.5, 42), (27, 42), (35.5, 36)]
    double += [(19, 30.5), (28, 36), (35, 29.5), (15, 36.5, 12), (21, 44)]
    for x, z, *turn in single + double:
        thing("crate", x, z, *turn)
    for x, z, *turn in double:
        thing("crate", x, z, (turn[0] if turn else 0) + 7, 1.2)
    for x, z in ((36, 41), (31.6, 41)):
        thing("crate", x, z, 0, 3)
    for x, z in ((22, 11.5), (33.5, 20), (16.5, 21), (24, 33.5), (18, 40.5)):
        thing("sandbags", x, z)
    for x, z in ((26.2, 15.2), (31, 9), (22.3, 38.5), (32, 44)):
        thing("drum", x, z)
    for i, (x, z) in enumerate(((16.5, 23), (25, 22.3), (36, 22.3))):
        put(f"yard-guard-{i + 1}", x, .05, z, 180, prefab="prefab.depot-guard", properties={"squad": 1}, one=True)
    for i, (x, z) in enumerate(((13, 46), (22.5, 49), (32, 48.5))):
        put(f"hall-guard-{i + 1}", x, .05, z, 180, prefab="prefab.depot-guard", properties={"squad": 2}, one=True)
    put("patrol", 38, .05, 11, 180, prefab="prefab.depot-guard", properties={"patrol": True}, one=True)
    for i, (x, z) in enumerate(((39, 5), (39, 14.5), (30.5, 13.5), (22, 17.5))):
        put(f"round-{i + 1}", x, 0, z, spawn="round", one=True)
    put("switch", 26, 3, 45, 90, prefab="prefab.switch", one=True,
        properties={"switch": "switch.depot", "told": "The gate behind the hall is open"})
    put("gate", 31, 0, 52, 0, prefab="prefab.door", properties={"lock": "switch.depot"}, one=True)["scale"] = [1.6, 2.3, .1]
    put("goal", 14, 0, 57, 0, properties={"goal": "You are out: the Depot is yours"}, one=True)


def light():
    for x, z in ((15, 30), (25, 30), (35, 30), (15, 40), (31, 35.5), (18, 48)):
        put("hall_lamp", x, 5.5, z, prefab="prefab.hall_lamp")
    for x, y, z in ((27, 5.7, 45), (35, 5.7, 42), (33, 2.6, 46), (27, 2.6, 41)):
        put("tube_lamp", x, y, z, prefab="prefab.tube_lamp")
    for x, z, turn in ((11, 3, 0), (41, 4, 300)):
        put("mast", x, 0, z, turn, prefab="prefab.mast")
    # beyond the walls, to look at
    for x, z, turn, name in ((47, 12, 0, "red"), (47, 19, 0, "blue"), (47, 26, 0, "green"), (18, 68, 90, "blue"), (25, 68, 90, "red"), (-3, 20, 0, "green"), (-3, 27, 0, "red")):
        for i in range(2):
            put(f"container_{name}", x, i * 2.6, z, turn, model=f"model.container_{name}")
    for i, (x, z, size) in enumerate(((15.5, 6, 3.5), (23, 13.5, 3), (31.5, 12, 3.5), (37, 7, 3), (14, 21.5, 3), (28, 22.5, 4), (39, 20, 2.5), (24, 57, 4), (15, 55, 3))):
        put("puddle", x, 0, z, (i * 67) % 360, properties={"puddle": size})
    for name, x, y, z, size in (("hall", 25, 3, 31, [29.7, 6, 13.7]), ("hall-back", 17, 3, 45, [13.7, 6, 13.7]), ("under", 32, 1.4, 45, [15.7, 2.8, 13.7]),
                                ("office-left", 35, 4.5, 45, [9.7, 3, 13.7]), ("office-right", 27, 4.5, 45, [5.7, 3, 13.7])):
        put("probe-" + name, x, y, z, 0, one=True, set={"Transform.scale": [1, 1, 1], "ReflectionProbe.size": size, "ReflectionProbe.margin": .6, "ReflectionProbe.intensity": .6})


def walk():
    """The camera's way in the run "tour" and for the pictures beside demo-fps's."""
    for x, y, z, ax, ay, az in ((11, 2.6, 4, 24, 1, 16), (24, 2, 9, 30, 1.2, 24), (33, 1.8, 26, 20, 1.5, 44), (34, 4.7, 40, 26, 4.2, 46), (5, 1.7, 5, 5, 1.2, 60)):
        put("view", x, y, z, 0, spawn="view", properties={"lookX": ax, "lookY": ay, "lookZ": az})


def look():
    text("environments/depot.env.json", {
        "version": 2, "sky": {"picture": "texture.day_sky"}, "sun": {"yaw": 38, "pitch": 46, "color": "#ffe9cc", "intensity": 7.5},
        "shadows": {"distance": 90, "softness": 1}, "occlusion": {"radius": .6, "strength": 1}, "toneMap": "filmic",
        "grade": {"contrast": 1.0, "saturation": 1.08}, "exposure": {"automatic": True, "min": 0.1, "max": 1.3},
        "post": [{"shader": "ember.glow"}, {"shader": "ember.vignette", "strength": .2}]})


def controls():
    """demo-fps's keys, without the fingers', and those of its menu."""
    old = json.loads((HERE.parent / "demo-fps/core/assets/input.json").read_text())["contexts"]["gameplay"]
    old["actions"]["inspect"] = ["T", "PAD_R3"]
    menu = json.loads((ASSETS / "input-tps.json").read_text())["contexts"]["ui"]
    text("input-fps-hd.json", {"version": 1, "contexts": {"gameplay": old, "ui": menu}})


def main():
    prefabs()
    solid("sandbags", [1.5, .53, .28])
    people()
    for part in (ground, hall, lane, things, light, walk):
        part()
    write_map("depot", "env.depot")
    look()
    controls()
    bake_settings()
    subprocess.run([sys.executable, str(COMMON / "make_manifest.py")], check=True)


if __name__ == "__main__":
    main()
