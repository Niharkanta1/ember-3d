"""demo-shaders (F3-160): writes the assets of the check runSurfaceChecks, which the demo itself does not need: balls,
walls and a box with materials of the surfaces that `gradlew makeSurfaces -Pgame=fps-common` made. 
Usage: python make_surface_check.py desktop/src/dev/surfaces; then blender -b --factory-startup -P render_surfaces.py --
the same folder
"""
import json
import math
import shutil
import sys
from pathlib import Path

from make_models import Builder, FLOAT, USHORT, box_triangles, flat

FROM = Path(__file__).parent.parent / "fps-common/core/assets"
BALLS = ["brick", "tread", "tiles", "rust"]


def mesh(b, at, normals, uv, corners):
    count = len(at) // 3
    out = {"attributes": {"POSITION": b.add("f", at, count, FLOAT, "VEC3", 34962, True),
                          "NORMAL": b.add("f", normals, count, FLOAT, "VEC3", 34962)},
           "indices": b.add("H", corners, len(corners), USHORT, "SCALAR", 34963)}
    if uv:
        out["attributes"]["TEXCOORD_0"] = b.add("f", uv, count, FLOAT, "VEC2", 34962)
    return out


def ball(b, around=96, up=48, radius=0.5):
    at, normals, uv, corners = [], [], [], []
    for y in range(up + 1):
        for x in range(around + 1):
            p, q = math.pi * y / up, 2 * math.pi * x / around
            n = [math.sin(p) * math.sin(q), -math.cos(p), math.sin(p) * math.cos(q)]
            normals += n
            at += [radius * v for v in n]
            uv += [x / around * 3, (1 - y / up) * 1.5]
    for y in range(up):
        for x in range(around):
            a = y * (around + 1) + x
            c = a + around + 1
            corners += [a, a + 1, c + 1, a, c + 1, c]
    return mesh(b, at, normals, uv, corners)


def wall(b, right, up, half=1.25):
    """A square of 2.5 m around the origin, with the texture coordinates that laying by place gives it at 1.25 m."""
    out = [right[1] * up[2] - right[2] * up[1], right[2] * up[0] - right[0] * up[2], right[0] * up[1] - right[1] * up[0]]
    at, uv = [], []
    for s, t in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
        at += [(right[i] * s + up[i] * t) * half for i in range(3)]
        uv += [s * half / 1.25, -t * half / 1.25]
    return mesh(b, at, out * 4, uv, [0, 1, 2, 0, 2, 3])


def things():
    b = Builder()
    at, normals = flat(box_triangles(1, 1, 1, -0.5))
    count = len(at) // 3
    parts = {"ball": ball(b), "front": wall(b, [1, 0, 0], [0, 1, 0]), "back": wall(b, [-1, 0, 0], [0, 1, 0]),
             "right": wall(b, [0, 0, -1], [0, 1, 0]), "left": wall(b, [0, 0, 1], [0, 1, 0]),
             "top": wall(b, [1, 0, 0], [0, 0, -1]), "bottom": wall(b, [1, 0, 0], [0, 0, 1]),
             "box": {"attributes": {"POSITION": b.add("f", at, count, FLOAT, "VEC3", 34962, True),
                                    "NORMAL": b.add("f", normals, count, FLOAT, "VEC3", 34962)}}}
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": list(range(len(parts)))}],
        "nodes": [{"name": name, "mesh": i} for i, name in enumerate(parts)],
        "meshes": [{"primitives": [dict(p, material=0)]} for p in parts.values()],
        "materials": [{"pbrMetallicRoughness": {"metallicFactor": 0.0}}],
    })


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode())


def main(out):
    write(out / "models/things.gltf", things())
    entries = [("model.things", "models/things.gltf", "model")]

    def entry(id_, path, kind):
        entries.append((id_, path, kind))
        return id_

    def picture(name):
        file = next((FROM / "textures").glob(name + ".[jp][pn]g"))
        (out / "textures").mkdir(parents=True, exist_ok=True)
        shutil.copyfile(file, out / "textures" / file.name)
        return entry("texture." + name.lower(), "textures/" + file.name, "texture")

    def plain(name):
        """The same pictures again, where runSurfaceChecks has them without the packed ones."""
        return {k: entry("texture.plain_" + v[len("texture."):], "plain/" + next(e[1] for e in entries if e[0] == v)[9:],
                         "texture") for k, v in sets[name].items()}

    def set_of(name):
        return {"color": picture(name + "_Color"), "normal": picture(name + "_NormalGL"), "orm": picture(name + "_ORM")}

    def material(name, params, shader="ember.surface", **more):
        write(out / f"materials/{name}.material.json", dict({"version": 1, "shader": shader}, **more, params=params))
        entry("material." + name, f"materials/{name}.material.json", "material")

    sets = {name: set_of(name) for name in BALLS + ["paint", "bullet_hole", "puddle"]}
    grain, mask = picture("grain_NormalGL"), picture("worn_Mask")
    for name in BALLS:
        material(name, dict(sets[name], open=0))
    for name in ("brick", "tread"):
        material("plain_" + name, dict(plain(name), open=0))
    material("by_uv", sets["brick"])
    material("by_place", dict(sets["brick"], triplanar=True, metres=1.25))
    material("detailed", dict(sets["paint"], detail=grain, detailRepeat=8, detailBump=1))
    material("paint", dict(sets["paint"], triplanar=True, metres=1.25))
    material("rusty", dict(sets["rust"], triplanar=True, metres=1.25))
    second = {k + "2": v for k, v in sets["rust"].items()}
    for name, share in (("worn_none", 0), ("worn_half", 0.45), ("worn_all", 1)):
        material(name, dict(sets["paint"], **second, triplanar=True, metres=1.25, metres2=1.25, mask=mask, maskMetres=2,
                            worn=share, edge=0.05), "ember.surface_worn")
    material("empty", {})
    for name in ("bullet_hole", "puddle"):
        material(name, sets[name], blend="alpha", depthWrite=False)
    shutil.copyfile(FROM / "textures/day_sky.hdr", out / "textures/day_sky.hdr")
    entry("texture.day_sky", "textures/day_sky.hdr", "texture")
    write(out / "environments/day.env.json", {"version": 1, "sky": {"picture": "texture.day_sky"},
                                              "sun": {"yaw": 0, "pitch": 45, "intensity": 0}})
    write(out / "environments/sunny.env.json", {"version": 1, "sky": {"picture": "texture.day_sky"},
                                                "sun": {"yaw": 200, "pitch": 40, "intensity": 3}})
    entry("env.day", "environments/day.env.json", "environment")
    entry("env.sunny", "environments/sunny.env.json", "environment")
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": id_, "path": path, "type": kind, "group": "global"} for id_, path, kind in entries]})


if __name__ == "__main__":
    main(Path(sys.argv[1]))
