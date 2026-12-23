"""Makes what stands in the crypt of the RPG demo (F3-137), and the rules it is laid out by. Run it in this folder
after make_village.py: python make_crypt.py

The map itself comes from the editor's dungeon builder, which `gradlew :ember-editor:runChecks -Ppart=make-rpg` runs
with a fixed seed; `python make_crypt.py finish` then puts in what only this story has: the way out, what is in the
chests, and the lantern.
"""
import json
import os
import sys

from make_village import (ASSETS, BEAM, BLACK, DARK, GOLD, IRON, PALE, STONE, manifest, model, prefab, solid, text,
                          tiled)

BONE = (.88, .86, .78)
CHESTS = ["cap, coin:12, stew:2", "arrow:15, coin:10, stew:1", "coat, coin:8", "coin:30, stew:2", "arrow:20, stew:2"]


def models():
    eyes = [((x, .30, .50), (x + .22, .54, .60), BLACK) for x in (-.36, .14)]
    skull = [((-.52, .02, -.5), (.52, .95, .52), BONE), ((-.34, -.14, -.1), (.34, .04, .5), PALE),
             ((-.06, .16, .5), (.06, .28, .56), BLACK)] + eyes
    ribs = [((-.42, -.38 + .2 * i, -.32), (.42, -.27 + .2 * i, .34), BONE) for i in range(4)]
    model("wear-bones", ribs + [((-.09, -.5, -.36), (.09, .42, -.26), PALE)])
    model("hair-bones", skull)
    model("hair-archer", skull + [((-.58, .5, -.58), (.58, 1.06, .2), (.28, .34, .26)),
                                  ((-.58, -.1, -.6), (.58, .6, -.42), (.28, .34, .26))])
    model("hair-axe", skull + [((-.6, .66, -.6), (.6, 1.04, .58), IRON), ((-.95, .7, -.1), (-.6, .85, .1), PALE),
                               ((.6, .7, -.1), (.95, .85, .1), PALE), ((-.95, .85, -.1), (-.82, 1.2, .1), PALE),
                               ((.82, .85, -.1), (.95, 1.2, .1), PALE)])
    model("hair-warden", skull + [((-.62, .62, -.62), (.62, 1.0, .62), GOLD)]
          + [((x, 1.0, z), (x + .2, 1.34, z + .2), GOLD) for x in (-.6, -.1, .4) for z in (-.6, .4)])
    model("wear-warden", ribs + [((-.7, .16, -.44), (.7, .5, .44), IRON), ((-.5, -.95, -.5), (.5, .3, -.38),
                                                                           (.42, .14, .16))])
    model("coffin", [((-.6, 0, -1.1), (.6, .6, 1.1), STONE), ((-.68, .6, -1.18), (.68, .75, 1.18), DARK),
                     ((-.08, .75, -.6), (.08, .8, .6), PALE), ((-.3, .75, .15), (.3, .8, .3), PALE)])
    model("way-up", [((-1, 0, -.12), (-.7, 2.4, .2), STONE), ((.7, 0, -.12), (1, 2.4, .2), STONE),
                     ((-1.1, 2.4, -.14), (1.1, 2.75, .24), DARK), ((-.7, 0, -.1), (.7, 2.4, -.04), (.80, .90, 1)),
                     ((-.7, 0, -.04), (.7, .18, .5), PALE), ((-.7, .18, -.04), (.7, .36, .25), PALE)])
    model("torch", [((-.05, .9, -.05), (.05, 1.5, .05), BEAM), ((-.1, 0, -.1), (.1, .9, .1), DARK)])


def bones(name, hair, health, fighter, weapon, bone, scale=.75, speed=3.4, wear="bones", more=None):
    figure = {"Transform": {"scale": [scale] * 3}, "Model": {"asset": "model.dummy", "material": "material.bones"},
              "Animator": {}, "AnimationStates": {"states": "asm.villager"}, "CharacterAnimation": {},
              "AnimationLayer": {"mask": "upper"}, "CapsuleBody": {"radius": .4, "height": 2.2667, "layer": 2},
              "CharacterController": {"speed": speed, "turnSpeed": 480}, "Intent": {}, "Walker": {},
              "Team": {"id": 2}, "Hurtbox": {}, "HitFlash": {"color": "#ff5040ff"},
              "Health": {"max": health, "invulnerableSeconds": 0.15},
              "Senses": {"range": 13, "fieldOfView": 200, "eyeHeight": 1.4, "interval": 0.2, "memorySeconds": 6},
              "Fighter": fighter, "Brain": {"state": "guard"}, **(more or {})}

    def on(part, where, asset):
        return {"name": part, "components": {"Model": tiled(asset), "BoneAttachment": {"bone": where}}}
    prefab(name, figure, [on("clothes", "chest", "wear-" + wear), on("hair", "head", "hair-" + hair),
                          on("tool", bone, weapon)])


def prefabs():
    bones("bones", "bones", 7, {"damage": 2, "rest": 1.3, "reach": 1.0}, "held-knife", "handslot.r")
    bones("bones-axe", "axe", 14, {"clip": "2H_Melee_Attack_Chop", "clipSpeed": .9, "damage": 5, "rest": 1.8,
                                   "reach": 1.2, "width": .9}, "held-axe", "handslot.r", speed=2.6)
    bones("bones-archer", "archer", 5, {"clip": "2H_Ranged_Shoot", "clipSpeed": .7, "damage": 3, "rest": 1.9,
                                        "shoots": True}, "held-bow", "handslot.l", speed=2.9, more={
        "Weapon": {"projectile": "prefab.arrow", "speed": 15, "range": 24, "gravity": 0, "radius": 0.08,
                   "muzzleHeight": 1.2, "muzzleDistance": .7, "knockback": .5, "mask": -5}})
    bones("warden", "warden", 46, {"clip": "2H_Melee_Attack_Chop", "second": "2H_Melee_Attack_Spin",
                                   "clipSpeed": .85, "damage": 6, "rest": 1.5, "reach": 1.6, "width": 1.5,
                                   "steady": True}, "held-axe", "handslot.r", scale=1.05, speed=2.8, wear="warden")
    prefab("way-up", {"Transform": {}, "Model": tiled("way-up")}, [
        {"name": "day", "position": [0, 1.6, .9], "components": {
            "PointLight": {"color": "#a8c8ff", "intensity": 7, "range": 6}, "Flicker": {"amount": 0}}}])
    prefab("arrow", {"Transform": {}, "Model": tiled("arrow")})
    solid("chest", [.5, .35, .35], Interactable={"prompt": "open", "range": 1.9, "promptHeight": 1.2})
    # its body goes with it when it opens
    solid("gate", [.8, 1.15, .08], body="KINEMATIC", Interactable={"prompt": "open", "range": 2, "promptHeight": 1.6})
    solid("coffin", [.68, .4, 1.18])
    solid("barrel", [.35, .45, .35])
    solid("pillar", [.4, 1.5, .4])
    prefab("crypt-key", {"Transform": {"scale": [1.6] * 3}, "Model": tiled("key"),
                         "Interactable": {"prompt": "pick", "range": 1.7, "promptHeight": .8}})
    prefab("torch", {"Transform": {}, "Model": tiled("torch")}, [
        {"name": "fire", "position": [0, 1.5, 0], "components": {"Transform": {"scale": [.35] * 3},
                                                                "EffectSource": {"effect": "effect.campfire"}}},
        {"name": "light", "position": [0, 1.9, 0], "components": {
            "PointLight": {"color": "#ff9a4a", "intensity": 9, "range": 9}, "Flicker": {"amount": .25}}}])


def rules():
    text("materials/bones.material.json",
         '{ "version": 1, "shader": "ember.toon", "params": { "rimStrength": 0.1 } }\n')
    text("environments/crypt.env.json", json.dumps({
        "version": 2, "sky": {"top": "#07080e", "horizon": "#11131d", "ground": "#07080c"},
        "sun": {"yaw": 30, "pitch": 65, "color": "#8c9cd0", "intensity": .45}, "shadows": {"distance": 30},
        "ambient": {"sky": "#59658f", "ground": "#2c2830", "intensity": .55},
        "fog": {"color": "sky", "start": 14, "end": 46}, "post": [{"shader": "ember.glow", "threshold": 0.9}]},
        indent=1) + "\n")
    torch = {"prefab": "prefab.torch", "at": "wall", "count": 2}
    text("dungeons/crypt.dungeon.json", json.dumps({
        "version": 1, "size": [30, 30], "storeys": 1, "rooms": [9, 10], "roomSize": [4, 6], "corridor": 2, "border": 2,
        "loops": .15, "roles": [
            {"role": "start", "place": "start", "storey": 0},
            {"role": "boss", "place": "far", "size": [6, 7], "lock": "key.boss"},
            {"role": "vault", "place": "aside"}],
        "contents": {
            "start": [torch],
            "normal": [torch, {"prefab": "prefab.bones", "count": [1, 2]},
                       {"prefab": ["prefab.bones-archer", "prefab.bones-axe"], "count": [0, 1]},
                       {"prefab": ["prefab.coffin", "prefab.barrel"], "count": [1, 2], "at": "wall"}],
            "vault": [torch, {"prefab": "prefab.chest", "count": 2, "at": "wall"},
                      {"prefab": "prefab.bones-axe", "at": "middle"}],
            "boss": [{"prefab": "prefab.warden", "at": "middle"}, {"prefab": "prefab.torch", "at": "wall", "count": 4},
                     {"prefab": "prefab.bones", "count": 2}, {"prefab": "prefab.bones-archer", "count": 1}]},
        "tiles": {"set": "tileset.stone"},
        "prefabs": {"locked": "prefab.gate", "key": "prefab.crypt-key"}}, indent=1) + "\n")


def finish():
    path = os.path.join(ASSETS, "maps", "crypt.map.json")
    with open(path, encoding="utf-8") as f:
        level = json.load(f)
    level["environment"] = "env.crypt"
    objects = [o for o in level["objects"] if not o.get("properties", {}).get("story")]
    by_name = {o["name"]: o for o in objects}
    rooms = {o["properties"]["role"]: o for o in reversed(objects) if "role" in o.get("properties", {})}
    chests = [o for o in objects if o.get("prefab") == "prefab.chest"]
    for i, chest in enumerate(chests):
        chest["properties"] = {"chest": CHESTS[i % len(CHESTS)]}
    start, boss = rooms["start"]["position"], rooms["boss"]["position"]
    walk = by_name["start"]
    walk["position"] = [0, .05, 0]
    objects += [
        {"name": "to-village", "prefab": "prefab.exit", "position": [start[0] - 4.2, start[1], start[2]],
         "rotation": [90, 0, 0],
         "set": {"MapExit.map": "map.hollow", "MapExit.arrival": "crypt"}, "properties": {"story": True}},
        {"name": "way-up", "prefab": "prefab.way-up", "position": [start[0] - 4.85, start[1], start[2]],
         "rotation": [90, 0, 0],
         "properties": {"story": True}},
        {"name": "lantern", "prefab": "prefab.lantern-find", "properties": {"pick": "lantern", "story": True},
         "position": [boss[0], boss[1], boss[2] + 3]},
        {"name": "at-lantern", "spawn": "crypt", "position": [boss[0], boss[1], boss[2] + 3],
         "properties": {"story": True}}]
    level["objects"] = objects
    lines = {k: json.dumps(v) for k, v in level.items() if k != "objects"}
    text("maps/crypt.map.json", "{\n" + ",\n".join('  "%s": %s' % kv for kv in lines.items())
         + ',\n  "objects": [\n    ' + ",\n    ".join(json.dumps(o) for o in objects) + "\n  ]\n}\n")
    print(len(objects), "objects,", len(chests), "chests,", sum("bones" in o.get("prefab", "") for o in objects),
          "bones")


if __name__ == "__main__":
    if "finish" in sys.argv:
        finish()
    else:
        models()
        prefabs()
        rules()
    manifest()
