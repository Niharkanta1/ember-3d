"""What the level scripts of demo-tps and demo-fps-hd share (F3-164, F3-165): the prefabs of the things that stand about,
and the functions that put objects into a map. Imported by make_dock.py and make_depot.py.
"""
import json

from make_people_data import ASSETS, prefab, text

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


def write_map(name, environment):
    lines = ",\n    ".join(json.dumps(t) for t in things)
    text(f"maps/{name}.map.json", '{\n  "version": 5,\n  "environment": "' + environment + '",\n  "objects": [\n    ' + lines + "\n  ]\n}")
    print(len(things), "objects")


def bake_settings():
    """One file says for all levels how the editor bakes their navmesh."""
    settings = {"cellSize": .2, "cellHeight": .1, "agentHeight": 1.7, "agentClimb": .5, "tileSize": 16}
    lines = ",\n".join("  " + json.dumps({"level": f"maps/{name}.map.json", "settings": settings}) for name in ("depot", "dock"))
    text("nav/bake.json", '{ "meshes": [\n' + lines + "\n] }")
