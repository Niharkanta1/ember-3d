"""Writes what goes with make_people.py: clips, states, the ragdoll and the prefabs of the people and their weapons
(F3-164). Run it with any Python; the numbers of the weapons come from the prefabs of those held before the eye.
"""
import json
from pathlib import Path

ASSETS = Path(__file__).parent / "core/assets"
KINDS = ("player", "guard", "scout", "heavy")


def text(path, data, indent=1):
    file = ASSETS / path
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text((data if isinstance(data, str) else json.dumps(data, indent=indent)) + "\n", newline="\n")


def prefab(name, components, children=()):
    out = {"version": 1, "components": components}
    if children:
        out["children"] = list(children)
    lines = ",\n  ".join(f"{json.dumps(k)}: {json.dumps(v)}" for k, v in components.items())
    body = f'{{\n "version": 1,\n "components": {{\n  {lines}\n }}'
    if children:
        body += ',\n "children": [\n  ' + ",\n  ".join(json.dumps(c) for c in children) + "\n ]"
    text(f"prefabs/{name}.json", body + "\n}")


def animations():
    for kind in KINDS:
        text(f"animations/person-{kind}.clips.json", {
            "version": 1, "model": f"model.person-{kind}", "masks": {"upper": {"from": ["spine"]}},
            "clips": {"Walking_A": {"events": [{"at": .02, "name": "step"}, {"at": .55, "name": "step"}]},
                      "Running_A": {"events": [{"at": .15, "name": "step"}, {"at": .55, "name": "step"}]},
                      "Walking_Backwards": {"events": [{"at": .1, "name": "step"}, {"at": .6, "name": "step"}]},
                      "Running_Strafe_Left": {"events": [{"at": .1, "name": "step"}, {"at": .6, "name": "step"}]},
                      "Running_Strafe_Right": {"events": [{"at": .1, "name": "step"}, {"at": .6, "name": "step"}]},
                      "Throw": {"events": [{"at": .68, "name": "release"}]}}})
    ground = ["move", "back", "left", "right"]
    text("animations/person.asm.json", {
        "version": 1,
        "parameters": {"speed": "float", "ahead": "float", "aside": "float", "rise": "float", "grounded": "bool", "land": "trigger",
                       "crouch": "bool"},
        "initial": "move",
        "states": {
            "move": {"blend": "speed", "clips": [{"at": 0, "clip": "Idle"}, {"at": 1.7, "clip": "Walking_A"},
                                                 {"at": 6, "clip": "Running_A", "speed": .72}]},
            "back": {"blend": "speed", "fade": .15, "clips": [{"at": .3, "clip": "Idle"}, {"at": 1.7, "clip": "Walking_Backwards"},
                                                              {"at": 3.4, "clip": "Walking_Backwards", "speed": 1.7}]},
            "left": {"blend": "speed", "fade": .15, "clips": [{"at": .3, "clip": "Idle"}, {"at": 4, "clip": "Running_Strafe_Left", "speed": .75}]},
            "right": {"blend": "speed", "fade": .15, "clips": [{"at": .3, "clip": "Idle"}, {"at": 4, "clip": "Running_Strafe_Right", "speed": .75}]},
            "crouch": {"blend": "speed", "fade": .18, "clips": [{"at": 0, "clip": "Crouch_Idle"}, {"at": 1.7, "clip": "Crouch_Walk"}]},
            "crouch_back": {"blend": "speed", "fade": .18, "clips": [{"at": .2, "clip": "Crouch_Idle"}, {"at": 1.7, "clip": "Crouch_Back"}]},
            "rise": {"clip": "Jump_Start", "loop": False, "fade": .05}, "fall": {"clip": "Jump_Idle"},
            "land": {"clip": "Jump_Land", "loop": False, "fade": .05}},
        "transitions": [
            {"from": ground + ["land"], "to": "crouch", "when": "crouch"},
            {"from": ["crouch", "crouch_back"], "to": "move", "when": "!crouch"},
            {"from": "crouch", "to": "crouch_back", "when": "ahead < -0.5"},
            {"from": "crouch_back", "to": "crouch", "when": "ahead > -0.3"},
            {"from": ["rise", "fall"], "to": "land", "when": "land"},
            {"from": ["rise", "fall"], "to": "move", "when": "grounded"},
            {"from": ground + ["land"], "to": "rise", "when": "!grounded && rise > 1"},
            {"from": ground + ["land"], "to": "fall", "when": "!grounded && rise < -2.5"},
            {"from": "rise", "to": "fall", "when": "rise < 0"},
            {"from": "land", "to": "move", "when": "finished"},
            {"from": ["move", "left", "right"], "to": "back", "when": "ahead < -0.8"},
            {"from": ["move", "right"], "to": "left", "when": "aside < -1.2 && ahead < 1.6 && ahead > -0.8"},
            {"from": ["move", "left"], "to": "right", "when": "aside > 1.2 && ahead < 1.6 && ahead > -0.8"},
            {"from": "back", "to": "move", "when": "ahead > -0.4"},
            {"from": "left", "to": "move", "when": "aside > -0.7 || ahead > 2.2"},
            {"from": "right", "to": "move", "when": "aside < 0.7 || ahead > 2.2"}]})


def ragdoll():
    arm, low = {"mass": .03, "swing": 75, "twist": [-40, 40]}, {"mass": .02, "swing": 70, "twist": [-10, 10], "fast": True}
    parts = [{"bone": "hips", "radius": .13, "length": .16, "mass": .16},
             {"bone": "spine", "parent": "hips", "radius": .13, "length": .24, "mass": .12, "swing": 20, "twist": [-15, 15]},
             {"bone": "chest", "parent": "spine", "radius": .15, "length": .27, "mass": .14, "swing": 20, "twist": [-15, 15]},
             {"bone": "head", "parent": "chest", "radius": .12, "length": .27, "mass": .08, "swing": 35, "twist": [-40, 40], "fast": True}]
    for e in ("l", "r"):
        parts += [{"bone": f"upperarm.{e}", "parent": "chest", "radius": .055, "length": .29, **arm},
                  {"bone": f"lowerarm.{e}", "parent": f"upperarm.{e}", "radius": .045, "length": .34, **low}]
    for e in ("l", "r"):
        parts += [{"bone": f"upperleg.{e}", "parent": "hips", "radius": .08, "length": .43, "mass": .1, "swing": 55, "twist": [-20, 20]},
                  {"bone": f"lowerleg.{e}", "parent": f"upperleg.{e}", "radius": .06, "length": .46, "mass": .05, "swing": 65, "twist": [-5, 5]}]
    text("ragdolls/kaykit.ragdoll.json", '{\n "skeleton": "kaykit",\n "parts": [\n  ' + ",\n  ".join(json.dumps(p) for p in parts) + "\n ],\n"
         ' "apart": [["hips", "chest"], ["spine", "head"], ["upperarm.l", "spine"], ["upperarm.r", "spine"], ["upperleg.l", "upperleg.r"]]\n}')


def held(name):
    return json.loads((ASSETS / f"prefabs/held-{name}.json").read_text())["components"]


def guns():
    """What the people carry; the hero's have the numbers of the weapons before the eye."""
    for name in ("rifle-dot", "pistol-iron", "marksman-scope"):
        c = held(name)
        prefab(f"gun-{name}", {"Transform": {}, "Model": {"asset": f"model.gun-{name}"},
                               **{k: c[k] for k in ("Weapon", "Ammo", "Recoil", "ReloadSteps") if k in c}})


# AimBody.second and secondTurn for the rifle, as make_people.py prints them; the turn as yaw, pitch, roll
SECOND = {"second": [.0245, -.0264, .2348], "secondTurn": [-24.04, 65.18, -0.01]}


def people():
    def person(kind, height=1.78):
        return {"Transform": {}, "Model": {"asset": f"model.person-{kind}"}, "Animator": {}, "AnimationStates": {"states": "asm.person"},
                "CharacterAnimation": {}, "CapsuleBody": {"radius": .3, "height": height, "layer": 1, "mask": -17}}

    def gun(name, **more):
        return {"name": "gun", "components": {"Model": {"asset": f"model.gun-{name}"}, "BoneAttachment": {"bone": "grip.r"}}, **more}
    parts = {"names": ["body", "head"], "from": [0, 1.5], "to": [1.5, 1.95], "factors": [1, 2.2]}
    prefab("hero", {**person("player"), "CharacterController": {"speed": 4.6}, "Crouch": {"height": 1.2, "speedShare": .45},
                    "Team": {"id": 1}, "Hurtbox": {}, "HitParts": {**parts, "factors": [1, 1.5]},
                    "Health": {"max": 130, "invulnerableSeconds": 0}, "AimBody": {**SECOND, "carries": True}, "FootIk": {}},
           [{"name": n, "components": {"Model": {"asset": f"model.gun-{m}", "visible": n == "rifle"}, "BoneAttachment": {"bone": "grip.r"}}}
            for n, m in (("rifle", "rifle-dot"), ("pistol", "pistol-iron"), ("marksman", "marksman-scope"))])
    weapon = {"hitscan": True, "radius": 0, "muzzleHeight": 1.42, "muzzleDistance": .45, "push": 15, "knockback": 0, "loudness": 0,
              "impactEffect": "effect.hit"}
    brain = {"Intent": {}, "Walker": {}, "Team": {"id": 2}, "Hurtbox": {}, "HitParts": parts}
    prefab("guard", {**person("guard"), "CharacterController": {"speed": 4, "turnSpeed": 540}, **brain, "Crouch": {"height": 1.2, "speedShare": .45},
                     "Health": {"max": 100, "invulnerableSeconds": 0},
                     "Senses": {"range": 38, "fieldOfView": 150, "eyeHeight": 1.6, "interval": .15, "memorySeconds": 8},
                     "Weapon": {**weapon, "damage": 4, "rate": 6, "range": 70, "spread": 3.2, "falloffStart": 18, "falloffEnd": 45, "falloffDamage": .5,
                                "fireSound": "sfx.enemy-rifle"},
                     "Recoil": {"spreadPerShot": .3, "maxSpread": 3, "recovery": 5},
                     "CoverUser": {"suppressSeconds": 2.5, "grenadeAfter": 6, "grenades": 1}, "AimBody": {**SECOND, "carries": True},
                     "Brain": {"state": "guard"}}, [gun("rifle-iron")])
    prefab("scout", {**person("scout"), "CharacterController": {"speed": 4.4, "turnSpeed": 540}, **brain, "Crouch": {"height": 1.2, "speedShare": .45},
                     "Health": {"max": 70, "invulnerableSeconds": 0},
                     "Senses": {"range": 55, "fieldOfView": 130, "eyeHeight": 1.6, "interval": .15, "memorySeconds": 10},
                     "Weapon": {**weapon, "damage": 22, "rate": .8, "range": 90, "spread": 1.1, "fireSound": "sfx.marksman"},
                     "Recoil": {"spreadPerShot": .3, "maxSpread": 3, "recovery": 5}, "CoverUser": {"hideSeconds": 2.6, "peekSeconds": 1.9, "peeks": 5},
                     "AimBody": {**SECOND, "carries": True}, "Brain": {"state": "guard"}}, [gun("marksman-scope")])
    prefab("heavy", {**person("heavy", 1.85), "CharacterController": {"speed": 1.5, "turnSpeed": 50, "takesKnockback": False}, **brain,
                     "Health": {"max": 240, "invulnerableSeconds": 0},
                     "Senses": {"range": 32, "fieldOfView": 170, "eyeHeight": 1.65, "interval": .15, "memorySeconds": 20},
                     "Weapon": {**weapon, "damage": 4, "rate": 1.2, "count": 5, "arc": 7, "range": 40, "spread": 1.5, "muzzleDistance": .75, "falloffStart": 8,
                                "falloffEnd": 24, "falloffDamage": .3, "fireSound": "sfx.heavy"},
                     "Brain": {"state": "guard"}}, [gun("pistol-iron")])
    prefab("shield", {"Transform": {}, "Model": {"asset": "model.shield"},
                      "RigidBody": {"type": "KINEMATIC", "shape": "BOX", "halfExtents": [.42, .8, .03], "layer": 4}})
    prefab("grenade", {"Transform": {}, "Model": {"asset": "model.grenade"},
                       "RigidBody": {"type": "DYNAMIC", "shape": "SPHERE", "radius": .06, "mass": .5, "bounce": .3, "friction": .9, "angularDamping": .8,
                                     "linearDamping": .1, "fast": True, "layer": 5, "mask": 1}})
    prefab("case", {"Transform": {}, "Model": {"asset": "model.case"}})
    blast = {"push": 420, "upward": .35, "coverShare": .1, "effect": "effect.blast", "sound": "sfx.blast", "shake": .5}
    text("explosions/grenade.explosion.json", {"radius": 5.5, "damage": 140, **blast})
    text("explosions/drum.explosion.json", {"radius": 4.5, "damage": 100, **blast})


if __name__ == "__main__":
    animations()
    ragdoll()
    guns()
    people()
