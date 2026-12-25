"""Makes the shooters' three weapons, the gloves that hold them, and their sights (F3-163). Invented ones, no real makes.
Run it with Blender, in any folder:  blender --background --python demos/fps-common/make_weapons.py [-- picture-folder]

held-<weapon>-<sight>.glb   seen by its holder: arms, weapon, clips; the hands follow the bones hold.r and hold.l
gun-<weapon>-<sight>.glb    the weapon alone, for the hands of people and for the ground
case.glb                    what a shot throws out
The front is +Z and the origin is at the top of the grip.
"""
import math
import random
import sys
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).parent))
import shapes as s  # noqa: E402
from mathutils import Vector  # noqa: E402

OUT = Path(__file__).parent / "core/assets/models/weapons"


def materials():
    s.material("gun_black", (.022, .023, .026), .85, .42)
    s.material("gun_worn", (.09, .092, .097), .95, .36)
    s.WORN["gun_black"] = "gun_worn"
    s.material("gun_glass", (.01, .015, .02), 0.0, .05)
    s.material("gun_steel", (.32, .33, .35), 1.0, .3)
    s.material("gun_plastic", (.03, .031, .033), 0.0, .62)
    s.material("gun_tan", (.21, .16, .1), 0.0, .66)
    s.material("gun_dark", (.004, .004, .005), 0.0, .9)
    s.material("gun_brass", (.62, .42, .16), 1.0, .32)
    s.material("glove", (.035, .036, .04), 0.0, .8)
    s.material("glove_pad", (.012, .012, .014), 0.0, .55)
    s.material("sleeve", (.12, .135, .11), 0.0, .9)
    s.material("sight_dot", (.2, .3, .3), 0.0, .1)
    s.material("sight_scope", (.02, .02, .03), 0.0, .1)


def rail(z0, z1, y, mat="gun_black"):
    """A rail with teeth."""
    out = [s.box("rail", (-.0078, y - .004, z0), (.0078, y + .001, z1), mat, .0004, 1)]
    z = z0 + .003
    while z + .006 < z1:
        out.append(s.side("tooth", [(z, y), (z + .0055, y), (z + .0055, y + .0045), (z, y + .0045)], .0106, mat, .0006, 1))
        z += .01
    return out


def grip(mat):
    out = [s.side("grip", [(-.048, -.012), (.004, -.012), (.0, -.045), (-.012, -.075), (-.018, -.108), (-.066, -.112),
                           (-.058, -.07), (-.046, -.04)], .0145, mat, .006, 3)]
    for i in range(6):   # grooves at its back
        y = -.045 - i * .009
        out.append(s.box("groove", (-.0152, y, -.04 - i * .003), (.0152, y + .0028, -.018 - i * .003), "gun_dark", .0006, 1))
    return out


def trigger():
    guard = s.tube("guard", [(0, -.012, .004), (0, -.034, .006), (0, -.044, .016), (0, -.045, .04), (0, -.036, .054),
                             (0, -.02, .058)], [.0028] * 6, "gun_black", 8)
    pull = s.tube("trigger", [(0, -.01, .03), (0, -.02, .026), (0, -.031, .031)], [.0026, .0026, .002], "gun_steel", 8)
    return [guard, pull]


def bolts(places, r=.0032):
    """Screw heads and pins on both sides."""
    out = []
    for x, y, z in places:
        for sign in (-1, 1):
            out.append(s.lathe("pin", (sign * (x - .002), y, z), (sign, 0, 0), [(0, r), (.0028, r), (.0031, r * .8)],
                               "gun_steel", 12))
    return out


def rifle():
    body = [
        s.side("lower", [(-.15, -.008), (-.06, -.018), (.052, -.018), (.062, -.03), (.128, -.03), (.136, -.016), (.136, .034),
                         (-.15, .034)], .0145, "gun_black", .003, 3),
        s.side("upper", [(-.152, .034), (.15, .034), (.15, .066), (.14, .071), (-.14, .071), (-.152, .064)], .0165,
               "gun_black", .004, 3),
        s.lathe("guard", (0, .05, .15), (0, 0, 1), [(0, .029), (.004, .031), (.255, .029), (.262, .026)], "gun_tan", 8, .003,
                turn=math.pi / 8),
        s.lathe("barrel", (0, .05, .40), (0, 0, 1), [(0, .0105), (.09, .0095), (.09, .0085), (.17, .0085)], "gun_steel", 24),
        s.lathe("brake", (0, .05, .555), (0, 0, 1), [(0, .0115), (.002, .0128), (.012, .0128), (.014, .011), (.018, .011),
                (.02, .0128), (.03, .0128), (.032, .011), (.036, .011), (.038, .0128), (.052, .0128), (.054, .0115),
                (.054, .006), (.02, .006)], "gun_black", 24),
        s.box("gas", (-.009, .056, .415), (.009, .078, .445), "gun_black", .003),
        s.lathe("tube", (0, .046, -.15), (0, 0, -1), [(0, .0155), (.02, .0155), (.02, .0138), (.13, .0138)], "gun_black", 24),
        s.side("stock", [(-.2, .067), (-.33, .071), (-.352, .066), (-.352, -.062), (-.335, -.066), (-.318, -.05),
                         (-.296, .008), (-.2, .022)], .0165, "gun_tan", .006, 3),
        s.side("pad", [(-.352, .068), (-.366, .064), (-.37, 0), (-.366, -.066), (-.352, -.066)], .0175, "gun_plastic", .004),
        s.side("hole", [(-.22, .032), (-.29, .026), (-.312, -.02), (-.318, -.02), (-.3, .034), (-.23, .042)], .0168,
               "gun_dark", .002),
        s.box("port", (-.0172, .04, .018), (-.0155, .06, .078), "gun_dark", .001),
        s.side("deflector", [(.004, .044), (.014, .04), (.014, .062), (.004, .06)], .004, "gun_black", .002, 2, -.0185),
        s.box("release", (-.0175, -.004, .046), (-.0145, .008, .058), "gun_steel", .001),
        s.side("lever", [(-.052, .006), (-.02, .002), (-.02, .007), (-.05, .012)], .003, "gun_steel", .001, 2, .0168),
        s.box("well", (-.0165, -.036, .06), (.0165, -.012, .132), "gun_black", .003),
    ]
    for i in range(6):   # openings of the hand guard
        z = .175 + i * .036
        for sign in (-1, 1):
            body.append(s.side("slot", [(z, .044), (z + .004, .04), (z + .02, .04), (z + .024, .044), (z + .024, .056),
                                        (z + .02, .06), (z + .004, .06), (z, .056)], .0016, "gun_dark", .0006, 1,
                               sign * .0282))
        body.append(s.box("under", (-.0085, .0195, z + .002), (.0085, .0225, z + .018), "gun_dark", .0006, 1))
    body += rail(-.14, .40, .0745) + grip("gun_plastic") + trigger()
    body += bolts([(.0148, .02, -.08), (.0148, .022, .05), (.0148, .004, -.02), (.017, -.03, -.335)])
    curve = [(.066, -.012), (.122, -.012), (.127, -.07), (.138, -.125), (.152, -.172), (.1, -.19), (.082, -.132), (.071, -.07)]
    mag = [s.side("mag", curve, .0115, "gun_plastic", .003, 3)]
    for i in range(4):
        y = -.06 - i * .026
        z = .075 + i * i * .0035
        mag.append(s.side("rib", [(z + .004, y), (z + .044 + i * .001, y + .004), (z + .045 + i * .001, y - .002), (z + .005, y - .006)],
                          .0126, "gun_plastic", .0012, 1))
    mag.append(s.side("foot", [(.098, -.186), (.154, -.168), (.158, -.176), (.099, -.196)], .0135, "gun_black", .002))
    mag.append(s.lathe("round", (0, -.007, .072), (0, 0, 1), [(0, .0048), (.03, .0048), (.034, .003), (.045, .0008)],
                       "gun_brass", 12))
    bolt = [s.box("carrier", (-.0178, .043, .022), (-.0168, .0575, .074), "gun_steel", .0008),
            s.side("handle", [(-.165, .062), (-.148, .062), (-.148, .071), (-.165, .071)], .021, "gun_black", .002)]
    return body, mag, bolt


def pistol():
    body = [
        s.side("frame", [(-.05, -.012), (.0, -.014), (.06, -.014), (.066, -.008), (.138, -.006), (.14, .018), (-.052, .018)],
               .0125, "gun_plastic", .003, 3),
        s.box("under", (-.0085, -.0105, .078), (.0085, -.0055, .132), "gun_black", .001),
        s.lathe("barrel", (0, .034, .05), (0, 0, 1), [(0, .0072), (.1, .0072), (.1, .0048), (.06, .0048)], "gun_steel", 20),
        s.side("beaver", [(-.05, .004), (-.066, .01), (-.07, .016), (-.05, .018)], .011, "gun_plastic", .003),
    ]
    body += grip("gun_plastic") + trigger() + bolts([(.0128, .002, -.02), (.0128, .004, .035)], .0026)
    slide = [s.side("slide", [(-.062, .018), (.142, .018), (.148, .022), (.148, .04), (.142, .046), (-.056, .046), (-.062, .04)],
                    .0132, "gun_black", .0028, 3),
             s.box("port", (-.0138, .03, .03), (-.006, .0468, .062), "gun_dark", .001),
             s.box("rear", (-.0085, .046, -.052), (-.0028, .0525, -.045), "gun_black", .0008),
             s.box("rear", (.0028, .046, -.052), (.0085, .0525, -.045), "gun_black", .0008),
             s.box("front", (-.0016, .046, .134), (.0016, .0522, .1395), "gun_black", .0004)]
    for i in range(7):
        for sign in (-1, 1):
            z = -.052 + i * .0052
            slide.append(s.side("rib", [(z, .022), (z + .0026, .022), (z + .0036, .042), (z + .001, .042)], .0007, "gun_dark",
                                .0002, 1, sign * .0131))
    mag = [s.side("mag", [(-.044, -.03), (-.006, -.03), (-.021, -.112), (-.062, -.112)], .0105, "gun_steel", .002),
           s.side("foot", [(-.0665, -.11), (-.0165, -.108), (-.014, -.118), (-.069, -.121)], .0148, "gun_plastic", .003)]
    return body, mag, slide


def marksman():
    body = [
        s.side("stock", [(-.02, .02), (.2, .02), (.33, .024), (.335, .008), (.2, -.012), (.06, -.018), (-.01, -.014), (-.05, -.012),
                         (-.085, -.05), (-.31, -.062), (-.365, -.07), (-.372, .05), (-.29, .058), (-.17, .04), (-.09, .012)],
               .019, "gun_tan", .009, 4),
        s.side("opening", [(-.12, -.012), (-.21, .012), (-.24, .006), (-.236, -.02), (-.16, -.036)], .0195, "gun_dark", .003),
        s.side("cheek", [(-.2, .05), (-.3, .062), (-.31, .076), (-.2, .07)], .0165, "gun_plastic", .006, 3),
        s.side("pad", [(-.366, -.072), (-.388, -.07), (-.392, .0), (-.388, .054), (-.368, .054)], .0195, "gun_plastic", .005),
        s.lathe("receiver", (0, .042, -.11), (0, 0, 1), [(0, .0165), (.004, .018), (.25, .018), (.256, .0165)], "gun_black", 28),
        s.lathe("barrel", (0, .042, .14), (0, 0, 1), [(0, .0165), (.03, .0135), (.44, .0105), (.44, .009), (.46, .009)],
                "gun_black", 28),
        s.lathe("brake", (0, .042, .59), (0, 0, 1), [(0, .012), (.003, .0165), (.02, .0165), (.022, .013), (.028, .013),
                (.03, .0165), (.044, .0165), (.046, .013), (.052, .013), (.054, .0165), (.074, .0165), (.077, .015),
                (.077, .0065), (.03, .0065)], "gun_black", 28),
        s.box("port", (-.0185, .038, .0), (-.011, .056, .075), "gun_dark", .001),
        s.box("well", (-.0155, -.03, .055), (.0155, .002, .125), "gun_black", .003),
    ]
    for i in range(5):   # flutes
        for k in range(6):
            a = math.pi / 3 * k + .3
            r = .0124 - i * .0003
            z = .2 + i * .07
            body.append(s.tube("flute", [(math.cos(a) * r, .042 + math.sin(a) * r, z),
                                         (math.cos(a) * (r - .0008), .042 + math.sin(a) * (r - .0008), z + .055)],
                               [.0014, .0014], "gun_dark", 6))
    body += rail(-.1, .13, .0625) + grip("gun_tan") + trigger() + bolts([(.0195, .0, .02), (.0195, .0, .15)])
    for sign in (-1, 1):   # a folded bipod
        body.append(s.tube("leg", [(sign * .016, .012, .315), (sign * .019, .006, .2), (sign * .019, .004, .16)],
                           [.0055, .005, .0065], "gun_black", 10))
    mag = [s.side("mag", [(.06, -.012), (.12, -.012), (.12, -.082), (.062, -.09)], .0115, "gun_black", .003, 3),
           s.side("foot", [(.058, -.086), (.123, -.078), (.123, -.086), (.058, -.096)], .0135, "gun_plastic", .002),
           s.lathe("round", (0, -.007, .064), (0, 0, 1), [(0, .0056), (.034, .0056), (.039, .0035), (.052, .0008)],
                   "gun_brass", 12)]
    bolt = [s.lathe("bolt", (0, .042, -.155), (0, 0, 1), [(0, .009), (.004, .0115), (.045, .0115)], "gun_steel", 20),
            s.tube("arm", [(-.012, .038, -.092), (-.03, .026, -.09), (-.046, .012, -.092)], [.0045, .0042, .0042], "gun_steel", 10),
            s.lathe("knob", (-.043, .015, -.092), (-.75, -.66, 0), [(0, .0045), (.004, .0088), (.013, .0098), (.02, .0075),
                    (.022, .003)], "gun_plastic", 16)]
    return body, mag, bolt


def right_hand():
    """Round the grip, the finger at the trigger."""
    parts = []
    for i, y in enumerate((-.052, -.071, -.089)):
        z = -.022 + (y + .012) * .33
        r = (.0105, .0102, .0092)[i]
        parts.append(s.tube("finger", [(-.02, y, z - .022), (-.0268, y, z + .006), (-.02, y - .001, z + .0305),
                                       (.004, y - .003, z + .0385), (.0225, y - .002, z + .028), (.0265, y, z + .008)],
                            [r + .001, r + .001, r, r, r - .0008, r - .0018], "glove", 12))
    parts.append(s.tube("index", [(-.021, -.032, -.04), (-.0265, -.027, -.012), (-.0245, -.025, .012), (-.012, -.026, .0315),
                                  (.004, -.0275, .035)], [.0118, .0112, .0102, .0094, .0082], "glove", 12))
    parts.append(s.tube("palm", [(-.02, -.036, -.044), (-.019, -.06, -.052), (-.017, -.09, -.064)], [.0165, .0185, .0165], "glove"))
    parts.append(s.tube("back", [(-.006, -.03, -.0655), (-.007, -.055, -.077), (-.007, -.085, -.086)], [.017, .021, .019], "glove"))
    parts.append(s.tube("thumb", [(-.004, -.034, -.07), (.014, -.022, -.058), (.0245, -.018, -.036), (.0258, -.022, -.014),
                                  (.0255, -.025, .003)], [.0145, .0135, .0118, .0108, .0092], "glove", 12))
    parts.append(s.tube("wrist", [(-.008, -.06, -.082), (-.012, -.063, -.11), (-.015, -.066, -.132)], [.025, .0265, .029], "glove"))
    hand = s.melted("hand_r", parts, .0021, .2)
    knuckles = [s.box("pad", (-.0385, y - .0075, -.03), (-.032, y + .0065, -.012), "glove_pad", .003, 3)
                for y in (-.052, -.071, -.0885)]
    return [hand] + knuckles


def left_hand(y, z, width):
    """From below round something as wide, such as a hand guard; its middle there."""
    parts = []
    w = width
    for i in range(4):
        at = z - .034 + i * .0215
        r = (.0098, .0106, .0108, .0102)[i]
        top = y + w + (.004, .012, .012, .006)[i]
        parts.append(s.tube("finger", [(.012, y - w - .009, at), (-w * .55, y - w - .008, at), (-w - .009, y - w * .35, at + .002),
                                       (-w - .0095, y + w * .4, at + .003), (-w - .004, top, at + .004)],
                            [r + .002, r + .0012, r, r - .0005, r - .0018], "glove", 12))
    parts.append(s.tube("palm", [(.008, y - w - .014, z - .03), (.008, y - w - .014, z + .024)], [.0195, .0185], "glove"))
    parts.append(s.tube("heel", [(.024, y - w - .012, z - .036), (.022, y - w - .012, z + .012)], [.019, .017], "glove"))
    parts.append(s.tube("thumb", [(.026, y - w - .008, z - .03), (w + .013, y - w * .3, z - .012), (w + .0105, y + w * .35, z + .012),
                                  (w + .007, y + w * .8, z + .03)], [.0155, .0128, .0112, .0088], "glove", 12))
    parts.append(s.tube("wrist", [(.024, y - w - .02, z - .05), (.036, y - w - .034, z - .078), (.046, y - w - .045, z - .1)],
                        [.0235, .026, .0285], "glove"))
    hand = s.melted("hand_l", parts, .0021, .2)
    pads = [s.box("pad", (.026, y - w - .031, z - .03), (.036, y - w - .024, z + .006), "glove_pad", .003, 3)]
    return [hand] + pads


def cup_hand():
    """The left hand round the right one, on a pistol."""
    parts = []
    for i, y in enumerate((-.043, -.062, -.081, -.098)):
        z = -.022 + (y + .012) * .33
        r = (.0105, .0108, .0104, .0094)[i]
        parts.append(s.tube("finger", [(.034, y, z + .0), (.031, y, z + .03), (.012, y, z + .0535), (-.014, y, z + .054),
                                       (-.036, y, z + .036), (-.0405, y, z + .016)], [r + .0015, r + .001, r, r, r - .0006, r - .002],
                            "glove", 12))
    parts.append(s.tube("palm", [(.038, -.04, -.03), (.037, -.065, -.04), (.034, -.095, -.052)], [.0155, .0175, .016], "glove"))
    parts.append(s.tube("thumb", [(.037, -.034, -.045), (.0355, -.018, -.024), (.0305, -.008, .002), (.0265, -.007, .028)],
                        [.0145, .0125, .0112, .0088], "glove", 12))
    parts.append(s.tube("wrist", [(.035, -.066, -.052), (.042, -.075, -.085), (.05, -.082, -.112)], [.0235, .026, .0285], "glove"))
    return [s.melted("hand_l", parts, .0021, .2)]


def elbow_of(shoulder, wrist, out):
    """Where the elbow is with an upper arm of 30 and a lower one of 27 cm."""
    a, b = Vector(shoulder), Vector(wrist)
    way = b - a
    d = min(way.length, .565)
    along = (d * d + .3 ** 2 - .27 ** 2) / (2 * d)
    n = way.normalized()
    o = Vector(out)
    o = (o - n * o.dot(n)).normalized()
    return a + n * along + o * math.sqrt(max(0, .3 ** 2 - along ** 2)), a + n * d


def sleeve(name, shoulder, elbow, wrist, seed):
    """Cloth with folds, most of them at the elbow and before the cuff."""
    rnd = random.Random(seed)
    a, b, c = Vector(shoulder), Vector(elbow), Vector(wrist)
    points, radii = [], []
    n = 44
    for i in range(n + 1):
        t = i / n
        p = (a.lerp(b, t * 2) if t < .5 else b.lerp(c, t * 2 - 1))
        near = max(0, 1 - abs(t - .5) / .09)   # round the bend
        p = p.lerp(a.lerp(b, .82).lerp(b.lerp(c, .18), .5), near * .55)
        points.append(tuple(p))
        r = .058 - .024 * t
        fold = math.exp(-((t - .52) / .1) ** 2) + math.exp(-((t - .88) / .08) ** 2) + .3
        radii.append(r + .0032 * fold * math.sin(i * 1.7 + rnd.random() * 1.2) + .001 * rnd.random())
    skin = s.tube(name, points, radii, "sleeve", 22)
    s.modified(skin, "SUBSURF", levels=1, render_levels=1)
    way = c - b
    cuff = s.lathe("cuff", tuple(c - way.normalized() * .028), tuple(way), [(0, .0335), (.004, .0365), (.03, .036), (.034, .033)],
                   "sleeve", 22, .0015)
    return [skin, cuff]


def arm(side, shoulder, wrist, out, hand, clothes):
    elbow, wrist = elbow_of(shoulder, wrist, out)
    a, b, c = Vector(shoulder), elbow, wrist

    def along(p):
        p = Vector(p)
        t = min(max((p - a).dot(b - a) / (b - a).length, 0), 9) - (b - a).length
        u = (p - b).dot((c - b).normalized())
        share = min(1, max(0, .5 + (u + t) / 2 / .07))
        share = share * share * (3 - 2 * share)
        return {"upperarm." + side: 1 - share, "lowerarm." + side: share}
    table = {"upperarm." + side: ("root", tuple(a), tuple(b)), "lowerarm." + side: ("upperarm." + side, tuple(b), tuple(c)),
             "hand." + side: ("lowerarm." + side, tuple(c), tuple(c + (c - b).normalized() * .08)),
             "hold." + side: ("gun", tuple(c), tuple(c + (c - b).normalized() * .08))}
    return table, [(o, "hand." + side) for o in hand] + [(o, along) for o in clothes]


Z = (0, 0, 0)


def clips(rig, kind):
    """Where weapon, magazine, bolt and hands are; times from 0 to 1. The arms follow the hands in the game."""
    out_way, in_place = (.015, -.36, -.12), (0, 0, 0)
    tilt = {"rifle": (-8, 14, 24), "pistol": (-14, 8, 18), "marksman": (-5, 10, 18)}[kind]
    lift = {"rifle": (.02, .085, -.02), "pistol": (0, .04, -.05), "marksman": (.02, .075, -.01)}[kind]
    # the left hand from where it rests to the magazine
    grab = {"rifle": (.012, -.2, -.19), "pistol": (-.028, -.075, .0), "marksman": (.012, -.105, -.17)}[kind]
    turn = {"rifle": (12, 0, 0), "pistol": (0, 0, -60), "marksman": (8, 0, 0)}[kind]

    def add(p, q):
        return tuple(p[i] + q[i] for i in range(3))
    pull = {"rifle": .055, "pistol": .036, "marksman": .07}[kind]
    s.clip(rig, "idle", {"gun": [(0, Z, Z), (.5, (0, -.0012, 0), (.15, 0, 0)), (1, Z, Z)], "mag": [(0, Z, Z), (1, Z, Z)],
                         "bolt": [(0, Z, Z), (1, Z, Z)], "hold.l": [(0, Z, Z), (1, Z, Z)], "hold.r": [(0, Z, Z), (1, Z, Z)]}, 3.0)
    s.clip(rig, "open", {"mag": [(0, (0, -1.2, 0), Z), (1, (0, -1.2, 0), Z)], "gun": [(0, Z, Z), (1, Z, Z)],
                         "bolt": [(0, Z, Z), (1, Z, Z)], "hold.l": [(0, Z, Z), (1, Z, Z)], "hold.r": [(0, Z, Z), (1, Z, Z)]}, 1.0)
    if kind == "marksman":   # each shot is followed by the bolt, by hand
        knob = (-.026, .036, -.05)
        s.clip(rig, "fire", {"bolt": [(0, Z, Z), (.3, Z, Z), (.4, Z, (0, 0, 55)), (.58, (0, 0, -pull), (0, 0, 55)),
                                      (.76, Z, (0, 0, 55)), (.86, Z, Z), (1, Z, Z)],
                             "hold.r": [(0, Z, Z), (.12, Z, Z), (.3, knob, (-10, 0, 20)), (.4, add(knob, (-.0, .04, 0)), (-10, 0, 40)),
                                        (.58, add(knob, (0, .04, -pull)), (-10, 0, 40)), (.76, add(knob, (0, .04, 0)), (-10, 0, 40)),
                                        (.86, knob, (-10, 0, 20)), (1, Z, Z)],
                             "gun": [(0, Z, Z), (.3, Z, (0, 0, 5)), (.6, (0, -.004, -.008), (-1, 0, 8)), (1, Z, Z)],
                             "mag": [(0, Z, Z), (1, Z, Z)], "hold.l": [(0, Z, Z), (1, Z, Z)]}, 1.0)
    else:
        s.clip(rig, "fire", {"bolt": [(0, Z, Z), (.3, (0, 0, -pull * .8), Z), (.85, Z, Z), (1, Z, Z)], "gun": [(0, Z, Z), (1, Z, Z)],
                             "mag": [(0, Z, Z), (1, Z, Z)], "hold.l": [(0, Z, Z), (1, Z, Z)], "hold.r": [(0, Z, Z), (1, Z, Z)]}, .12)
    s.clip(rig, "out", {"gun": [(0, Z, Z), (.35, lift, tilt), (.6, add(lift, (0, .006, 0)), tilt), (1, lift, tilt)],
                        "hold.l": [(0, Z, Z), (.18, add(grab, (.03, .03, .03)), turn), (.4, grab, turn),
                                   (.55, add(grab, (0, -.03, -.004)), turn), (1, add(grab, out_way), turn)],
                        "mag": [(0, Z, Z), (.42, Z, Z), (.55, (0, -.03, -.004), Z), (1, out_way, (15, 0, 0))],
                        "bolt": [(0, Z, Z), (1, Z, Z)], "hold.r": [(0, Z, Z), (1, Z, Z)]}, .7)
    s.clip(rig, "in", {"gun": [(0, lift, tilt), (.5, lift, tilt), (.6, add(lift, (0, .012, 0)), tilt), (.7, lift, tilt), (1, Z, Z)],
                       "hold.l": [(0, add(grab, out_way), turn), (.42, add(grab, (0, -.035, -.004)), turn), (.58, grab, turn),
                                  (.68, grab, turn), (.8, add(grab, (.035, .02, .04)), turn), (1, Z, Z)],
                       "mag": [(0, out_way, (15, 0, 0)), (.42, (0, -.035, -.004), Z), (.58, in_place, Z), (1, Z, Z)],
                       "bolt": [(0, Z, Z), (1, Z, Z)], "hold.r": [(0, Z, Z), (1, Z, Z)]}, .9)
    if kind == "marksman":
        knob = (-.026, .036, -.05)
        keys = {"hold.r": [(0, Z, Z), (.2, knob, (-10, 0, 20)), (.3, add(knob, (0, .04, 0)), (-10, 0, 40)),
                           (.5, add(knob, (0, .04, -pull)), (-10, 0, 40)), (.7, add(knob, (0, .04, 0)), (-10, 0, 40)),
                           (.8, knob, (-10, 0, 20)), (1, Z, Z)],
                "bolt": [(0, Z, Z), (.2, Z, Z), (.3, Z, (0, 0, 55)), (.5, (0, 0, -pull), (0, 0, 55)), (.7, Z, (0, 0, 55)), (.8, Z, Z),
                         (1, Z, Z)], "hold.l": [(0, Z, Z), (1, Z, Z)]}
    else:
        handle = {"rifle": (.03, .062, -.4), "pistol": (-.0, .095, .0)}[kind]
        twist = {"rifle": (0, 0, -40), "pistol": (0, 0, -70)}[kind]
        keys = {"hold.l": [(0, Z, Z), (.35, handle, twist), (.55, add(handle, (0, 0, -pull)), twist),
                           (.62, add(handle, (.02, .01, -pull)), twist), (1, Z, Z)],
                "bolt": [(0, Z, Z), (.35, Z, Z), (.55, (0, 0, -pull), Z), (.62, (0, 0, -pull), Z), (.68, Z, Z), (1, Z, Z)],
                "hold.r": [(0, Z, Z), (1, Z, Z)]}
    keys["gun"] = [(0, Z, Z), (.3, lift, (tilt[0], tilt[1] * .3, -tilt[2] * .5)), (.7, lift, (tilt[0], tilt[1] * .3, -tilt[2] * .5)),
                   (1, Z, Z)]
    keys["mag"] = [(0, Z, Z), (1, Z, Z)]
    s.clip(rig, "bolt", keys, .5)
    still = {b: [(0, Z, Z), (1, Z, Z)] for b in ("mag", "bolt", "hold.l", "hold.r")}
    s.clip(rig, "draw", {"gun": [(0, (-.05, -.3, -.12), (-45, 20, 20)), (.7, (0, .008, 0), (3, 0, -2)), (1, Z, Z)], **still}, .45)
    s.clip(rig, "look", {"gun": [(0, Z, Z), (.18, (.0, .05, -.04), (-10, 38, 35)), (.42, (0, .055, -.04), (-12, 42, 38)),
                                 (.6, (.02, .05, -.03), (-6, -30, -48)), (.82, (.02, .055, -.03), (-8, -34, -50)), (1, Z, Z)],
                         **still}, 3.0)


def held(kind, name, make, sight, hand, wrist_l, pictures):
    s.clear()
    materials()
    body, mag, bolt = make()
    body += sight() if sight else []
    table = {"root": (None, (0, -.1, -.3), (0, 0, -.3)), "gun": ("root", (0, 0, 0), (0, 0, .1)),
             "mag": ("gun", (0, -.03, .09 if kind != "pistol" else -.03), (0, -.1, .09 if kind != "pistol" else -.05)),
             "bolt": ("gun", (0, .042, -.1), (0, .042, 0))}
    skins = [(o, "gun") for o in body] + [(o, "mag") for o in mag] + [(o, "bolt") for o in bolt]
    wrist_r = (-.015, -.066, -.13)
    shoulder = (-.12, -.21, -.52)
    more, arm_r = arm("r", shoulder, wrist_r, (-.7, -1, 0), right_hand(),
                      sleeve("sleeve_r", shoulder, elbow_of(shoulder, wrist_r, (-.7, -1, 0))[0], wrist_r, 3))
    table.update(more)
    shoulder = (.22, -.25, -.26 if kind != "pistol" else -.5)
    more, arm_l = arm("l", shoulder, wrist_l, (.7, -1, 0), hand(),
                      sleeve("sleeve_l", shoulder, elbow_of(shoulder, wrist_l, (.7, -1, 0))[0], wrist_l, 4))
    table.update(more)
    rig = s.bones("arms", table)
    groups = {}
    for o, w in skins + arm_r + arm_l:
        s.finished(o)
        s.hold(o, rig, w)
        groups.setdefault(o.data.materials[0].name, []).append(o)
    for part, objects in groups.items():   # a part for each material
        s.joined(part, objects)
    if pictures:
        s.look(pictures / f"held-{kind}-{name}.png", (.0, .16, -.42), (0, 0, .12), view=65)
        s.look(pictures / f"held-{kind}-{name}-side.png", (.75, .25, .3), (0, -.02, .05), view=50)
        s.look(pictures / f"held-{kind}-{name}-right.png", (-.75, .25, .3), (0, -.02, .05), view=50)
    clips(rig, kind)
    s.export(OUT / f"held-{kind}-{name}.glb", True)


def gun(kind, name, make, sight):
    s.clear()
    materials()
    groups = {}
    for part in [*make(), sight() if sight else []]:
        for o in part:
            if o.data.materials[0].name.startswith("sight_"):
                o.data.materials[0] = s.MATERIALS["gun_glass"]   # nobody looks through it
            s.finished(o)
            groups.setdefault(o.data.materials[0].name, []).append(o)
    for part, objects in groups.items():
        s.joined(part, objects)
    s.export(OUT / f"gun-{kind}-{name}.glb")


def iron_sight(rear, ahead, rail_y):
    """A ring and a post; one looks 34 mm above the rail."""
    iron = [s.box("base", (-.0125, 0, -.012), (.0125, .008, .012), "gun_black", .002)]
    iron += [s.lathe("ring", (0, .034, -.003), (0, 0, 1), [(0, .0105), (0, .0068), (.006, .0068), (.006, .0105), (0, .0105)],
                     "gun_black", 32, closed=False),
             s.side("stem", [(-.004, .006), (.004, .006), (.003, .026), (-.003, .026)], .005, "gun_black", .001)]
    post = [s.box("base", (-.0125, 0, -.01), (.0125, .008, .01), "gun_black", .002),
                       s.tube("post", [(0, .008, 0), (0, .02, 0), (0, .0325, 0)], [.0024, .0018, .0011], "gun_black", 10),
                       s.tube("ear", [(.007, .006, 0), (.0135, .02, 0), (.0115, .036, 0)], [.002, .002, .0016], "gun_black", 8),
                       s.tube("ear", [(-.007, .006, 0), (-.0135, .02, 0), (-.0115, .036, 0)], [.002, .002, .0016], "gun_black", 8)]
    return s.moved(iron, (0, rail_y, rear)) + s.moved(post, (0, rail_y, ahead))


def dot_sight(z, rail_y):
    """A window with a lit dot, its middle 34 mm above the rail."""
    hood = []
    n = 28
    outer, inner = [], []
    for i in range(n):   # a rounded window
        a = 2 * math.pi * i / n
        x, y = math.cos(a), math.sin(a)
        k = (abs(x) ** 4 + abs(y) ** 4) ** -.25
        outer.append((x * k * .0205, .034 + y * k * .0178))
        inner.append((x * k * .0178, .034 + y * k * .015))
    v = [(x, y, -.012) for x, y in outer] + [(x, y, .016) for x, y in outer] + [(x, y, -.012) for x, y in inner] \
        + [(x, y, .016) for x, y in inner]
    f = []
    for i in range(n):
        j = (i + 1) % n
        f += [(i, j, n + j, n + i), (2 * n + i, 3 * n + i, 3 * n + j, 2 * n + j), (i, 2 * n + i, 2 * n + j, j),
              (n + i, n + j, 3 * n + j, 3 * n + i)]
    hood.append(s.made("hood", v, f, "gun_black", .0008, 2))
    hood += [s.box("base", (-.0145, 0, -.03), (.0145, .0165, .024), "gun_black", .003, 3),
             s.lathe("knob", (-.0145, .009, -.008), (-1, 0, 0), [(0, .006), (.004, .006), (.005, .005)], "gun_steel", 16)]
    hood += [s.box("button", (.0145, .006, -.02 + i * .012), (.0158, .012, -.012 + i * .012), "gun_plastic", .0006) for i in range(2)]
    glass = [(x, y, .002) for x, y in inner]
    hood.append(s.made("glass", [(0, .034, .002)] + glass, [(0, 1 + (i + 1) % n, 1 + i) for i in range(n)], "sight_dot"))
    s.facing(hood[-1], (0, 0, -1))
    return s.moved(hood, (0, rail_y, z))


def scope_sight(z, rail_y):
    """Its middle is 38 mm above the rail, its glass 86 mm behind z."""
    y = .038
    tube = [s.lathe("tube", (0, y, -.09), (0, 0, 1), [(.0, .0195), (.002, .0212), (.045, .0212), (.055, .0155), (.16, .0155),
                    (.172, .0235), (.215, .0245), (.217, .0232), (.217, .0215), (.2, .021)], "gun_black", 40, closed=False),
            s.lathe("rim", (0, y, -.09), (0, 0, 1), [(.0, .0195), (0, .0172), (.012, .017)], "gun_dark", 40, closed=False),
            s.lathe("up", (0, y + .012, .0), (0, 1, 0), [(0, .011), (.012, .011), (.013, .0095), (.02, .0095), (.021, .008)], "gun_black", 24),
            s.lathe("side", (-.012, y, .0), (-1, 0, 0), [(0, .011), (.012, .011), (.013, .0095), (.018, .0095), (.019, .008)], "gun_black", 24),
            s.lathe("ringed", (0, y, -.062), (0, 0, 1), [(0, .0212), (.001, .0222), (.01, .0222), (.011, .0212)], "gun_plastic", 40)]
    for z in (-.025, .055):
        tube.append(s.box("mount", (-.013, 0, z - .009), (.013, .022, z + .009), "gun_black", .002))
        tube.append(s.lathe("clamp", (0, y, z - .008), (0, 0, 1), [(0, .0182), (.016, .0182)], "gun_black", 32, .001))
    tube.append(s.disc("glass", (0, y, -.086), (0, 0, -1), .0172, "sight_scope"))
    tube.append(s.lathe("front", (0, y, .108), (0, 0, 1), [(0, .0212), (.0005, .0212)], "gun_dark", 32))
    return s.moved(tube, (0, rail_y, z))


# Each weapon, how the left hand holds it and where its wrist is, and the sights that fit; None: it has its own.
WEAPONS = {
    "rifle": (rifle, lambda: left_hand(.05, .285, .029), (.046, -.024, .185),
              {"iron": lambda: iron_sight(-.115, .37, .079), "dot": lambda: dot_sight(.0, .079),
               "scope": lambda: scope_sight(.0, .079)}),
    "pistol": (pistol, cup_hand, (.05, -.082, -.11), {"iron": None}),
    "marksman": (marksman, lambda: left_hand(.01, .235, .02), (.046, -.055, .135),
                 {"scope": lambda: scope_sight(.03, .067)}),
}


def main():
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    pictures = Path(args[0]) if args else None
    OUT.mkdir(parents=True, exist_ok=True)
    for kind, (make, hand, wrist, sights) in WEAPONS.items():
        for name, sight in sights.items():
            held(kind, name, make, sight, hand, wrist, pictures)
            gun(kind, name, make, sight)
    s.clear()
    materials()
    s.finished(s.lathe("case", (0, 0, -.022), (0, 0, 1), [(0, .0042), (.001, .0048), (.003, .0048), (.0035, .004), (.0045, .004),
                       (.0055, .0048), (.034, .0046), (.038, .0034), (.044, .0033), (.044, .0028), (.03, .0028)], "gun_brass", 14))
    s.export(OUT / "case.glb")


if __name__ == "__main__":
    main()
