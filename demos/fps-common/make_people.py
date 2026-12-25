"""Makes the shooters' people (F3-164): armoured, with helmet and mask, on the skeleton and with the clips of KayKit's dummy
(CC0, demos/demo-fps/core/assets/models). The bones get the lengths of a grown-up of 1.8 m, and clips for crouching are
worked out from the others. Run it with Blender:
blender --background --python demos/fps-common/make_people.py [-- picture-folder]

person-<kind>.glb   the bone "grip.r" is where a weapon of make_weapons.py is held: attach it there without offset
It also prints where the left hand holds a rifle, for AimBody.second and secondTurn.
"""
import math
import random
import sys
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).parent))
import bpy  # noqa: E402
import make_weapons as w  # noqa: E402
import shapes as s  # noqa: E402
from mathutils import Matrix, Quaternion, Vector  # noqa: E402

HERE = Path(__file__).parent
DUMMY = HERE.parent / "demo-fps/core/assets/models/dummy.glb"
OUT = HERE / "core/assets/models/people"

# Where the bones are at rest: x to the left, y up, z to the front.
HIP, SHOULDER = .095, .185
JOINTS = {
    "root": (0, 0, 0), "hips": (0, .97, 0), "spine": (0, 1.08, 0), "chest": (0, 1.27, 0), "head": (0, 1.55, .0),
    "upperarm": (SHOULDER, 1.45, -.015), "lowerarm": (.475, 1.45, -.03), "wrist": (.735, 1.45, -.015),
    "hand": (.765, 1.45, -.015), "handslot": (.82, 1.41, -.015),
    "upperleg": (HIP, .93, 0), "lowerleg": (HIP, .50, .012), "foot": (HIP, .09, -.025), "toes": (HIP, .025, .11),
}
ENDS = {"root": (0, .3, 0), "hips": (0, 1.08, 0), "spine": (0, 1.27, 0), "chest": (0, 1.5, 0), "head": (0, 1.8, 0),
        "hand": (.85, 1.45, -.015), "handslot": (.82, 1.41, .1), "toes": (HIP, .025, .2)}
CLIPS = {"Idle", "Walking_A", "Walking_Backwards", "Running_A", "Running_Strafe_Left", "Running_Strafe_Right", "Jump_Start",
         "Jump_Idle", "Jump_Land", "Hit_A", "Hit_B", "Throw", "Death_A", "Interact", "2H_Ranged_Aiming",
         "2H_Ranged_Shooting", "2H_Ranged_Reload", "1H_Ranged_Reload", "Dodge_Left", "Dodge_Right", "Lie_Idle"}


def side_of(name):
    return (name[:-2], 1 if name.endswith(".l") else -1) if name[-2:] in (".l", ".r") else (name, 0)


def joint(name, table=JOINTS):
    base, way = side_of(name)
    x, y, z = table[base]
    return Vector((x * (way or 1), y, z))


def curves(action):
    for layer in action.layers:
        for strip in layer.strips:
            for bag in strip.channelbags:
                yield bag


def skeleton():
    """The dummy's armature with a grown-up's lengths; its clips keep their angles, the hips move as much more."""
    bpy.ops.import_scene.gltf(filepath=str(DUMMY))
    rig = next(o for o in bpy.data.objects if o.type == "ARMATURE")
    for o in list(bpy.data.objects):
        if o.type != "ARMATURE":
            bpy.data.objects.remove(o)
    rig.animation_data_clear()
    old = {b.name: b.head_local.copy() for b in rig.data.bones}
    longer = (JOINTS["upperleg"][1] - JOINTS["foot"][1]) / (old["upperleg.l"].z - old["foot.l"].z)
    s.select([rig])
    bpy.ops.object.mode_set(mode="EDIT")
    bones = rig.data.edit_bones
    for b in list(bones):
        if "IK" in b.name or b.name.startswith("control"):
            bones.remove(b)
    rolls = {b.name: b.z_axis.copy() for b in bones}
    for b in bones:
        b.use_connect = False
    for b in bones:
        base, _ = side_of(b.name)
        b.head = s.there(joint(b.name))
        if base in ENDS:
            b.tail = s.there(joint(b.name, ENDS))
        else:
            after = {"upperarm": "lowerarm", "lowerarm": "wrist", "wrist": "hand", "upperleg": "lowerleg",
                     "lowerleg": "foot", "foot": "toes"}[base]
            b.tail = s.there(joint(after + b.name[-2:]))
        b.align_roll(rolls[b.name])
    grip = bones.new("grip.r")
    grip.parent = bones["hand.r"]
    grip.head = s.there(GRIP @ Vector((0, 0, 0)))
    grip.tail = s.there(GRIP @ Vector((0, .1, 0)))
    grip.align_roll(s.there(GRIP.to_3x3() @ Vector((0, 0, 1))))
    bpy.ops.object.mode_set(mode="OBJECT")
    for action in list(bpy.data.actions):
        if action.name not in CLIPS:
            bpy.data.actions.remove(action)
            continue
        for bag in curves(action):
            for c in list(bag.fcurves):
                bone = c.data_path.split('"')[1] if '"' in c.data_path else ""
                if bone not in rig.data.bones or c.data_path.endswith("scale") \
                        or c.data_path.endswith("location") and bone not in ("hips", "root"):
                    bag.fcurves.remove(c)
                elif c.data_path.endswith("location"):
                    for k in c.keyframe_points:
                        k.co.y *= longer
                        k.handle_left.y *= longer
                        k.handle_right.y *= longer
    print(f"legs {longer:.2f} times as long")
    return rig


# From a weapon's space to the hand of the T-pose: its front goes out along the arm, its top to the front.
def grip_matrix():
    turn = Matrix(((0, 0, -1), (-1, 0, 0), (0, 1, 0)))   # rows: x y z of the body, columns: x y z of the weapon
    wrist = Vector((-.015, -.066, -.135))
    return Matrix.Translation(joint("wrist.r") + Vector((.012, 0, 0)) - turn @ wrist) @ turn.to_4x4()


GRIP = grip_matrix()


def left_matrix():
    """The same for the left hand, as it holds the rifle's guard from below."""
    out = Vector((-.37, .42, .83)).normalized()
    palm = Vector((0, 1, 0))
    palm = (palm - out * palm.dot(out)).normalized()
    here = Matrix((out, palm, out.cross(palm))).transposed()
    there = Matrix((Vector((1, 0, 0)), Vector((0, -1, 0)), Vector((1, 0, 0)).cross(Vector((0, -1, 0))))).transposed()
    turn = there @ here.transposed()
    wrist = Vector((.04, -.024 - .02, .2))
    return Matrix.Translation(joint("wrist.l") - Vector((.012, 0, 0)) - turn @ wrist) @ turn.to_4x4()


LEFT = left_matrix()


def through(objects, matrix):
    """Moves objects by a matrix of the game's axes."""
    axes = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))
    for o in objects:
        o.data.transform(axes @ matrix @ axes.inverted())
    return objects


def chain(bones, soft=.05):
    """Weights along a limb: each bone from its joint to the next, blended round the joints."""
    points = [joint(b) for b in bones] + [joint(bones[-1], ENDS) if side_of(bones[-1])[0] in ENDS else None]

    def weights(p):
        p = Vector(p)
        share = {bones[0]: 1.0}
        for i in range(1, len(bones)):
            before = (points[i] - points[i - 1]).normalized()
            after = ((points[i + 1] or points[i] + before) - points[i]).normalized()
            t = (p - points[i]).dot((before + after).normalized()) / soft / 2 + .5
            t = min(1, max(0, t))
            t = t * t * (3 - 2 * t)
            share = {b: v * (1 - t) for b, v in share.items()}
            share[bones[i]] = t
        return share
    return weights


def cloth_tube(name, points, radii, mat, folds, seed, squash=1.0, steps=26):
    """A sleeve or leg with folds where it bends."""
    rnd = random.Random(seed)
    pts, rad = [], []
    parts = len(points) - 1
    for i in range(steps * parts + 1):
        t = i / steps
        k = min(int(t), parts - 1)
        u = t - k
        pts.append(tuple(Vector(points[k]).lerp(Vector(points[k + 1]), u)))
        r = radii[k] * (1 - u) + radii[k + 1] * u
        f = sum(a * math.exp(-((t - at) / wide) ** 2) for at, wide, a in folds)
        rad.append(r + .0045 * f * math.sin(i * 1.9 + rnd.random() * 1.4) + .0012 * rnd.random())
    return s.tube(name, pts, rad, mat, 18, squash)


class Look:
    """What differs between the kinds of people."""

    def __init__(self, cloth, armour, accent, visor, bulk=0.0, pack=False, hood=False):
        self.cloth, self.armour, self.accent, self.visor = cloth, armour, accent, visor
        self.bulk, self.pack, self.hood = bulk, pack, hood


KINDS = {
    "player": Look("cloth_player", "armour_player", "accent_player", "visor_player", 0, True),
    "guard": Look("cloth_guard", "armour_guard", "accent_guard", "visor_guard"),
    "scout": Look("cloth_scout", "armour_guard", "accent_guard", "visor_guard", -.004, False, True),
    "heavy": Look("cloth_guard", "armour_heavy", "accent_guard", "visor_guard", .022),
}


def body(look):
    """[(object, weights)] of a person in the T-pose."""
    out = []
    k = look.bulk
    trunk = chain(["hips", "spine", "chest"], .06)
    rings = [(0, .885, .125, .1), (0, .95, .158, .118), (0, 1.02, .152, .112), (0, 1.12, .142, .105), (0, 1.25, .165, .118),
             (0, 1.36, .182, .124), (0, 1.44, .17, .108), (0, 1.5, .1, .08), (0, 1.55, .062, .062)]
    v, f = [], []
    n = 28
    for i, (_, y, a, b) in enumerate(rings):
        for j in range(n):
            t = 2 * math.pi * j / n
            x, z = math.cos(t), math.sin(t)
            q = (abs(x) ** 2.6 + abs(z) ** 2.6) ** (-1 / 2.6)
            v.append((x * q * (a + k), y, z * q * (b + k) - .008))
    for i in range(len(rings) - 1):
        for j in range(n):
            f.append((i * n + j, i * n + (j + 1) % n, (i + 1) * n + (j + 1) % n, (i + 1) * n + j))
    f += [tuple(range(n)), tuple(range(len(v) - n, len(v)))]
    trunk_mesh = s.made("trunk", v, f, look.cloth)
    s.modified(trunk_mesh, "SUBSURF", levels=1, render_levels=1)
    out.append((trunk_mesh, trunk))

    def put(o, bone):
        out.append((o, bone))
    # ---- vest: plates front and back, straps, a belt with pouches ----
    front = [(-.105, 1.12), (.105, 1.12), (.118, 1.16), (.118, 1.33), (.085, 1.415), (-.085, 1.415), (-.118, 1.33), (-.118, 1.16)]

    def plate(z, deep, grow=0.0, mat=look.armour):
        pts = [(x * (1 + grow), 1.27 + (y - 1.27) * (1 + grow)) for x, y in front]
        m = len(pts)

        def bent(x):
            return -abs(x) ** 2 * 2.2
        way = 1 if deep > 0 else -1
        v = [(x, y, z + bent(x) * way) for x, y in pts] + [(x * .93, y, z + deep + bent(x) * way) for x, y in pts]
        return s.made("plate", v, [tuple(range(m)), tuple(range(m, 2 * m))] + [(i, (i + 1) % m, m + (i + 1) % m, m + i)
                                                                              for i in range(m)], mat, .008, 3)
    put(plate(.122 + k, .034), "chest")
    put(plate(-.138 - k, -.03, .04), "chest")
    out.append((s.tube("band", [(0, 1.14, -.008), (0, 1.19, -.008), (0, 1.24, -.008)], [(v + k) * .78 for v in (.172, .177, .18)],
                       "web", 30, 1.28, False), trunk))
    for x in (-1, 1):
        put(s.tube("strap", [(x * .085, 1.4, .125 + k), (x * .1, 1.485, .055), (x * .1, 1.5, -.03), (x * .09, 1.42, -.145 - k)],
                   [.021] * 4, "web", 12, .6), "chest")
        put(s.box("sidebag", (x * .178 + k * x - .022, 1.09, -.06), (x * .178 + k * x + .022, 1.2, .05), "web", .008, 2), "spine")
    for i in range(3):
        x = (i - 1) * .07
        put(s.box("pouch", (x - .03, 1.125, .148 + k), (x + .03, 1.225, .186 + k), "web", .007, 2), "chest")
        put(s.box("flap", (x - .031, 1.2, .15 + k), (x + .031, 1.232, .192 + k), look.cloth, .005, 2), "chest")
    put(s.box("radio", (.058, 1.3, .148 + k), (.1, 1.39, .178 + k), "gun_plastic", .004), "chest")
    put(s.tube("aerial", [(.09, 1.38, .16), (.096, 1.52, .12), (.1, 1.62, .06)], [.0035, .003, .002], "gun_plastic", 6), "chest")
    put(s.box("badge", (-.1, 1.335, .152 + k), (-.045, 1.375, .16 + k), look.accent, .002), "chest")
    if look.pack:
        put(s.box("pack", (-.13, 1.12, -.29), (.13, 1.44, -.17), look.cloth, .03, 3), "chest")
        put(s.box("roll", (-.14, 1.06, -.27), (.14, 1.13, -.19), "web", .03, 3), "spine")
        put(s.box("sign", (-.05, 1.3, -.297), (.05, 1.36, -.288), look.accent, .002), "chest")
    out.append((s.tube("belt", [(0, .985, -.006), (0, 1.03, -.006)], [(.172 + k) * .78, (.17 + k) * .78], "web", 30, 1.28, False),
                "hips"))
    for x, z, turn in ((.17, .03, 0), (.165, -.07, 0), (-.175, -.06, 0), (.06, -.13, 1), (-.06, -.13, 1)):
        a, b = (.022, .04) if not turn else (.045, .022)
        put(s.box("bag", (x - a, .935, z - b), (x + a, 1.03, z + b), "web", .007, 2), "hips")
    # ---- arms and legs ----
    for sign, end in ((1, ".l"), (-1, ".r")):
        def at(name, dx=0.0, dy=0.0, dz=0.0, e=end, q=sign):
            p = joint(name + e)
            return p.x + dx * q, p.y + dy, p.z + dz
        limb = chain([b + end for b in ("upperarm", "lowerarm", "wrist")], .045)

        def shoulder(p, limb=limb, q=sign, e=end):
            share = limb(p)
            t = min(1, max(0, (p[0] * q - SHOULDER + .06) / .09))
            return {**{b: v * t for b, v in share.items()}, "chest": 1 - t}
        out.append((cloth_tube("sleeve", [at("upperarm", -.055, -.005), at("upperarm", .05), at("lowerarm"), at("wrist", .012)],
                               [.078 + k, .068 + k, .051 + k * .6, .036], look.cloth,
                               ((1.95, .22, 1.2), (2.85, .18, 1), (1.0, .3, .6)), 11), shoulder))
        put(s.lathe("cuff", at("wrist", -.03), (sign, 0, 0), [(0, .035), (.004, .038), (.032, .038), (.036, .033)], look.cloth,
                    20, .002), "lowerarm" + end)
        pad = s.made("shoulderpad", *dome((.11, .062, .085), 5, 14), look.armour)
        s.modified(pad, "SOLIDIFY", thickness=.01, offset=1)
        put(s.moved([pad], at("upperarm", .045, .022))[0], "upperarm" + end)
        if k > 0:
            put(s.lathe("armplate", at("upperarm", .1), (sign, 0, 0), [(0, .078), (.006, .086), (.15, .078), (.156, .07)],
                        look.armour, 10, .004), "upperarm" + end)
            put(s.lathe("armplate2", at("lowerarm", .05), (sign, 0, 0), [(0, .064), (.006, .07), (.16, .056), (.166, .05)],
                        look.armour, 10, .004), "lowerarm" + end)
        pad = s.box("elbowpad", (-.05, -.045, -.022), (.05, .045, .006), look.armour, .015, 3)
        put(s.moved([pad], at("lowerarm", 0, 0, -.05))[0], "lowerarm" + end)
        leg = chain(["hips"] + [b + end for b in ("upperleg", "lowerleg", "foot")], .06)

        def hip(p, leg=leg, e=end):
            share = leg(p)
            t = min(1, max(0, (JOINTS["upperleg"][1] + .03 - p[1]) / .12))
            rest = sum(v for b, v in share.items() if b != "hips") or 1
            return {**{b: v / rest * t for b, v in share.items() if b != "hips"}, "hips": 1 - t}
        out.append((cloth_tube("leg", [at("upperleg", -.005, .02), at("upperleg", .012, -.16, .004), at("lowerleg", .004, .02, .008),
                                       at("lowerleg", .004, -.16, -.014), at("foot", 0, .05)],
                               [.098 + k, .088 + k, .066 + k * .7, .066 + k * .5, .05], look.cloth,
                               ((.4, .3, .7), (2.0, .3, 1.3), (3.75, .3, 1.4)), 12, 1.0, 16), hip))
        pad = s.box("kneepad", (-.052, -.075, -.012), (.052, .07, .022), look.armour, .018, 3)
        put(s.moved([pad], at("lowerleg", .003, .0, .066 + k * .7))[0], "lowerleg" + end)
        put(s.lathe("kneeband", at("lowerleg", .003, -.04, .0), (0, 1, 0), [(0, .07 + k * .7), (.002, .0725 + k * .7), (.022, .0725 + k * .7),
                    (.024, .07 + k * .7)], "web", 22), "lowerleg" + end)
        if k > 0:
            put(s.box("shin", (at("lowerleg")[0] - .055, .16, .045), (at("lowerleg")[0] + .055, .4, .09), look.armour, .02, 3),
                "lowerleg" + end)
            put(s.box("thigh", (at("lowerleg")[0] - .07, .6, .06), (at("lowerleg")[0] + .07, .84, .115), look.armour, .02, 3),
                "upperleg" + end)
        bx = at("foot")[0]
        put(s.lathe("shaft", (bx, .06, -.028), (0, 1, 0), [(0, .053), (.09, .05), (.15, .057), (.158, .053)], "boot", 22, .003),
            "foot" + end)
        shoe = [(-.085, .012), (-.09, .07), (-.06, .115), (.0, .118), (.06, .085), (.12, .066), (.165, .05), (.172, .025), (.165, .012)]
        sole = [(-.092, 0), (-.094, .018), (.172, .018), (.18, .012), (.172, .0)]

        def foot(p, e=end):
            t = min(1, max(0, (p[2] - .075) / .05))
            return {"foot" + e: 1 - t, "toes" + e: t}
        upper = s.side("shoe", shoe, .041, "boot", .018, 3, bx)
        s.modified(upper, "SUBSURF", levels=1, render_levels=1)
        out.append((upper, foot))
        out.append((s.side("sole", sole, .049, "sole", .004, 2, bx), foot))
    hand = through(w.right_hand(), GRIP)
    out += [(o, "hand.r") for o in hand]
    hand = through(w.left_hand(.05, .285, .029), LEFT)
    out += [(o, "hand.l") for o in hand]
    if k == 0 and look.pack:   # a holster
        put(s.box("holster", (-.2, .76, -.035), (-.165, .92, .035), "web", .008, 2), "upperleg.r")
    out += head(look)
    return out


def dome(size, rings, count, low=0.0):
    """The upper half of a ball and a bit more, open below."""
    v, f = [(0, size[1], 0)], []
    for i in range(1, rings + 1):
        a = (math.pi / 2 + low) * i / rings
        for j in range(count):
            t = 2 * math.pi * j / count
            v.append((math.sin(a) * math.cos(t) * size[0], math.cos(a) * size[1], math.sin(a) * math.sin(t) * size[2]))
    for j in range(count):
        f.append((0, 1 + j, 1 + (j + 1) % count))
        for i in range(rings - 1):
            f.append((1 + i * count + j, 1 + (i + 1) * count + j, 1 + (i + 1) * count + (j + 1) % count, 1 + i * count + (j + 1) % count))
    return v, f


def head(look):
    out = []
    y = 1.665

    def put(o):
        out.append((o, "head"))
    put(s.moved([s.tube("skull", [(0, -.085, .012), (0, -.03, .012), (0, .045, .0)], [.078, .098, .1], "hood", 24, .86)], (0, y, 0))[0])
    out.append((s.tube("neck", [(0, 1.49, -.012), (0, 1.55, -.008), (0, 1.6, 0)], [.07, .062, .066], "hood", 20),
                chain(["chest", "head"], .05)))
    # goggles right across the face, and a mask with two filters
    n = 15
    v = []
    for up, off in ((-.03, .0), (.034, .0), (.034, .016), (-.03, .016)):
        for i in range(n):
            a = math.radians(-68 + 136 * i / (n - 1))
            nose = .012 * math.exp(-(a / .16) ** 2) if up < 0 else 0
            v.append((math.sin(a) * (.094 + off), up + nose, math.cos(a) * (.108 + off) - .002))
    f = [(r * n + i, r * n + i + 1, ((r + 1) % 4) * n + i + 1, ((r + 1) % 4) * n + i) for r in range(4) for i in range(n - 1)]
    f += [(0, n, 2 * n, 3 * n), (n - 1, 4 * n - 1, 3 * n - 1, 2 * n - 1)]
    put(s.moved([s.made("frame", v, f, "gun_plastic", .004, 2)], (0, y + .012, 0))[0])
    v2 = []
    for up in (-.021, .025):
        for i in range(n):
            a = math.radians(-60 + 120 * i / (n - 1))
            nose = .012 * math.exp(-(a / .16) ** 2) if up < 0 else 0
            v2.append((math.sin(a) * .1125, up + nose, math.cos(a) * .1265 - .002))
    glass = s.made("glass", v2, [(i, i + 1, n + i + 1, n + i) for i in range(n - 1)], look.visor)
    s.facing(glass, (0, 0, 1))
    put(s.moved([glass], (0, y + .012, 0))[0])
    put(s.moved([s.tube("mask", [(0, -.03, .085), (0, -.055, .1), (0, -.085, .085)], [.034, .043, .036], "gun_plastic", 18)], (0, y, 0))[0])
    for x in (-1, 1):
        put(s.lathe("filter", (x * .04, y - .066, .088), (x * .78, -.25, .55), [(0, .02), (.008, .025), (.03, .025), (.034, .021)],
                    "gun_plastic", 18, .002))
    if look.hood:
        o = s.made("hoodie", *dome((.115, .128, .13), 9, 26, .5), look.cloth)
        s.modified(o, "SOLIDIFY", thickness=.008, offset=1)
        put(s.moved([o], (0, y + .015, -.022))[0])
        return out
    big = .0 if look.bulk <= 0 else .008
    o = s.made("helmet", *dome((.118 + big, .122 + big, .14 + big), 11, 32, .16), look.armour)
    for v in o.data.vertices:   # higher over the face than at the neck
        if v.co.z < .02 and -v.co.y > 0:
            v.co.z = max(v.co.z, .02 - (.02 - v.co.z) * (1 - min(1, -v.co.y / .08)))
        elif v.co.z < .02 and -v.co.y < -.02:
            v.co.z -= min(1, (-.02 + v.co.y) / .06) * .03
    s.modified(o, "SOLIDIFY", thickness=.009, offset=1)
    s.modified(o, "BEVEL", width=.002, segments=2, limit_method="ANGLE")
    put(s.moved([o], (0, y + .035, -.006))[0])
    put(s.box("mount", (-.019, y + .085, .115 + big), (.019, y + .12, .142 + big), "gun_plastic", .004))
    for x in (-1, 1):
        put(s.box("rail", (x * (.129 + big) - .005, y + .03, -.055), (x * (.129 + big) + .005, y + .05, .045), "gun_plastic", .003))
        put(s.lathe("ear", (x * .1, y - .012, -.008), (x, 0, 0), [(0, .037), (.018, .037), (.026, .03)], "gun_plastic", 20, .003))
    put(s.box("mark", (-.022, y + .118, -.135 - big), (.022, y + .128, -.095 - big), look.accent, .003))
    if look.bulk > 0:   # a face shield of steel
        put(s.moved([s.box("jaw", (-.075, -.115, .075), (.075, -.045, .125), look.armour, .02, 3)], (0, y, 0))[0])
    return out


# ---- clips that the dummy lacks ----

def solve(a, target, first, second, knee):
    """Where the knee is."""
    way = target - a
    d = min(max(way.length, abs(first - second) + 1e-4), (first + second) * .9995)
    n = way.normalized()
    along = (d * d + first * first - second * second) / (2 * d)
    out = (knee - n * knee.dot(n)).normalized()
    return a + n * along + out * math.sqrt(max(0, first * first - along * along)), a + n * d


def aim_bone(pb, head, tail, upd):
    """Turns a bone, the shortest way, so that it goes from its place to the tail."""
    m = pb.matrix.copy()
    turn = (m.to_3x3() @ Vector((0, 1, 0))).rotation_difference((tail - head).normalized())
    pb.matrix = Matrix.Translation(head) @ turn.to_matrix().to_4x4() @ m.to_3x3().to_4x4()
    upd()


def lowered(rig, source, name, down, lean, feet=None, frames=None):
    """A clip with the hips so much lower and the back bent; the feet stay where the source has them or are put down."""
    scene, layer = bpy.context.scene, bpy.context.view_layer
    base = bpy.data.actions[source]
    rig.animation_data_create()
    first, last = (int(round(v)) for v in base.frame_range)
    count = frames or last - first
    poses = []
    pb = rig.pose.bones
    use(rig, base)
    for i in range(count + 1):
        scene.frame_set(first + (i if frames is None else round(i * (last - first) / count)))
        layer.update()
        start = {b.name: b.matrix.copy() for b in pb}
        hips = start["hips"].copy()
        hips.translation = hips.translation + Vector((0, 0, -down))
        pb["hips"].matrix = Matrix.Translation(hips.translation) @ Matrix.Rotation(math.radians(lean * .35), 4, "X") @ hips.to_3x3().to_4x4()
        layer.update()
        for b in ("spine", "chest"):
            m = pb[b].matrix.copy()
            pb[b].matrix = Matrix.Translation(m.translation) @ Matrix.Rotation(math.radians(lean * .32), 4, "X") @ m.to_3x3().to_4x4()
            layer.update()
        m = pb["head"].matrix.copy()
        pb["head"].matrix = Matrix.Translation(m.translation) @ start["head"].to_3x3().to_4x4()
        layer.update()
        for e in (".l", ".r"):
            ankle = start["foot" + e].translation.copy()
            foot = start["foot" + e].to_3x3()
            pitch = 0
            if feet:
                x, y, z, pitch = feet[e]
                ankle = s.there((x, y, z))
                foot = Matrix.Rotation(math.radians(pitch), 3, "X") @ rig.data.bones["foot" + e].matrix_local.to_3x3()
            hip = pb["upperleg" + e].matrix.translation.copy()
            l1, l2 = rig.data.bones["upperleg" + e].length, rig.data.bones["lowerleg" + e].length
            q = 1 if e == ".l" else -1
            knee, end = solve(hip, ankle, l1, l2, s.there((q * .35, .1, 1)))
            aim_bone(pb["upperleg" + e], hip, knee, layer.update)
            aim_bone(pb["lowerleg" + e], knee, end, layer.update)
            pb["foot" + e].matrix = Matrix.Translation(end) @ foot.to_4x4()
            layer.update()
            if feet:   # the toes stay flat
                m = pb["toes" + e].matrix.copy()
                pb["toes" + e].matrix = Matrix.Translation(m.translation) @ rig.data.bones["toes" + e].matrix_local.to_3x3().to_4x4()
                layer.update()
        poses.append({b.name: (b.location.copy(), b.rotation_quaternion.copy()) for b in pb})
    action = bpy.data.actions.new(name)
    rig.animation_data.action = action
    for i, pose in enumerate(poses):
        for b in pb:
            b.location, b.rotation_quaternion = pose[b.name]
            b.keyframe_insert("rotation_quaternion", frame=i)
            if b.name == "hips":
                b.keyframe_insert("location", frame=i)
    rig.animation_data.action = None


def use(rig, action):
    rig.animation_data.action = action
    if action.slots:
        rig.animation_data.action_slot = action.slots[0]


def reset(rig):
    for b in rig.pose.bones:
        b.rotation_mode = "QUATERNION"
        b.location = (0, 0, 0)
        b.rotation_quaternion = (1, 0, 0, 0)
        b.scale = (1, 1, 1)
    bpy.context.view_layer.update()


def materials():
    w.materials()
    for name, color in (("cloth_player", (.09, .11, .15)), ("cloth_guard", (.12, .125, .09)), ("cloth_scout", (.17, .14, .1)),
                        ("armour_player", (.05, .06, .08)), ("armour_guard", (.07, .075, .06)), ("armour_heavy", (.09, .09, .095)),
                        ("accent_player", (.9, .35, .05)), ("accent_guard", (.6, .04, .03)), ("web", (.05, .05, .045)),
                        ("visor_player", (.02, .05, .09)), ("visor_guard", (.12, .02, .01)), ("hood", (.02, .02, .022)),
                        ("boot", (.03, .025, .02)), ("sole", (.01, .01, .01))):
        s.material(name, color, .0, .2 if name.startswith("visor") else .75)


def person(kind, look, pictures):
    s.clear()
    materials()
    rig = skeleton()
    reset(rig)
    groups = {}
    for o, weights in body(look):
        s.finished(o)
        s.hold(o, rig, weights)
        groups.setdefault(o.data.materials[0].name, []).append(o)
    for part, objects in groups.items():
        s.joined(part, objects)
    rig.animation_data_create()
    lowered(rig, "Idle", "Crouch_Idle", .43, 22, {".l": (.15, .09, .2, 0), ".r": (-.13, .13, -.27, 38)}, 24)
    lowered(rig, "Walking_A", "Crouch_Walk", .34, 26)
    lowered(rig, "Walking_Backwards", "Crouch_Back", .34, 24)
    if pictures:
        for name, clip, at, eye, target in (
                ("t", None, 0, (1.2, 1.6, 2.6), (0, 1.0, 0)), ("back", None, 0, (-1.0, 1.7, -2.6), (0, 1.0, 0)),
                ("walk", "Walking_A", 6, (2.2, 1.4, 1.6), (0, .95, 0)), ("run", "Running_A", 4, (2.4, 1.4, 1.2), (0, .95, 0)),
                ("crouch", "Crouch_Idle", 3, (2.2, 1.2, 1.6), (0, .6, 0)), ("sneak", "Crouch_Walk", 8, (2.4, 1.2, 1.2), (0, .6, 0)),
                ("aim", "2H_Ranged_Aiming", 3, (1.8, 1.5, 2.0), (0, 1.0, 0)), ("face", None, 0, (.25, 1.72, .75), (0, 1.6, 0))):
            reset(rig)
            if clip:
                use(rig, bpy.data.actions[clip])
                bpy.context.scene.frame_set(at)
            else:
                rig.animation_data.action = None
            s.look(pictures / f"person-{kind}-{name}.png", eye, target, (700, 800), 45)
        rig.animation_data.action = None
        reset(rig)
    for t in list(rig.animation_data.nla_tracks):
        rig.animation_data.nla_tracks.remove(t)
    for action in sorted(bpy.data.actions, key=lambda a: a.name):
        track = rig.animation_data.nla_tracks.new()
        track.name = action.name
        strip = track.strips.new(action.name, int(action.frame_range[0]), action)
        if action.slots:
            strip.action_slot = action.slots[0]
    s.export(OUT / f"person-{kind}.glb", True)


def hold_numbers():
    """The left hand's bone in the rifle's space, for AimBody."""
    bone = Matrix(((1, 0, 0), (0, 0, 1), (0, -1, 0))) @ bpy.data.objects[0].data.bones["hand.l"].matrix_local.to_3x3() \
        if bpy.data.objects[0].type == "ARMATURE" else None
    rig = next(o for o in bpy.data.objects if o.type == "ARMATURE")
    bone = Matrix(((1, 0, 0), (0, 0, 1), (0, -1, 0))) @ rig.data.bones["hand.l"].matrix_local.to_3x3()
    back = LEFT.inverted()
    at = back @ joint("hand.l")
    q = (back.to_3x3() @ bone).to_quaternion()
    print("made second %.4f %.4f %.4f turn %.4f %.4f %.4f %.4f (x y z w)" % (*at, q.x, q.y, q.z, q.w))


def main():
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    pictures = Path(args[0]) if args else None
    only = args[1:]
    OUT.mkdir(parents=True, exist_ok=True)
    for kind, look in KINDS.items():
        if not only or kind in only:
            person(kind, look, pictures)
    hold_numbers()


if __name__ == "__main__":
    main()
