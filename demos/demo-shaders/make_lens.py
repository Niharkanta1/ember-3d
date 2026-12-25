"""demo-shaders (F3-158): writes the assets of the check runLensChecks, which the demo itself does not need: the models of
make_occlusion.py, a polished metal rod, and materials for a bright sky, water and a wall with a see-through window.

Usage: python make_lens.py desktop/src/dev/lens
"""
import math
import sys
from pathlib import Path

from make_models import Builder, FLOAT
from make_shadows import box, leaf, write


def rod(sides=16):
    """1 m high, 1 m thick, upright, with smooth normals; metal of roughness 0.15."""
    places, normals = [], []
    for i in range(sides):
        corners = []
        for j in (i, i + 1):
            a = 2 * math.pi * j / sides
            corners.append((math.sin(a), math.cos(a)))
        (x0, z0), (x1, z1) = corners
        for x, y, z in ((x0, 0, z0), (x1, 0, z1), (x1, 1, z1), (x0, 0, z0), (x1, 1, z1), (x0, 1, z0)):
            places += [x / 2, y, z / 2]
            normals += [x, 0, z]
    count = len(places) // 3
    b = Builder()
    at = b.add("f", places, count, FLOAT, "VEC3", 34962, True)
    normal = b.add("f", normals, count, FLOAT, "VEC3", 34962)
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "rod", "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": at, "NORMAL": normal}, "material": 0}]}],
        "materials": [{"pbrMetallicRoughness": {"metallicFactor": 1.0, "roughnessFactor": 0.15}}],
    })


def main():
    out = Path(sys.argv[1])
    models = {"box": box(), "leaf": leaf(), "rod": rod()}
    materials = {
        "bright": {"version": 1, "shader": "ember.emissive", "params": {"emissionStrength": 6}},
        "black": {"version": 1, "shader": "ember.unlit"},
        "water": {"version": 1, "shader": "ember.water", "blend": "alpha", "depthWrite": False},
        "wall": {"version": 1, "shader": "ember.pbr", "params": {"seeThrough": 1}},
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
