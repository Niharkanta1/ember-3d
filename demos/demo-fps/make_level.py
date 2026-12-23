"""Makes the first-person demo's level, the Depot (F3-131): its tiles, crates, weapons, prefabs and map.
Run it in this folder: python make_level.py

It writes over the level. The navmesh is baked by the editor afterwards:
gradlew :ember-editor:runChecks -Ppart=make-fps
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "demo-tiles"))
import make_tiles  # noqa: E402

ASSETS = os.path.join(HERE, "core", "assets")
make_tiles.ASSETS = ASSETS
text, model = make_tiles.text, make_tiles.model
WOOD, STONE, DARK, GOLD = make_tiles.WOOD, make_tiles.STONE, make_tiles.DARK, make_tiles.GOLD
IRON, BLACK, SKIN = (.25, .27, .32), (.13, .14, .16), (.90, .75, .62)
RED, PALE, SAND, GREEN, SLEEVE = (.78, .2, .15), (.86, .82, .72), (.72, .62, .43), (.32, .4, .28), (.2, .32, .42)
PLANK = (.58, .41, .25)
WIDE, DEEP = 22, 32   # cells of 2 m


def crate(y=0.0, turned=False):
    s = .6
    a, b = (WOOD, PLANK) if turned else (PLANK, WOOD)
    out = [((-s + .04, y + .04, -s + .04), (s - .04, y + 1.16, s - .04), a)]
    for x in (-s, s - .12):
        for z in (-s, s - .12):
            out.append(((x, y, z), (x + .12, y + 1.2, z + .12), b))
    for h in (y, y + 1.08):
        out += [((-s, h, -s), (s, h + .12, -s + .1), b), ((-s, h, s - .1), (s, h + .12, s), b),
                ((-s, h, -s), (-s + .1, h + .12, s), b), ((s - .1, h, -s), (s, h + .12, s), b)]
    return out


def pieces():
    model("crate", crate())
    model("crates", crate() + crate(1.2, True))
    model("sandbags", [((-1.5 + .5 * i + (.12 if row % 2 else 0), .27 * row, -.28 + .03 * row),
                        (-1.04 + .5 * i + (.12 if row % 2 else 0), .27 * row + .25, .28 - .03 * row),
                        SAND if (i + row) % 3 else PALE) for row in range(4) for i in range(6)])
    model("drum", [((-.3, 0, -.3), (.3, .95, .3), RED), ((-.33, .28, -.33), (.33, .36, .33), DARK),
                   ((-.33, .6, -.33), (.33, .68, .33), DARK), ((-.31, .42, -.31), (.31, .54, .31), GOLD)])
    model("lamp", [((-.05, 0, -.05), (.05, 1.7, .05), IRON), ((-.18, 0, -.18), (.18, .08, .18), IRON),
                   ((-.16, 1.7, -.16), (.16, 1.75, .16), IRON), ((-.16, 2.08, -.16), (.16, 2.14, .16), IRON)])
    model("bulb", [((-.11, 1.76, -.11), (.11, 2.07, .11), (1, 1, 1))])
    model("lever", [((-.3, 0, -.25), (.3, .7, .25), STONE), ((-.05, .7, -.05), (.05, 1.25, .05), WOOD),
                    ((-.1, 1.25, -.1), (.1, 1.45, .1), GOLD)])
    model("flag", [((-.04, 0, -.04), (.04, 2.6, .04), IRON), ((.04, 1.8, -.02), (1, 2.5, .02), GOLD)])
    model("target", [((-.05, 0, -.05), (.05, .8, .05), WOOD), ((-.3, .8, -.04), (.3, 1.4, .04), PALE),
                     ((-.15, 1.4, -.04), (.15, 1.75, .04), PALE), ((-.12, .98, -.05), (.12, 1.22, -.04), RED),
                     ((-.06, 1.52, -.05), (.06, 1.64, -.04), RED)])
    # weapons: the front is +Z, the origin at the grip; hands and sleeves belong to those seen from their holder
    pistol = [((-.02, .0, -.06), (.02, .05, .2), BLACK), ((-.018, -.12, -.06), (.018, .0, .0), DARK),
              ((-.006, .05, .17), (.006, .062, .19), GOLD), ((-.012, .05, -.05), (-.005, .06, -.04), GOLD),
              ((.005, .05, -.05), (.012, .06, -.04), GOLD)]
    rifle = [((-.028, -.02, -.12), (.028, .06, .28), IRON), ((-.015, .01, .28), (.015, .04, .62), BLACK),
             ((-.022, .0, .3), (.022, .05, .46), WOOD), ((-.022, -.05, -.34), (.022, .045, -.12), WOOD),
             ((-.018, -.2, .1), (.018, -.02, .17), BLACK), ((-.018, -.13, -.08), (.018, -.02, -.02), DARK),
             ((-.006, .04, .57), (.006, .085, .59), BLACK), ((-.02, .06, -.02), (-.008, .085, .0), BLACK),
             ((.008, .06, -.02), (.02, .085, .0), BLACK)]
    tube = [((-.06, -.04, -.3), (.06, .08, .42), GREEN), ((-.075, -.055, .36), (.075, .095, .46), DARK),
            ((-.02, -.16, -.02), (.02, -.04, .04), BLACK), ((-.02, -.16, .2), (.02, -.04, .25), BLACK),
            ((-.01, .08, .3), (.01, .12, .32), GOLD), ((-.07, -.05, -.36), (.07, .09, -.3), DARK)]

    def right(x, y, z):
        return [((x - .045, y - .05, z - .04), (x + .045, y + .05, z + .05), SKIN),
                ((x - .06, y - .09, z - .45), (x + .06, y + .03, z - .04), SLEEVE)]

    def left(x, y, z):
        return [((x - .045, y - .045, z - .05), (x + .045, y + .035, z + .05), SKIN),
                ((x - .01, y - .13, z - .5), (x + .11, y - .02, z - .03), SLEEVE)]
    model("gun-pistol", pistol)
    model("gun-rifle", rifle)
    model("gun-launcher", tube)
    model("held-pistol", pistol + right(0, -.07, -.04) + left(.05, -.08, -.0))
    model("held-rifle", rifle + right(0, -.08, -.06) + left(.0, -.035, .38))
    model("held-launcher", tube + right(0, -.11, .0) + left(.0, -.11, .22))
    model("rocket", [((-.045, -.045, -.16), (.045, .045, .12), GREEN), ((-.03, -.03, .12), (.03, .03, .2), RED)])


def prefab(name, components, children=()):
    out = {"version": 1, "components": components}
    if children:
        out["children"] = list(children)
    text("prefabs/%s.json" % name, json.dumps(out, indent=1) + "\n")


def tiled(name):
    return {"asset": "model." + name, "material": "material.tiles"}


def solid(name, half, **more):
    """Stands still; the navmesh goes round it, for which the obstacle is a little wider."""
    body = {"type": "STATIC", "shape": "BOX", "halfExtents": half, "offset": [0, half[1], 0]}
    prefab(name, {"Transform": {}, "Model": tiled(name), "RigidBody": body, "MeshObstacle": {
        "shape": "BOX", "halfSize": [half[0] + .05, half[1], half[2] + .05], "offset": [0, half[1], 0]}, **more})


def prefabs():
    solid("crate", [.6, .6, .6])
    solid("crates", [.6, 1.2, .6])
    solid("sandbags", [1.5, .53, .28])
    solid("drum", [.32, .475, .32], Hurtbox={}, Health={"max": 30, "invulnerableSeconds": 0},
          Explosive={"explosion": "explosion.drum", "fuse": 0.12})
    prefab("target", {"Transform": {}, "Model": tiled("target"), "Hurtbox": {},
                      "Health": {"max": 1000000, "invulnerableSeconds": 0},
                      "HitParts": {"names": ["body", "head"], "from": [0, 1.4], "to": [1.4, 2], "factors": [1, 2]},
                      "RigidBody": {"type": "STATIC", "shape": "BOX", "halfExtents": [.3, .875, .05],
                                    "offset": [0, .875, 0]}, "HitFlash": {"color": "#ffd060ff"}})
    prefab("lamp", {"Transform": {}, "Model": tiled("lamp")}, [
        {"name": "bulb", "components": {"Model": {"asset": "model.bulb", "material": "material.lamp"}}},
        {"name": "light", "position": [0, 1.9, 0], "components": {
            "PointLight": {"color": "#ffd9a0", "intensity": 10, "range": 9}}}])
    prefab("lever", {"Transform": {}, "Model": tiled("lever")})
    prefab("flag", {"Transform": {}, "Model": tiled("flag")})
    prefab("rocket", {"Transform": {}, "Model": tiled("rocket")})
    prefab("held", {"Transform": {}, "Model": tiled("gun-rifle")})
    parts = {"names": ["body", "head"], "from": [0, 1.2], "to": [1.2, 2.2], "factors": [1, 2]}
    man = {"Transform": {"scale": [.75, .75, .75]}, "Model": {"asset": "model.dummy"}, "Animator": {},
           "AnimationStates": {"states": "asm.soldier"}, "CharacterAnimation": {},
           "AnimationLayer": {"mask": "upper"}}
    prefab("player", {**man, "CapsuleBody": {"radius": .4, "height": 2.2667, "layer": 1},
                      "CharacterController": {"speed": 4.6}, "Jump": {"height": 1.0},
                      "Crouch": {"height": 1.05, "speedShare": .5}, "Team": {"id": 1}, "Hurtbox": {},
                      "Health": {"max": 100, "invulnerableSeconds": 0}})
    prefab("soldier", {**man, "CapsuleBody": {"radius": .4, "height": 2.2667, "layer": 2},
                       "CharacterController": {"speed": 4.2, "turnSpeed": 540}, "Intent": {}, "Walker": {},
                       "Crouch": {"height": 1.0, "speedShare": .5}, "Team": {"id": 2}, "Hurtbox": {},
                       "HitParts": parts, "HitFlash": {"color": "#ff5040ff"},
                       "Health": {"max": 100, "invulnerableSeconds": 0},
                       "Senses": {"range": 32, "fieldOfView": 150, "eyeHeight": 1.5, "interval": .15,
                                  "memorySeconds": 7},
                       "Weapon": {"hitscan": True, "damage": 5, "rate": 5, "range": 60, "radius": 0, "spread": 3.4,
                                  "muzzleHeight": 1.4, "muzzleDistance": .3, "push": 15, "knockback": 0,
                                  "loudness": 0, "falloffStart": 15, "falloffEnd": 40, "falloffDamage": .5,
                                  "impactEffect": "effect.hit", "fireSound": "sfx.enemy-shot"},
                       "Recoil": {"spreadPerShot": .35, "maxSpread": 3, "recovery": 5},
                       "CoverUser": {}, "Brain": {"state": "guard"}})


def files():
    text("materials/tiles.material.json", '{ "version": 1, "shader": "ember.toon", "params": { "rimStrength": 0 } }\n')
    text("materials/lamp.material.json", '{ "version": 1, "shader": "ember.emissive",\n'
         '  "params": { "emission": "#ffd08a", "emissionStrength": 2.2, "toon": 1 } }\n')
    text("explosions/drum.explosion.json", '{ "radius": 4.5, "push": 420, "upward": 0.35, "damage": 90, '
         '"effect": "effect.blast", "sound": "sfx.hit", "shake": 0.5 }\n')
    text("explosions/rocket.explosion.json", '{ "radius": 4, "push": 420, "upward": 0.35, "damage": 110, '
         '"effect": "effect.blast", "sound": "sfx.hit", "shake": 0.5 }\n')
    text("effects/blast.effect.json", '{ "version": 1, "additive": true, "count": 70, "speed": [3, 10], '
         '"spread": 180,\n  "lifetime": [0.25, 0.7], "size": [0.7, 0.08], "colors": ["#fff0b0ff", "#ff6a1a00"] }\n')
    text("effects/hit.effect.json", '{ "version": 1, "additive": true, "count": 7, "speed": [1, 4], "spread": 50,\n'
         '  "lifetime": [0.08, 0.25], "size": [0.05, 0.01], "colors": ["#ffe0a0ff", "#ff802000"] }\n')
    text("effects/muzzle.effect.json", '{ "version": 1, "additive": true, "count": 4, "speed": [0.5, 2], '
         '"spread": 25,\n  "lifetime": [0.03, 0.06], "size": [0.09, 0.03], "colors": ["#fff0c0ff", "#ffa03000"] }\n')
    text("environments/depot.env.json", json.dumps({
        "version": 2, "sky": {"top": "#4a8fd6", "horizon": "#e6ecea", "ground": "#8d9a7c"},
        "sun": {"yaw": 38, "pitch": 48, "color": "#fff0d2", "intensity": 1.45},
        "shadows": {"distance": 90},
        "ambient": {"sky": "#c8dcf2", "ground": "#94907c", "intensity": 0.5},
        "fog": {"color": "sky", "start": 60, "end": 200},
        "post": [{"shader": "ember.glow", "threshold": 0.95}]}, indent=1) + "\n")
    with open(os.path.join(HERE, "..", "demo-ground", "core", "assets", "animations", "hunter.asm.json")) as f:
        states = json.load(f)
    states["parameters"]["crouch"] = "bool"
    states["states"]["crouch"] = {"clip": "Sit_Floor_Idle", "fade": 0.15}
    states["transitions"] = [{"from": ["move", "land"], "to": "crouch", "when": "crouch && speed < 0.3"},
                             {"from": "crouch", "to": "move", "when": "!crouch || speed > 0.5"}] + states["transitions"]
    text("animations/soldier.asm.json", json.dumps(states, indent=1) + "\n")
    with open(os.path.join(HERE, "..", "demo-tiles", "core", "assets", "tilesets", "stone.tileset.json")) as f:
        text("tilesets/stone.tileset.json", f.read())


def depot():
    """The alley of the range at x 1..3; the yard z 1..11; the hall z 12..25, its office upstairs; the way out."""
    x0, x1, z0, z1 = 5, 19, 12, 25   # the hall
    ox, oz = 12, 19                  # the office: from there to x1, z1
    stairs = (18, 24)

    def ground(x, z):
        if x in (0, WIDE - 1) or z in (0, DEEP - 1) or z == 30 and x <= 4 or x in (4, 20) and z >= z0:
            return "r"
        if (x, z) == stairs:
            return "s"
        if x <= 3 and z >= 3 or x0 <= x <= x1 and z0 <= z <= z1 or 1 <= x <= 7 and z <= 2:
            return "f"
        return "g"

    def storey(number, cell, across, along, fixed):
        return {"storey": number, "x": 0, "z": 0,
                "cells": ["".join(cell(x, z) for x in range(WIDE)) for z in range(DEEP)],
                "walls-x": ["".join("w" if across(x, z) else "." for x in range(WIDE)) for z in range(DEEP)],
                "walls-z": ["".join("w" if along(x, z) else "." for x in range(WIDE)) for z in range(DEEP)],
                "fixed": fixed}

    def shell_x(x, z):
        return x0 <= x <= x1 and z in (z0, z1 + 1)

    def shell_z(x, z):
        return z0 <= z <= z1 and x in (x0, x1 + 1)

    def on(x, z, wall, piece):
        return {"x": x, "z": z, "wall": wall, "piece": piece}
    low = storey(0, ground, shell_x, lambda x, z: shell_z(x, z) or x == 4 and 4 <= z < z0,
                 [on(8, z0, "x", "door"), on(16, z0, "x", "door"), on(15, z1 + 1, "x", "door")]
                 + [on(x, z0, "x", "window") for x in (6, 10, 12, 14, 18)])
    upper = [on(x, z0, "x", "window") for x in range(6, 19, 2)] + [on(x, z1 + 1, "x", "window") for x in (7, 9, 13, 17)]
    upper += [on(x, oz, "x", "window") for x in (13, 14, 16, 17)]
    upper += [on(ox, 21, "z", "window"), on(ox, 23, "z", "window"), on(15, 21, "z", "door")]
    upper += [on(x0, z, "z", "window") for z in (14, 17, 20)] + [on(x1 + 1, z, "z", "window") for z in (14, 17, 21)]

    def office(x, z):
        return ox <= x <= x1 and oz <= z <= z1
    high = storey(1, lambda x, z: "f" if office(x, z) and (x, z) not in (stairs, (stairs[0], stairs[1] - 1)) else ".",
                  lambda x, z: shell_x(x, z) or z == oz and ox <= x <= x1,
                  lambda x, z: shell_z(x, z) or x in (ox, 15) and oz <= z <= z1, upper)
    holes = [(x, z) for x in (7, 10, 13, 17) for z in (14, 15, 16)] + [(8, z) for z in (20, 21, 22)]
    roof = storey(2, lambda x, z: "f" if x0 <= x <= x1 and z0 <= z <= z1 and (x, z) not in holes else ".",
                  lambda x, z: False, lambda x, z: False, [])
    make_tiles.tilemap("depot", [low, high, roof])

    things = []

    def thing(name, x, y, z, turn=0, **what):
        things.append({"name": name, **what, "position": [x, y, z], "rotation": [turn, 0, 0], "scale": 1})

    def many(prefab_name, places, y=0):
        for i, p in enumerate(places):
            thing("%s-%d" % (prefab_name, 1 + sum(t.get("prefab") == "prefab." + prefab_name for t in things)),
                  p[0], y, p[1], p[2] if len(p) > 2 else 0, prefab="prefab." + prefab_name)
    thing("start", 11, 0.05, 5, 0, spawn="player")
    for i, z in enumerate((10, 15, 25, 35, 45, 55)):
        thing("target-%d" % (z - 5), (3.2, 5, 6.6)[i % 3], 0, z, prefab="prefab.target")
    many("crate", [(17, 9), (25, 7.5), (34, 9.5), (20.5, 14.5), (30, 16), (38, 17, 20), (12.5, 18)])
    many("crates", [(28.5, 11), (18, 12, 15), (35, 13.5), (24.5, 20), (12, 12.5)])
    many("sandbags", [(22, 11.5), (33.5, 20), (16.5, 21)])
    many("drum", [(26.2, 15.2), (31, 9)])
    many("crate", [(15, 31), (24, 30, 10), (31, 32.5), (20.5, 36), (14.5, 42), (27, 42), (35.5, 36)])
    many("crates", [(19, 30.5), (28, 36), (35, 29.5), (15, 36.5, 12), (21, 44)])
    many("sandbags", [(24, 33.5), (18, 40.5)])
    many("drum", [(22.3, 38.5), (32, 44)])
    many("crate", [(36, 41), (31.6, 41)], 3)
    for x, z in ((8.8, 4), (40, 22), (11.5, 25.5), (38.5, 25.5), (11.5, 50), (22, 47), (30, 40), (29, 56)):
        many("lamp", [(x, z)])
    many("lamp", [(38.5, 40), (25.5, 50)], 3)
    for i, (x, z) in enumerate(((16.5, 23), (25, 22.3), (36, 22.3))):
        thing("yard-%d" % (i + 1), x, 0.05, z, 180, prefab="prefab.soldier", properties={"squad": 1})
    for i, (x, z) in enumerate(((13, 46), (22.5, 49), (32, 48.5))):
        thing("hall-%d" % (i + 1), x, 0.05, z, 180, prefab="prefab.soldier", properties={"squad": 2})
    thing("patrol", 38, 0.05, 11, 180, prefab="prefab.soldier", properties={"patrol": True})
    for i, (x, z) in enumerate(((39, 5), (39, 14.5), (30.5, 13.5), (22, 17.5))):
        thing("round-%d" % (i + 1), x, 0, z, spawn="round")
    thing("switch", 26, 3, 45, 90, prefab="prefab.lever",
          properties={"switch": "switch.depot", "told": "The gate behind the hall is open"})
    thing("gate", 31, 0, 52, 0, prefab="prefab.gate", properties={"lock": "switch.depot"})
    thing("goal", 14, 0, 57, 0, prefab="prefab.flag", properties={"goal": "You are out: the Depot is yours"})
    lines = ",\n    ".join(json.dumps(each) for each in things)
    text("maps/depot.map.json", '{\n  "version": 5,\n  "environment": "env.depot",\n  "objects": [\n    ' + lines
         + '\n  ],\n  "tiles": [ { "name": "depot", "map": "tilemap.depot" } ]\n}\n')


def manifest():
    kinds = {"animations": None, "effects": ("effect", "effect"), "environments": ("env", "environment"),
             "explosions": ("explosion", "json"), "maps": ("map", "json"), "materials": ("material", "material"),
             "models": ("model", "model"), "prefabs": ("prefab", "json"), "ragdolls": ("ragdoll", "json"),
             "sounds": ("sfx", "sound"), "tilemaps": ("tilemap", "json"), "tilesets": ("tileset", "json")}
    rows = [("input.fps", "input.json", "json"), ("nav.bake", "nav/bake.json", "json")]
    for folder, kind in kinds.items():
        for name in sorted(os.listdir(os.path.join(ASSETS, folder))):
            path, stem = folder + "/" + name, name.split(".")[0]
            if name.endswith(".txt"):
                continue
            if name.endswith(".navmesh"):
                rows.append(("nav." + stem, path, "binary"))
            elif kind is None:
                rows.append(("asm." + stem, path, "asm") if ".asm." in name else ("anim." + stem, path, "clips"))
            else:
                rows.append((kind[0] + "." + stem, path, kind[1]))
    rows = [r for r in rows if os.path.exists(os.path.join(ASSETS, r[1]))]
    text("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        '  {"id": "%s", "path": "%s", "type": "%s", "group": "global"}' % r for r in sorted(rows)) + "\n] }\n")


if __name__ == "__main__":
    pieces()
    make_tiles.pieces()
    prefabs()
    files()
    prefab("gate", json.load(open(os.path.join(HERE, "..", "demo-editor", "core", "assets", "prefabs",
                                               "gate.json")))["components"])
    depot()
    for unused in ("pawn-player", "pawn-guard", "key", "chest", "barrel", "pillar", "mark"):
        os.remove(os.path.join(ASSETS, "models", unused + ".gltf"))
    manifest()
