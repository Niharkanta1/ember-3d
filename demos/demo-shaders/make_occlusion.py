"""demo-shaders (F3-157): writes the assets of the check runOcclusionChecks, which the demo itself does not need.

models/box.gltf, leaf.gltf, column.gltf   as make_shadows.py has them
models/tuft.gltf                          five blades of grass for ember.grass, red from 0 at the root to 1 at the tip
materials/                                grass, terrain, toon, and one that takes no occlusion
manifest.json

Usage: python make_occlusion.py desktop/src/dev/occlusion
"""
import json
import math
import sys
from pathlib import Path

from make_models import Builder, FLOAT
from make_shadows import box, leaf, write


def tuft():
    places, normals, colors = [], [], []
    for i in range(5):
        turn = i * 2.4
        x, z = 0.08 * math.cos(turn), 0.08 * math.sin(turn)
        side = (0.02 * math.cos(turn + 1.5), 0.02 * math.sin(turn + 1.5))
        places += [x - side[0], 0, z - side[1], x + side[0], 0, z + side[1], x * 2, 0.35, z * 2]
        normals += [math.cos(turn), 0, math.sin(turn)] * 3
        colors += [0, 1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1]
    count = len(places) // 3
    b = Builder()
    at = b.add("f", places, count, FLOAT, "VEC3", 34962, True)
    normal = b.add("f", normals, count, FLOAT, "VEC3", 34962)
    color = b.add("f", colors, count, FLOAT, "VEC4", 34962)
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "tuft", "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": at, "NORMAL": normal, "COLOR_0": color},
                                    "material": 0}]}],
        "materials": [{"doubleSided": True, "pbrMetallicRoughness": {"metallicFactor": 0.0, "roughnessFactor": 1.0}}],
    })


def main():
    out = Path(sys.argv[1])
    models = {"box": box(), "leaf": leaf(), "tuft": tuft(), "column": json.loads(
        (Path(__file__).parent / "core/assets/models/column.gltf").read_text(encoding="utf-8"))}
    materials = {
        "grass": {"version": 1, "shader": "ember.grass", "cull": "none"},
        "terrain": {"version": 1, "shader": "ember.terrain"},
        "toon": {"version": 1, "shader": "ember.toon"},
        "open": {"version": 1, "shader": "ember.pbr", "occlusion": False},
    }
    for name, doc in models.items():
        write(out / f"models/{name}.gltf", doc)
    for name, doc in materials.items():
        write(out / f"materials/{name}.material.json", doc)
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": f"model.{n}", "path": f"models/{n}.gltf", "type": "model", "group": "global"} for n in models] + [
        {"id": f"material.{n}", "path": f"materials/{n}.material.json", "type": "material", "group": "global"}
        for n in materials]})


if __name__ == "__main__":
    main()
