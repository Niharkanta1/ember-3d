"""Makes the level of demo-tps, the Dry Dock (F3-164): the prefabs of its things, its map, its light and its texts.
Run it with any Python: python demos/demo-tps/make_dock.py

It writes over the level. The pieces come from demos/fps-common/make_pieces.py. The navmesh is baked by the editor afterwards:
gradlew :ember-editor:runChecks -Ppart=make-tps

x goes to the left when one looks along z, in metres. The yard is x 0..64, z 0..60, the hall behind it x 6..54, z 60..104, the
office in the hall's near corner, 4.2 m up; the sea is at x < -4 and the way out at x > 64.
"""
import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).parent
COMMON = HERE.parent / "fps-common"
sys.path.insert(0, str(COMMON))
from make_people_data import ASSETS, prefab, text  # noqa: E402

FIXED = {"fixed": True}


# ---- prefabs: whatever stands on the ground and has people walk round it ----

def solid(name, half, model=None, **more):
    """Stands still; people walk round it."""
    prefab(name, {"Transform": {}, "Model": {"asset": f"model.{model or name}", **FIXED},
                  "RigidBody": {"type": "STATIC", "shape": "BOX", "halfExtents": half, "offset": [0, half[1], 0]},
                  "MeshObstacle": {"shape": "BOX", "halfSize": [half[0] + .03, half[1], half[2] + .03], "offset": [0, half[1], 0]}, **more})


SOLIDS = {"container_red": [1.22, 1.3, 3.03], "container_blue": [1.22, 1.3, 3.03], "container_green": [1.22, 1.3, 3.03],
          "barrier": [1, .6, .2], "crate": [.62, .6, .62], "pallet": [.62, .6, .52], "reel": [.55, .75, .75], "pipes": [2.5, .62, .98],
          "machine": [1.5, .78, .48], "bench": [1.2, .95, .42], "shelf": [1.36, 1.2, .42], "desk": [.8, .6, .4], "switch": [.45, .6, .3],
          "van": [.97, 1.1, 2.55]}


def prefabs():
    for name, half in SOLIDS.items():
        solid(name, half)
    solid("drum", [.3, .44, .3], Hurtbox={}, Health={"max": 30, "invulnerableSeconds": 0}, Explosive={"explosion": "explosion.drum", "fuse": .12})
    prefab("container_open", {"Transform": {}, "Model": {"asset": "model.container_open", **FIXED},
                              "RigidBody": {"type": "STATIC", "shape": "MESH", "model": "model.container_open"}},
           [{"name": side, "position": [x, 1.3, .0], "components": {"MeshObstacle": {"shape": "BOX", "halfSize": [.09, 1.3, 4.1]}}}
            for side, x in (("left", 1.2), ("right", -1.2))])
    down = [0, 90, 0]
    prefab("lamp", {"Transform": {}, "Model": {"asset": "model.lamp"}}, [
        {"name": "light", "position": [0, -.05, 0], "rotation": down,
         "components": {"SpotLight": {"color": "#ffcb8c", "intensity": 150, "range": 16, "outerAngle": 58, "innerAngle": 30}}}])
    prefab("lamp_shadow", {"Transform": {}, "Model": {"asset": "model.lamp"}}, [
        {"name": "light", "position": [0, -.05, 0], "rotation": down, "components": {"SpotLight": {
            "color": "#ffcb8c", "intensity": 210, "range": 18, "outerAngle": 58, "innerAngle": 30, "castsShadows": True}}}])
    prefab("lamp_broken", {"Transform": {}, "Model": {"asset": "model.lamp"}}, [
        {"name": "light", "position": [0, -.05, 0], "rotation": down, "components": {
            "SpotLight": {"color": "#ffcb8c", "intensity": 150, "range": 16, "outerAngle": 58, "innerAngle": 30}, "Flicker": {"amount": .8, "speed": 14}}}])
    prefab("tube_lamp", {"Transform": {}, "Model": {"asset": "model.tube_lamp"}}, [
        {"name": "light", "position": [0, -.35, 0], "components": {"PointLight": {"color": "#d8e8ff", "intensity": 22, "range": 9}}}])
    solid("mast", [.35, 4, .35])
    data = json.loads((ASSETS / "prefabs/mast.json").read_text())
    prefab("mast", data["components"], [{"name": "light", "position": [0, 7.6, .3], "rotation": [0, 52, 0], "components": {"SpotLight": {
        "color": "#ffe0b0", "intensity": 95, "range": 32, "outerAngle": 46, "innerAngle": 22, "castsShadows": True}}}])
    prefab("alarm", {"Transform": {}, "Model": {"asset": "model.block", "material": "material.lamp_red"}}, [
        {"name": "light", "position": [0, 0, .3], "components": {"PointLight": {"color": "#ff3018", "intensity": 7, "range": 8}}}])
    prefab("door", {"Transform": {}, "Model": {"asset": "model.block", "material": "material.steel_yellow"},
                    "RigidBody": {"type": "KINEMATIC", "shape": "BOX", "halfExtents": [.5, .5, .5], "offset": [0, .5, 0]},
                    "MeshObstacle": {"shape": "BOX", "halfSize": [1.1, 1.3, .15], "offset": [0, 1.3, 0]}})
    prefab("gate", {"Transform": {}, "Model": {"asset": "model.gate"},
                    "RigidBody": {"type": "KINEMATIC", "shape": "BOX", "halfExtents": [4, 2.5, .15], "offset": [0, 2.5, 0]},
                    "MeshObstacle": {"shape": "BOX", "halfSize": [4, 2.5, .25], "offset": [0, 2.5, 0]}})


# ---- the map ----

things = []
counts = {}
taken = []


def number(v):
    return round(v, 3) + 0.0


def put(name, x, y, z, turn=0, **what):
    counts[name] = counts.get(name, 0) + 1
    known = name if counts[name] == 1 and what.pop("one", False) else f"{name}-{counts[name]}"
    what.pop("one", None)
    out = {"name": known, **what, "position": [number(x), number(y), number(z)]}
    if turn:
        out["rotation"] = [turn, 0, 0] if not isinstance(turn, (list, tuple)) else list(turn)
    things.append(out)
    return out


def thing(name, x, z, turn=0, y=0.0, **more):
    """A prefab on the ground; tells when it stands in another one."""
    if name in SOLIDS:
        hx, hy, hz = SOLIDS[name]
        quarter = round(turn / 90) % 2
        if quarter:
            hx, hz = hz, hx
        for other, ox, oy, oz, ax, ay, az in taken:
            if abs(x - ox) < hx + ax - .05 and abs(z - oz) < hz + az - .05 and y < oy + ay and oy < y + hy * 2 - .05:
                print(f"{name} at {x}, {z} stands in {other} at {ox}, {oz}")
        taken.append((name, x, y, z, hx, hy * 2, hz))
    return put(name, x, y, z, turn, prefab=f"prefab.{name}", **more)


def piece(name, x, y, z, turn=0, body=None, nav=None, material=None, scale=None, model=None, fixed=True):
    """A part of the building; what one walks on or runs against is in the navmesh."""
    words = {}
    if body:
        words["body"] = body
        words["nav"] = nav or "ignore"
    out = put(name, x, y, z, turn, model=f"model.{model or name}")
    if scale:
        out["scale"] = [number(v) for v in scale]
    out.update(words)
    out["set"] = {**({"Model.material": f"material.{material}"} if material else {}), **({"Model.fixed": True} if fixed else {})}
    return out


def slab(name, x0, x1, y0, y1, z0, z1, material, nav="walk", body="box"):
    return piece(name, (x0 + x1) / 2, y0, (z0 + z1) / 2, 0, body, nav, material, (x1 - x0, y1 - y0, z1 - z0), "block")


def stack(color, x, z, turn, high):
    for i in range(high):
        thing(f"container_{color if i % 2 == 0 else {'red': 'blue', 'blue': 'green', 'green': 'red'}[color]}", x + .04 * (i % 2), z, turn, i * 2.6)


def grounds():
    for i in range(4):   # in parts, so that what is out of sight is not drawn
        for k in range(4):
            slab("yard", -4 + i * 17, 13 + i * 17, -1, 0, -2 + k * 15.5, 13.5 + k * 15.5, "asphalt_wet")
    slab("road", 64, 100, -1, 0, 20, 44, "asphalt_wet")
    slab("quay", -5.2, -4, -4, .25, -40, 104, "quay", "block")
    for i in range(3):
        for k in range(3):
            slab("hall-floor", 6 + i * 16, 22 + i * 16, -1, 0, 60 + k * 14.667, 60 + (k + 1) * 14.667, "hall_floor")
    slab("waste", -4, 6, -1, -.01, 60, 104, "asphalt_wet", "ignore")
    slab("waste", 54, 100, -1, -.01, 44, 110, "asphalt_wet", "ignore")
    slab("waste", 64, 100, -1, -.01, -10, 20, "asphalt_wet", "ignore")
    slab("waste", -4, 100, -1, -.02, -40, -2, "asphalt_wet", "ignore")
    slab("sea", -700, -5.2, -4, -3, -500, 600, "sea", "ignore", None)
    for i, (x, w, h, z) in enumerate(((-560, 60, 26, 60), (-590, 90, 40, 150), (-540, 40, 18, -70), (-600, 120, 34, -190), (-570, 50, 60, 230), (-620, 260, 12, 10))):
        slab("far", x - 8, x + 8, -4, h, z - w / 2, z + w / 2, "far", "ignore", None)
    for z in range(2, 104, 9):
        piece("bollard", -4.6, .25, z, 0, "box")
    for x, z in ((-16, -26), (-4, 128)):
        piece("crane", x, 0, z, 270 if z < 0 else 250)
    slab("edge", -4.1, -3.9, 0, 1.2, -2, 60, "steel_yellow", "block").update(set={"Model.visible": False})
    for z in range(-1, 60, 2):
        piece("rail", -3.95, 0, z, 90)


def fences():
    for x in range(-2, 66, 4):
        piece("fence", x, 0, -.2, 0, "box", "block")
    for z in list(range(2, 26, 4)) + [40, 44, 48, 52, 56]:
        piece("fence", 64.2, 0, z, 270, "box", "block")
    slab("post", 63.9, 64.6, 0, 5.2, 25.6, 26.6, "concrete", "block")
    slab("post", 63.9, 64.6, 0, 5.2, 36.6, 38, "concrete", "block")
    for x in (-2, 2, 56, 60, 63):
        piece("fence", x, 0, 60, 180, "box", "block")
    for x in range(66, 94, 4):
        piece("fence", x, 0, 24, 0, "box", "block")
        piece("fence", x, 0, 40, 180, "box", "block")
    for z in (26, 30, 34, 38):
        piece("fence", 93, 0, z, 270, "box", "block")


def hall():
    def cell(kind, row, x, z, turn, nav="block"):
        piece(kind, x, row * 4, z, turn, "mesh" if kind == "doorway" else "box", ("walk" if kind == "doorway" else nav) if row == 0 else
              ("walk" if kind == "doorway" else "block") if row == 1 and x > 37 and z < 71 else "ignore")
    for row in range(3):
        for i in range(12):
            x = 8 + i * 4
            kind = "wall"
            if row == 0 and 14 <= x <= 22:   # the roller door, at the front only
                cell("wall", row, x, 104, 0)
                continue
            if row == 0 and x == 32 or row == 1 and x == 52:
                kind = "doorway"
            elif row == 1 and x >= 40 or row == 2 and i % 2:
                kind = "window"
            cell(kind, row, x, 60, 180)
            cell("window" if row == 2 or row == 1 and i % 3 == 1 else "wall", row, x, 104, 0)
        for i in range(11):
            z = 62 + i * 4
            cell("window" if row == 1 and i % 2 or row == 2 else "wall", row, 6, z, 270)
            cell("window" if row == 2 and i % 2 else "wall", row, 54, z, 90)
    for x in (13.8, 22.2):
        slab("jamb", x - .25, x + .25, 0, 4.1, 59.7, 60.3, "stripes", "block")
    slab("lintel", 13.6, 22.4, 3.9, 4.3, 59.6, 60.4, "steel_dark", "ignore")
    for i in range(3):
        slab("roof", 5.6 + i * 16.3, 21.9 + i * 16.3, 11.9, 12.2, 59.6, 104.4, "roof_dark", "ignore")
    for z in (64, 73, 82, 91, 100):
        for x in (18.5, 41.5):
            piece("truss", x, 9.6, z)
        for x in (7, 30, 53):
            if (x, z) != (53, 64):
                piece("column", x, 0, z, 90 if x > 40 else 270)
                slab("column-body", x - .25, x + .25, 0, 9, z - .25, z + .25, "steel_dark", "block").update(
                    set={"Model.visible": False})
    piece("hull", 19, 0, 84)
    slab("hull-body", 16, 22, 0, 9, 72, 90, "hull_dark", "block")["set"] = {"Model.visible": False}
    slab("hull-body", 17.5, 20.5, 0, 9, 90, 95.6, "hull_dark", "block")["set"] = {"Model.visible": False}
    lamps = 0
    for i in range(9):
        for k in range(7):
            x, z = 10 + i * 5, 63.5 + k * 6.2
            if x > 37 and z < 71 or 15 < x < 23 and 72 < z < 94:
                continue
            lamps += 1
            kind = "lamp_shadow" if (i, k) in ((1, 0), (4, 1), (5, 3), (7, 4), (0, 3), (4, 5), (7, 2), (2, 6)) else \
                "lamp_broken" if (i, k) in ((6, 5), (0, 5)) else "lamp"
            put(kind, x, 7.6, z, prefab=f"prefab.{kind}")
    for i, z in enumerate((74, 80, 86, 92)):   # beside the ship
        for x in (13.4, 24.6):
            lamps += 1
            put("tube_lamp", x, 4.6, z, 90, prefab="prefab.tube_lamp")
    # the office
    slab("office-floor", 38, 54, 4, 4.2, 60, 70, "office_floor")
    slab("landing", 37, 38, 4, 4.2, 62, 64, "deck")
    piece("stairs", 28.6, 0, 63, 90, "mesh", "walk")
    slab("office-ceiling", 37.9, 54, 7.9, 8.1, 60, 70.1, "office_wall", "ignore")
    for i in range(4):
        piece("window", 40 + i * 4, 4.2, 70, 0, "box", "block", scale=(1, .93, 1))
        lamps += 1
        put("tube_lamp", 40 + i * 4, 7.9, 65, 0, prefab="prefab.tube_lamp")
    piece("doorway", 38, 4.2, 63, 90, "mesh", "walk", scale=(1, .93, 1))
    slab("office-wall", 37.9, 38.1, 4.2, 7.9, 65, 70, "office_wall", "block")
    slab("office-wall", 37.9, 38.1, 4.2, 7.9, 60, 61, "office_wall", "block")
    slab("office-beam", 37.8, 38.1, 3.6, 4.2, 60, 70, "steel_dark", "ignore")
    slab("office-beam", 38, 54, 3.6, 4.0, 69.8, 70.1, "steel_dark", "ignore")
    for x in (38.2, 46, 53.6):
        slab("post", x - .15, x + .15, 0, 4, 69.7, 70, "steel_dark", "block")
    slab("store-wall", 46, 54, 0, 4, 65, 65.2, "office_wall", "block")
    for x, z in ((41, 64), (50, 67.5), (41, 68)):
        lamps += 1
        put("tube_lamp", x, 3.95, z, 0, prefab="prefab.tube_lamp")
    # the stairs into the yard
    slab("landing", 50, 54, 4, 4.2, 57.9, 60, "deck")
    piece("stairs", 41.6, 0, 58.9, 90, "mesh", "walk")
    piece("rail", 52, 4.2, 57.95, 0, "box", "block", scale=(2, 1, 1))
    piece("rail", 54, 4.2, 58.95, 90, "box", "block")
    for x in (50.3, 53.7):
        slab("post", x - .1, x + .1, 0, 4, 58, 58.2, "steel_dark", "block")
    put("office-door", 52, 4.2, 60, 0, prefab="prefab.door", properties={"lock": "switch.gate"}, one=True)["scale"] = [2.1, 2.55, .1]
    print(lamps, "lamps in the hall")


def yard():
    for color, x, z, turn, high in (
            ("red", 12, 13, 0, 2), ("blue", 12, 19.2, 0, 1), ("green", 21.5, 10, 90, 2), ("blue", 30, 16.5, 0, 2), ("red", 30, 8, 0, 1),
            ("green", 40.5, 11, 90, 1), ("red", 40.5, 13.6, 90, 2), ("blue", 53, 9, 0, 2), ("green", 53, 15.2, 0, 1), ("red", 59, 21, 90, 2),
            ("blue", 6, 30, 90, 1), ("green", 17, 28.5, 0, 2), ("red", 25, 34, 90, 1), ("blue", 36, 27, 0, 2), ("red", 36, 33.2, 0, 1),
            ("green", 50, 33, 0, 1), ("blue", 9, 44, 0, 2), ("red", 20, 43, 90, 1), ("green", 29, 47, 0, 2), ("blue", 40, 42.5, 90, 2),
            ("red", 58.5, 46, 0, 1), ("green", 58.5, 52.3, 0, 2)):
        stack(color, x, z, turn, high)
    for x, z, turn in ((25.5, 24.5, 90), (46.5, 23, 90), (49, 47, 0)):
        put("container_open", x, 0, z, turn, prefab="prefab.container_open")
    for x, z, turn in ((8, 23.6, 0), (20, 17, 90), (24.5, 14.5, 0), (35, 20.5, 0), (45, 17.5, 0), (46, 29, 90), (30, 29.5, 0), (12, 35, 0),
                       (22, 38.2, 0), (31, 39, 90), (43, 36.5, 0), (54.5, 39.5, 0), (14, 51.5, 0), (23, 52, 0), (34, 52.5, 0), (46, 54, 90), (56, 29, 90), (41, 48.5, 0)):
        thing("barrier", x, z, turn)
    for x, z, turn in ((15.6, 23, 12), (34.5, 13, 0), (47, 12.6, 20), (56.4, 34.6, 0), (21, 32, 0), (6, 38, 15), (34.4, 45.6, 0), (52.6, 52.2, 10), (17.6, 48, 0)):
        thing("crate", x, z, turn)
    thing("crate", 17.6, 48, 0, 1.2)
    thing("crate", 56.4, 34.6, 8, 1.2)
    for x, z, turn in ((26, 20, 0), (10, 27.2, 90), (42, 31, 0), (29, 42.5, 90), (53.6, 24.8, 0)):
        thing("pallet", x, z, turn)
    for x, z, turn in ((40, 19.4, 0), (14, 40, 0), (52, 57 - 1.2, 90)):
        thing("pipes", x, z, turn)
    for x, z, turn in ((18.4, 5, 0), (48, 40, 90), (4, 50, 0)):
        thing("reel", x, z, turn)
    for x, z in ((24, 28.6), (33.4, 36), (45.2, 32.6), (15.4, 45.4), (37.6, 47.4), (60.5, 30 - 5), (26.5, 50)):
        thing("drum", x, z)
    for x, z, turn in ((2, 12, 90), (3, 34, 60), (62, 13, 270), (62.4, 41, 260), (26, 57.4, 200), (33.6, 2, 0), (10, 57, 160), (47, 7, 300)):
        thing("mast", x, z, turn)
    thing("van", 47.5, 2.8, 90)
    thing("van", 84, 32, 90)


def hall_things():
    for x, z, turn in ((28.5, 76, 90), (28.5, 86, 90), (35.5, 78.5, 0), (35.5, 87, 0), (43, 82, 90), (43, 91.5, 90), (35.5, 95.5, 0), (49.5, 78, 0)):
        thing("machine", x, z, turn)
    for x, z, turn in ((48.5, 85, 0), (48.5, 95, 0), (39, 100.8, 180), (10.8, 88, 90), (30.6, 68.8, 90)):
        thing("shelf", x, z, turn)
    for x, z, turn in ((8, 67, 90), (52.6, 74.5, 270), (52.6, 90, 270), (26, 102.8, 180), (52.8, 62.6, 270)):
        thing("bench", x, z, turn)
    for x, z, turn in ((11, 71, 0), (12, 80, 10), (39, 74, 0), (32, 82.5, 0), (46.5, 73.5, 0), (24.6, 67.4, 0), (31, 91, 0), (45, 99, 0), (11, 97.5, 5), (22, 99.5, 0),
                       (41.5, 66.8, 0), (44.6, 62.5, 0)):
        thing("crate", x, z, turn)
    for x, z, turn in ((13.8, 66.8, 0), (25.2, 81, 90), (39.4, 86.6, 0), (15, 100, 0), (47.6, 89.6, 0), (25.3, 92, 90)):
        thing("pallet", x, z, turn)
    for x, z, turn in ((18.5, 68.5, 0), (33.6, 73.6, 0), (39, 96, 90), (11.6, 76.2, 0), (34, 68, 90)):
        thing("barrier", x, z, turn)
    for x, z in ((26.8, 71.5), (38, 91.6), (12.9, 92.4), (45.6, 80)):
        thing("drum", x, z)
    for x, z, turn in ((42, 67.8, 0), (46, 67.8, 0), (50.6, 67.8, 0), (41, 61.4, 180)):
        thing("desk", x, z, turn, 4.2)
    thing("shelf", 53.4, 66, 270, 4.2)
    for x, z, turn in ((43.2, 63.4, 90), (43.2, 65.9, 90), (48.6, 64.2, 90)):   # what one holds out behind
        thing("crate", x, z, turn, 4.2)
    thing("switch", 46.4, 61.3, 180, 4.2, one=True, properties={"switch": "switch.gate", "told": "told.switch"})


def play():
    def spawn(name, x, z, turn=180, y=.05, **more):
        put(name, x, y, z, turn, spawn=name, **({"properties": more} if more else {}))
    put("start", 6, .05, 4, 0, spawn="player", one=True)
    for kind, name, x, z, turn, squad, more in (
            ("guard", "yard-guard", 22.5, 21, 180, 1, {}), ("guard", "yard-guard", 34, 23.6, 200, 1, {}), ("scout", "yard-guard", 41, 38.6, 200, 1, {}),
            ("guard", "yard-guard", 14.6, 38, 180, 1, {}), ("guard", "yard-back", 26, 55, 180, 2, {}), ("guard", "yard-back", 44, 52, 200, 2, {}),
            ("guard", "hall-guard", 27, 70, 220, 3, {}), ("guard", "hall-guard", 38, 80.5, 220, 3, {}), ("scout", "hall-guard", 33, 98, 200, 3, {}),
            ("guard", "hall-guard", 12, 85.4, 180, 3, {}), ("heavy", "heavy", 27, 63.6, 250, 4, {})):
        put(name, x, .05, z, turn, prefab=f"prefab.{kind}", one=kind == "heavy", properties={"squad": squad, "zone": "yard" if z < 60 else "hall", **more})
    put("yard-round", 50, .05, 27, 90, prefab="prefab.guard", properties={"patrol": True, "zone": "yard"})
    for x, z in ((56, 25), (43.6, 27), (43, 8), (57.4, 13)):
        spawn("round", x, z)
    for wave, kind, x, z in ((1, "guard", 18, 66), (1, "guard", 16, 64), (1, "guard", 32, 66), (1, "scout", 20, 64), (2, "guard", 2.4, 56), (2, "guard", 2.4, 53),
                             (2, "guard", 32, 66), (2, "guard", 18, 66), (3, "heavy", 18, 65), (3, "guard", 15.6, 64), (3, "guard", 21, 64), (3, "scout", 32, 66)):
        spawn("wave", x, z, wave=wave, brings=f"prefab.{kind}")
    # where a saved game goes on
    spawn("saved-1", 18, 57.6, 0)
    spawn("saved-2", 46.4, 63, 180, 4.25)
    spawn("saved-3", 52, 35, 90)
    for x, z in ((43, 65), (50, 65)):
        spawn("cover", x, z, 0, 4.2)
    put("way-out", 64.25, 0, 32, 90, prefab="prefab.gate", one=True)
    put("goal", 80, 0, 32, 0, properties={"goal": "told.out"}, one=True)
    for x, z, turn in ((63.6, 27.2, 270), (63.6, 36.8, 270)):
        put("alarm", x, 5.2, z, turn, prefab="prefab.alarm")["scale"] = .16
    for i, (x, z, size) in enumerate(((7, 9, 4), (15, 24.5, 3), (23, 18, 3.5), (33, 21.5, 4), (27.6, 30, 3), (39, 23, 3.5), (47, 26, 3), (54, 20, 4), (44, 39.4, 3.5), (33, 49.6, 4),
                                    (24, 47, 3), (12, 48, 3), (18, 55.5, 5), (3, 20, 3.5), (3, 42, 4), (55, 32, 5), (38, 56, 4), (70, 32, 5), (18, 62.5, 3), (36.6, 5, 4), (24, 4, 3))):
        put("puddle", x, 0, z, (i * 67) % 360, properties={"puddle": size})
    for name, x, y, z, size in (("hall", 30, 6, 84, [48, 12, 27.6]), ("hall-front", 22, 6, 65.2, [32, 12, 10]), ("office", 46, 6.05, 65, [15.8, 3.7, 9.8]),
                                ("store", 46, 2, 65, [15.8, 4, 9.8])):
        put("probe-" + name, x, y, z, 0, one=True, set={"Transform.scale": [1, 1, 1], "ReflectionProbe.size": size, "ReflectionProbe.margin": 1,
                                                 **({"ReflectionProbe.intensity": .5} if "hall" in name else {})})


def flight():
    """The camera's way in the run "tour": x, y, z and where it looks."""
    for i, (x, y, z, ax, ay, az) in enumerate((
            (-3, 9, 2, 22, 2, 30), (8, 3, 8, 26, 2, 26), (22, 1.7, 23, 36, 1.5, 24), (40, 4, 24, 46, 1, 44), (44, 12, 34, 20, 0, 40), (24, 7, 40, 18, 2, 60),
            (18, 2, 54, 18, 3, 80), (17, 2.2, 63, 26, 3, 84), (26.5, 2, 76, 36, 2, 90), (34, 3, 92, 20, 5, 86), (46, 6, 97, 30, 2, 70), (44, 6.2, 80, 44, 5, 66), (41, 5.9, 66, 46, 5.6, 61),
            (49, 6, 64, 40, 3, 30), (52, 5.6, 57, 58, 2, 32), (58, 3, 38, 80, 1, 32))):
        put("flight", x, y, z, 0, spawn="flight", properties={"lookX": ax, "lookY": ay, "lookZ": az})


def look():
    text("environments/dock.env.json", {
        "version": 2, "sky": {"picture": "texture.late_sky"}, "sun": {"yaw": 118, "pitch": 11, "color": "#ffbe84", "intensity": 4.2},
        "shadows": {"distance": 110, "softness": 1}, "occlusion": {"radius": .6, "strength": 1}, "toneMap": "filmic", "grade": {"contrast": 1.08, "saturation": 1.15},
        "exposure": {"automatic": True, "min": -1.2, "max": 1.6}, "litFog": {"thickness": .012, "height": 7, "color": "#ffe6cc"},
        "post": [{"shader": "ember.glow"}, {"shader": "ember.vignette", "strength": .25}, {"shader": "ember.motion", "strength": .5}]})
    text("materials/sea.material.json", '{ "version": 1, "shader": "ember.surface",\n  "params": {"color": "tex.asphalt_color", "normal": "tex.concrete_normalgl", '
         '"tint": "#1c2a34", "triplanar": true, "metres": 9, "bump": 0.8, "rough": 0.12} }')
    text("nav/bake.json", '{ "meshes": [\n  { "level": "maps/dock.map.json", "settings": { "cellSize": 0.2, "cellHeight": 0.1, "agentHeight": 1.7, "agentClimb": 0.45, "tileSize": 16 } }\n] }')


def controls():
    actions = {"fire": ["MOUSE_LEFT", "PAD_R2"], "aim": ["MOUSE_RIGHT", "PAD_L2"], "cover": ["SPACE", "PAD_A"], "vault": ["V", "PAD_L3"], "crouch": ["C", "PAD_B"],
               "run": ["L_SHIFT", "PAD_L1"], "reload": ["R", "PAD_X"], "next": ["Q", "PAD_Y"], "grenade": ["G", "PAD_R1"], "shoulder": ["E", "PAD_R3"],
               "weapon1": ["1"], "weapon2": ["2"], "weapon3": ["3"], "pause": ["ESCAPE", "PAD_START"]}
    axes = {"move": {"left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"], "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"]},
            "look": {"left": ["LEFT", "PAD_RSTICK_LEFT"], "right": ["RIGHT", "PAD_RSTICK_RIGHT"], "up": ["UP", "PAD_RSTICK_UP"], "down": ["DOWN", "PAD_RSTICK_DOWN"]}}
    text("input-tps.json", {"version": 1, "contexts": {"gameplay": {"actions": actions, "axes": axes}, "ui": {
        "actions": {"ui_confirm": ["ENTER", "SPACE", "PAD_A"], "ui_back": ["ESCAPE", "PAD_B"]},
        "axes": {"ui_nav": {"left": ["LEFT", "A", "PAD_LEFT", "PAD_LSTICK_LEFT"], "right": ["RIGHT", "D", "PAD_RIGHT", "PAD_LSTICK_RIGHT"],
                            "up": ["UP", "W", "PAD_UP", "PAD_LSTICK_UP"], "down": ["DOWN", "S", "PAD_DOWN", "PAD_LSTICK_DOWN"]}}}}})


TEXTS = {
    "title": ("Dry Dock", "Trockendock"), "loading": ("Loading ...", "Lädt ..."),
    "goal.hall": ("Get to the hall across the yard", "Durch den Hof zur Halle"), "goal.switch": ("The switch for the gate is up in the office", "Der Schalter für das Tor ist oben im Büro"),
    "goal.hold": ("Hold out until the gate is open: {0} s", "Halte durch, bis das Tor offen ist: {0} s"), "goal.out": ("Out through the gate, to the van", "Hinaus durch das Tor, zum Wagen"),
    "told.switch": ("The gate is moving. They heard it.", "Das Tor bewegt sich. Das haben sie gehört."), "told.out": ("You are out", "Du bist draußen"),
    "told.saved": ("Saved", "Gespeichert"), "told.fallen": ("You fell", "Du bist gefallen"), "told.shield": ("The shield stops it. Get round, or throw something", "Der Schild hält das ab. Außen herum, oder wirf etwas"),
    "hint.cover": ("Space: take cover. Hold it to run to the next one", "Leertaste: in Deckung. Halten: zur nächsten laufen"), "hint.aim": ("Right button: lean out and aim", "Rechte Taste: hinauslehnen und zielen"),
    "hint.grenade": ("G: throw a grenade", "G: Granate werfen"),
    "weapon.rifle": ("Rifle", "Gewehr"), "weapon.pistol": ("Pistol", "Pistole"), "weapon.marksman": ("Marksman's rifle", "Präzisionsgewehr"), "hud.loading": ("reloading", "lädt nach"),
    "menu.paused": ("Paused", "Pause"), "menu.on": ("Go on", "Weiter"), "menu.saved": ("From the last saved point", "Ab dem letzten Speicherpunkt"), "menu.again": ("From the start", "Von vorn"),
    "menu.graphics": ("Graphics", "Grafik"), "menu.sound": ("Sound", "Ton"), "menu.language": ("Language: English", "Sprache: Deutsch"), "menu.quit": ("Leave the game", "Spiel verlassen"), "menu.back": ("Back", "Zurück"),
    "graphics.level": ("Level: {0}", "Stufe: {0}"), "graphics.LOW": ("low", "niedrig"), "graphics.MEDIUM": ("medium", "mittel"), "graphics.HIGH": ("high", "hoch"),
    "graphics.samples": ("Smooth edges: {0}", "Glatte Kanten: {0}"), "graphics.shadows": ("Shadows: {0}", "Schatten: {0}"), "graphics.occlusion": ("Dark corners: {0}", "Dunkle Ecken: {0}"),
    "graphics.motion": ("Motion blur: {0}", "Bewegungsunschärfe: {0}"), "graphics.exposure": ("Brightness", "Helligkeit"), "graphics.view": ("Field of view", "Blickfeld"),
    "value.off": ("off", "aus"), "value.on": ("on", "an"), "value.plain": ("simple", "einfach"), "value.fine": ("fine", "fein"),
    "sound.master": ("Everything", "Gesamt"), "sound.sfx": ("Effects", "Effekte"),
}


def texts():
    for i, code in enumerate(("en", "de")):
        lines = ",\n  ".join(f"{json.dumps(k)}: {json.dumps(v[i], ensure_ascii=False)}" for k, v in TEXTS.items())
        file = ASSETS / f"strings/{code}.json"
        file.parent.mkdir(exist_ok=True)
        file.write_text(f'{{ "version": 1, "language": "{code}", "strings": {{\n  {lines}\n}} }}\n', encoding="utf-8", newline="\n")


def main():
    prefabs()
    for part in (grounds, fences, hall, yard, hall_things, play, flight):
        part()
    lines = ",\n    ".join(json.dumps(t) for t in things)
    text("maps/dock.map.json", '{\n  "version": 5,\n  "environment": "env.dock",\n  "objects": [\n    ' + lines + "\n  ]\n}")
    print(len(things), "objects")
    look()
    controls()
    texts()
    subprocess.run([sys.executable, str(COMMON / "make_manifest.py")], check=True)


if __name__ == "__main__":
    main()
