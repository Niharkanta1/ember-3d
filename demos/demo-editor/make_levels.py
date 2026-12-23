"""Makes what the editor demo's levels stand on (F3-117): boxes in place of a pack's models, prefabs, the house's tiles,
the valley's ground. Run it in this folder: python make_levels.py

It writes over the levels. What the editor made of them afterwards (the crypt's map, the valley's lake and forest, the
navmeshes, the files' final form) comes from:  gradlew :ember-editor:runChecks -Ppart=make-levels
Then, with EMBER_WRITE_LEVELS=1 set, gradlew :ember-devtools:test --tests *DemoLevelFilesTest writes each file as the
editor saves it; without the variable the same test checks that they are so.
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "demo-tiles"))
import make_hills  # noqa: E402
import make_tiles  # noqa: E402

ASSETS = os.path.join(HERE, "core", "assets")
make_hills.ASSETS = ASSETS
make_tiles.ASSETS = ASSETS
text, model = make_tiles.text, make_tiles.model
WOOD, STONE, DARK, GOLD = make_tiles.WOOD, make_tiles.STONE, make_tiles.DARK, make_tiles.GOLD
IRON, WHITE = (.25, .27, .32), (1.0, 1.0, 1.0)


def pieces():
    model("lamp", [((-.05, 0, -.05), (.05, 1.7, .05), IRON), ((-.18, 0, -.18), (.18, .08, .18), IRON),
                   ((-.16, 1.7, -.16), (.16, 1.75, .16), IRON), ((-.16, 2.08, -.16), (.16, 2.14, .16), IRON)])
    model("bulb", [((-.11, 1.76, -.11), (.11, 2.07, .11), WHITE)])
    model("lever", [((-.3, 0, -.25), (.3, .7, .25), STONE), ((-.05, .7, -.05), (.05, 1.25, .05), WOOD),
                    ((-.1, 1.25, -.1), (.1, 1.45, .1), GOLD)])
    model("screen", [((-1.3, 0, -.06), (1.3, 1.55, .04), IRON)])
    model("panel", [((-1.2, .1, .04), (1.2, 1.45, .06), WHITE)])
    model("beacon", [((-.45, 0, -.45), (.45, 2.6, .45), WHITE)])
    model("logs", [((-.5, 0, -.1), (.5, .16, .1), WOOD), ((-.1, .1, -.5), (.1, .26, .5), WOOD)])


def prefab(name, components, children=()):
    out = {"version": 1, "components": components}
    if children:
        out["children"] = list(children)
    text("prefabs/%s.json" % name, json.dumps(out, indent=1) + "\n")


def tiled(name):
    return {"asset": "model." + name, "material": "material.tiles"}


def prefabs():
    prefab("lamp", {"Transform": {}, "Model": tiled("lamp")}, [
        {"name": "bulb", "components": {"Model": {"asset": "model.bulb", "material": "material.lamp"}}},
        {"name": "light", "position": [0, 1.9, 0], "components": {
            "PointLight": {"color": "#ffc27a", "intensity": 9, "range": 7}, "Flicker": {"amount": 0.2}}}])
    for name, half in (("barrel", [.32, .45, .32]), ("chest", [.5, .35, .35])):   # the navmesh goes round them
        body = {"type": "STATIC", "shape": "BOX", "halfExtents": half, "offset": [0, half[1], 0]}
        wide = [half[0] + .08, half[1], half[2] + .08]
        prefab(name, {"Transform": {}, "Model": tiled(name), "RigidBody": body,
                      "MeshObstacle": {"shape": "BOX", "halfSize": wide, "offset": [0, half[1], 0]}})
    prefab("lever", {"Transform": {}, "Model": tiled("lever")})
    prefab("beacon", {"Transform": {}, "Model": {"asset": "model.beacon", "material": "material.beacon"}}, [
        {"name": "chest", "components": {"Model": tiled("chest")}}])
    prefab("fire", {"Transform": {}, "Model": tiled("logs"), "EffectSource": {"effect": "effect.campfire"}})
    guard = json.load(open(os.path.join(HERE, "..", "demo-tiles", "core", "assets", "prefabs", "guard.json")))
    guard["components"]["CapsuleBody"]["layer"] = 2
    guard["components"]["Trail"] = {"style": "trail.guard", "offset": [0, 1.2, -0.25]}
    text("prefabs/guard.json", json.dumps(guard, indent=1) + "\n")
    text("trails/guard.trail.json", '{ "version": 1, "seconds": 0.8, "pointEvery": 0.15,\n'
         '  "width": { "curve": [[0, 0.3], [1, 0.05]] },\n'
         '  "color": { "gradient": [[0, "#ff6a4aa0"], [1, "#ff302000"]] } }\n')
    text("materials/lamp.material.json", '{ "version": 1, "shader": "ember.emissive",\n'
         '  "params": { "emission": "#ffd08a", "emissionStrength": 2.2, "toon": 1 } }\n')
    text("materials/beacon.material.json", '{ "version": 1, "shader": "shader.graph-hologram", "blend": "alpha",\n'
         '  "depthWrite": false, "queue": 2 }\n')


def environment(name, **parts):
    text("environments/%s.env.json" % name, json.dumps({"version": 2, **parts}, indent=1) + "\n")


def environments():
    day = {"sky": {"top": "#4388d4", "horizon": "#dcebf2", "ground": "#93ab80"},
           "sun": {"yaw": 35, "pitch": 50, "color": "#fff0d2", "intensity": 2.6},
           "ambient": {"sky": "#c4daf2", "ground": "#8f9a70", "intensity": 0.6}}
    dusk = {"sky": {"top": "#2c3a6e", "horizon": "#f0a06a", "ground": "#4a4a50"},
            "sun": {"yaw": -60, "pitch": 14, "color": "#ff9a5a", "intensity": 1.9},
            "ambient": {"sky": "#7a84b8", "ground": "#4a4450", "intensity": 0.5}}
    bloom = {"shader": "ember.glow", "threshold": 0.8}
    environment("house", **dusk, fog={"color": "sky", "start": 35, "end": 95}, post=[bloom])
    environment("crypt", sky={"top": "#0c1018", "horizon": "#1a2230", "ground": "#0a0c12"},
                sun={"yaw": 30, "pitch": 62, "color": "#8fa6d8", "intensity": 0.7},
                ambient={"sky": "#5a6a90", "ground": "#302c38", "intensity": 0.55},
                fog={"color": "#141a24", "start": 16, "end": 48},
                post=[bloom, {"shader": "ember.vignette", "strength": 0.5, "from": "HIGH"}])
    environment("valley-day", **day, fog={"color": "sky", "start": 90, "end": 320}, post=[bloom])
    environment("valley-evening", **dusk, fog={"color": "sky", "start": 50, "end": 240}, post=[bloom])


def thing(name, x, y, z, turn=0, **what):
    return {"name": name, **what, "position": [x, y, z], "rotation": [turn, 0, 0], "scale": 1}


def level(name, env, objects, rest):
    lines = ",\n    ".join(json.dumps(each) for each in objects)
    text("maps/%s.map.json" % name, '{\n  "version": 5,\n  "environment": "%s",\n  "objects": [\n    ' % env + lines
         + "\n  ],\n  " + rest + "\n}\n")


def house():
    """20 x 20 cells of ground; the house on the cells 6..13 x 7..12, a storey above and one below."""
    size, x0, x1, z0, z1 = 20, 6, 13, 7, 12

    def inside(x, z):
        return x0 <= x <= x1 and z0 <= z <= z1

    def storey(number, cell, wall_between):
        cells = ["".join(cell(x, z) for x in range(size)) for z in range(size)]
        across = ["".join("w" if x0 <= x <= x1 and z in (z0, z1 + 1) else "." for x in range(size))
                  for z in range(size)]
        along = ["".join("w" if z0 <= z <= z1 and (x in (x0, x1 + 1) or x == wall_between) else "."
                         for x in range(size)) for z in range(size)]
        return {"storey": number, "x": 0, "z": 0, "cells": cells, "walls-x": across, "walls-z": along}

    windows = [{"x": x, "z": z, "wall": "x", "piece": "window"} for x, z in ((8, 7), (11, 7), (12, 13))]
    inner = {"x": 10, "z": 8, "wall": "z", "piece": "door"}
    ground = storey(0, lambda x, z: ("s" if (x, z) == (12, 11) else "." if (x, z) in ((7, 10), (7, 11)) else "f")
                    if inside(x, z) else "g", 10)
    ground["fixed"] = windows + [{"x": 8, "z": 13, "wall": "x", "piece": "door"}, inner]
    above = storey(1, lambda x, z: "f" if inside(x, z) and (x, z) not in ((12, 10), (12, 11)) else ".", 10)
    above["fixed"] = windows + [{"x": 7, "z": 13, "wall": "x", "piece": "window"}, inner]
    below = storey(-1, lambda x, z: ("s" if (x, z) == (7, 11) else "f") if inside(x, z) else ".", 10)
    below["fixed"] = [inner]
    make_tiles.tilemap("house", [ground, above, below])
    level("house", "env.house", [
        thing("start", 17, 0.05, 32, 180, spawn="player"),
        thing("guard-hall", 17, 0.05, 17, prefab="prefab.guard"),
        thing("guard-cellar", 15, -2.95, 16, prefab="prefab.guard"),
        thing("round-hall", 18, 0, 19, spawn="round"),
        thing("round-stairs", 23, 3, 17, spawn="round"),
        thing("round-cellar", 17, -3, 20, spawn="round"),
        thing("lamp-door", 19.2, 0, 27, prefab="prefab.lamp"),
        thing("lamp-hall", 13, 0, 15, prefab="prefab.lamp"),
        thing("lamp-stairs", 21, 0, 25, prefab="prefab.lamp"),
        thing("lamp-above", 21, 3, 15, prefab="prefab.lamp"),
        thing("lamp-cellar", 21, -3, 25, prefab="prefab.lamp"),
        thing("lamp-den", 13, -3, 15, prefab="prefab.lamp"),
        thing("fire", 10, 0, 31, prefab="prefab.fire"),
        thing("barrel-1", 27, -3, 15, prefab="prefab.barrel"),
        thing("barrel-2", 26.2, -3, 14.8, 40, prefab="prefab.barrel"),
        thing("switch", 26, -3, 23, prefab="prefab.lever",
              properties={"switch": "switch.house", "told": "A gate opens upstairs"}),
        thing("gate", 20, 3, 17, 90, prefab="prefab.gate", properties={"lock": "switch.house"}),
        thing("treasure", 15, 3, 19, prefab="prefab.beacon",
              properties={"goal": "You have found what the house hides"}),
        thing("monitor", 17, 0.9, 14.25, model="model.screen", properties={"monitor": "camera"}),
        thing("camera", 21, -0.7, 18, properties={"looks": "switch"})],
        '"tiles": [ { "name": "house", "map": "tilemap.house" } ]')


HUT_X, HUT_Z, HUT_Y = -30, 92, 14.0


def valley():
    make_hills.HOUSE = -1.0
    make_hills.PATH = make_hills.PATH[:-1] + [(HUT_X, HUT_Z - 5)]
    old = make_hills.height

    def height(x, z):
        flat = 1 - make_hills.smooth(8, 18, math.hypot(x - HUT_X, z - HUT_Z))
        h = old(x, z)
        return h + (HUT_Y - 0.06 - h) * flat
    make_hills.height = height
    near = make_hills.path_near

    def path_near(x, z):
        """With a court of sand round the hut, and a small one at the start: nothing grows there."""
        d, part = near(x, z)
        hut = max(0.0, math.hypot(x - HUT_X, z - HUT_Z) - 6.5)
        green = max(0.0, math.hypot(x + 1, z - 6) - 4.5)
        return min(d, hut, green), 1.0 if hut < d else part
    make_hills.path_near = path_near
    make_hills.terrain()
    for ending in ("terrain", "terrain.json"):
        os.replace(make_hills.path_of("terrain/hills." + ending), make_hills.path_of("terrain/valley." + ending))
    land = os.path.join(ASSETS, "terrain", "valley.terrain.json")
    with open(land, encoding="utf-8") as f:
        content = json.load(f)
    content["data"] = "heights.valley"
    content["waters"] = [{"height": -5.2, "from": [-58, -18]}]
    with open(os.path.join(HERE, "..", "demo-tiles", "core", "assets", "terrain", "hills.terrain.json")) as f:
        hills = json.load(f)
    for key in ("grass", "trees", "editor"):
        content[key] = hills[key]
    text("terrain/valley.terrain.json", json.dumps(content, indent=1) + "\n")
    text("tilemaps/hut.tilemap.json", """{ "version": 1, "set": "tileset.stone",
  "groups": { "f": "floor", "w": "wall" },
  "storeys": [
  { "storey": 0, "cells": ["ffff", "ffff", "ffff", "ffff"],
    "walls-x": ["wwww", "", "", "", "wwww"],
    "walls-z": ["w...w", "w...w", "w...w", "w...w"],
    "fixed": [
      {"x": 1, "z": 0, "wall": "x", "piece": "door"},
      {"x": 3, "z": 0, "wall": "x", "piece": "window"},
      {"x": 1, "z": 4, "wall": "x", "piece": "window"} ] } ] }
""")

    def at(name, x, z, turn=0, over=0.05, **what):
        return thing(name, x, round(height(x, z) + over, 2), z, turn, **what)
    level("valley", "env.valley-day", [
        at("start", 1, 8, 0, spawn="player"),
        at("fire", -3, 5, 0, 0, prefab="prefab.fire"),
        at("guard", 10, 62, prefab="prefab.guard"),
        at("round-1", 27, 50, 0, 0, spawn="round"),
        at("round-2", -14, 69, 0, 0, spawn="round"),
        at("lamp-path", 20, 31, 0, 0, prefab="prefab.lamp"),
        at("lamp-bend", 29, 46, 0, 0, prefab="prefab.lamp"),
        at("lamp-door", HUT_X + 1.6, HUT_Z - 5.4, 0, 0, prefab="prefab.lamp"),
        thing("lamp-hut", HUT_X + 3, HUT_Y, HUT_Z + 3, prefab="prefab.lamp"),
        thing("view", HUT_X, HUT_Y, HUT_Z + 1, prefab="prefab.beacon",
              properties={"goal": "You have reached the hut on the hill"})],
        '"tiles": [ { "name": "hut", "map": "tilemap.hut", "position": [%d, %d, %d] } ],\n  ' % (
            HUT_X - 4, HUT_Y, HUT_Z - 4) + '"terrain": { "map": "terrain.valley" }')


def crypt():
    with open(os.path.join(HERE, "..", "demo-tiles", "core", "assets", "dungeons", "crypt.dungeon.json")) as f:
        rules = json.load(f)
    rules["contents"]["normal"].append({"prefab": "prefab.lamp", "at": "wall"})
    rules["contents"]["boss"].append({"prefab": "prefab.lamp", "at": "wall", "count": 2})
    rules["contents"]["start"] = [{"prefab": "prefab.lamp", "at": "wall"}]
    text("dungeons/crypt.dungeon.json", json.dumps(rules, indent=1) + "\n")


if __name__ == "__main__":
    pieces()
    prefabs()
    environments()
    house()
    valley()
    crypt()
    text("input.json", """{ "version": 1,
  "contexts": {
    "gameplay": {
      "actions": { "back": ["ESCAPE", "BACK", "PAD_B"] },
      "axes": {
        "move": { "left": ["A", "LEFT", "PAD_LSTICK_LEFT"], "right": ["D", "RIGHT", "PAD_LSTICK_RIGHT"],
                  "up": ["W", "UP", "PAD_LSTICK_UP"], "down": ["S", "DOWN", "PAD_LSTICK_DOWN"] } } } },
  "touchControls": {
    "joystick": { "axis": "move", "x": 110, "y": 150, "radius": 64 } } }
""")
