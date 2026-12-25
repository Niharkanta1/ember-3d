"""Writes the materials of the shooters' people and levels (F3-164, F3-165) from the surfaces of makeSurfaces. Run it with any Python;
those of the weapons are edited by hand.

name: (surface, tint, more). With "uv" the pictures lie by the model's own coordinates, 1 for so many metres, which moving
things need; the others lie by their place in the world.
"""
import json
import struct
import zlib
from pathlib import Path

OUT = Path(__file__).parent / "core/assets/materials"

SURFACES = {
    # people
    "cloth_player": ("cloth", "#46536b", {}), "cloth_guard": ("cloth", "#6b6f52", {}), "cloth_scout": ("cloth", "#8d7a5c", {}),
    "armour_player": ("polymer", "#3b4656", {}), "armour_guard": ("polymer", "#565c48", {}),
    "armour_heavy": ("satin", "#5b6068", {"metal": 1}), "accent_player": ("polymer", "#f07818", {}), "accent_guard": ("polymer", "#b01c14", {}),
    "web": ("cloth", "#4a4a3c", {}), "hood": ("cloth", "#2a2b2e", {}), "boot": ("polymer", "#3a322a", {}), "sole": ("polymer", "#1c1b1a", {}),
    "visor_player": ("satin", "#0c1c30", {"metal": 0, "rough": .12}), "visor_guard": ("satin", "#38100a", {"metal": 0, "rough": .12}),
    # pieces, by their own coordinates
    "cont_red": ("paint", "#a8402c", {"uv": .5}), "cont_blue": ("paint", "#2f5c86", {"uv": .5}), "cont_green": ("paint", "#4a7355", {"uv": .5}),
    "cont_white": ("paint", "#c9c6ba", {"uv": .5}), "machine": ("paint", "#5f7d74", {"uv": 1}), "crane": ("paint", "#c4982a", {"uv": .5}),
    "steel_yellow": ("paint", "#d8a21c", {"uv": 1}), "steel_blue": ("paint", "#3d5a80", {"uv": 1}), "steel_dark": ("satin", "#565a60", {"metal": 1, "uv": 1}),
    "satin_uv": ("satin", "#b4b8bd", {"metal": 1, "uv": 2}), "sheet_metal": ("paint", "#77858c", {"uv": .5}), "sheet_inside": ("paint", "#a9aca6", {"uv": .5}),
    "tread_uv": ("tread", "#8c8f92", {"uv": 1}), "concrete_uv": ("concrete", "#c4c1b8", {"uv": .5}), "wood": ("planks", "#c8a878", {"uv": .7}),
    "wood_dark": ("planks", "#8a6c48", {"uv": .7}), "carton": ("polymer", "#b08a5a", {"uv": 3}), "sack": ("cloth", "#b8aa8c", {"uv": 2}),
    "rubber": ("polymer", "#26262a", {"uv": 4}), "label": ("polymer", "#e4e0d2", {"uv": 4}), "rusty": ("rust", "#c8b0a0", {"uv": .7}),
    "hull_red": ("paint", "#8c3a2c", {"uv": .5}), "hull_dark": ("paint", "#2c3a46", {"uv": .5}),
    # the level's large things, by their place
    "asphalt_wet": ("asphalt", "#c6c4c4", {"rough": .62, "metres": 2.2}), "hall_floor": ("concrete", "#707274", {"rough": .55, "metres": 4}),
    "quay": ("concrete", "#b0aca2", {"metres": 4}), "office_wall": ("plaster", "#c9c8bc", {"metres": 2}), "office_floor": ("tiles", "#8f9694", {"metres": 1.2}),
    "roof_dark": ("paint", "#3a4046", {"metres": 2}), "deck": ("tread", "#808488", {"metres": 1}), "far": ("concrete", "#5a5f68", {"metres": 6}),
}
# (emission, strength)
LIGHTS = {"lamp_warm": ("#ffcf90", 14), "lamp_cold": ("#dcecff", 8), "lamp_screen": ("#5cc0ff", 2.2), "lamp_red": ("#ff2010", 5), "lamp_green": ("#30ff50", 3)}


def text(name, body):
    (OUT / f"{name}.material.json").write_text(body + "\n", newline="\n")


def surface(name, tint, more, own):
    more = dict(more)
    params = {"color": f"tex.{name}_color", "normal": f"tex.{name}_normalgl", "orm": f"tex.{name}_orm", "tint": tint}
    uv = more.pop("uv", None)
    metres = more.pop("metres", None)
    if metres:
        params.update(triplanar=True, metres=metres, detail="tex.grain_normalgl", detailRepeat=metres * 4, detailBump=.5)
    elif uv:
        params["repeat"] = [uv, uv]
    params.update(more)
    text(own, '{ "version": 1, "shader": "ember.surface",\n  "params": ' + json.dumps(params) + " }")


def preview():
    """{name: (color, metal, rough)} for the pictures that Blender takes."""
    def rgb(code):
        return tuple((int(code[i:i + 2], 16) / 255) ** 2.2 for i in (1, 3, 5))
    out = {n: (rgb(t), m.get("metal", 0) * .6, m.get("rough", .6)) for n, (_, t, m) in SURFACES.items()}
    out.update({n: (rgb(c), 0, .3) for n, (c, _) in LIGHTS.items()})
    out["stripes"] = (rgb("#c8a020"), 0, .6)
    for name, grey in (("concrete", .5), ("gun_glass", .03), ("gun_plastic", .05), ("gun_steel", .3)):
        out[name] = ((grey,) * 3, 0, .5)
    out["pane"] = (rgb("#506070"), 0, .1)
    return out


def stripes(path, size=256):
    """Yellow and black at a slant, a square of 1."""
    rows = b"".join(b"\0" + b"".join(b"\xd8\xa0\x18" if (x + y) % (size // 2) < size // 4 else b"\x20\x1e\x1c" for x in range(size))
                    for y in range(size))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


def main():
    stripes(OUT.parent / "textures/stripes.png")
    for own, (name, tint, more) in SURFACES.items():
        surface(name, tint, more, own)
    for own, (color, strength) in LIGHTS.items():
        text(own, json.dumps({"version": 1, "shader": "ember.emissive", "params": {"emission": color, "emissionStrength": strength}}))
    text("stripes", '{ "version": 1, "shader": "ember.surface",\n  "params": {"color": "tex.stripes", "orm": "tex.paint_orm", "normal": "tex.paint_normalgl", '
         '"repeat": [2.5, 2.5]} }')
    text("pane", '{ "version": 1, "shader": "ember.surface", "blend": "alpha", "depthWrite": false, "cull": "none",\n'
         '  "params": {"color": "tex.satin_color", "tint": "#8fa6b038", "rough": 0.08} }')


if __name__ == "__main__":
    main()
