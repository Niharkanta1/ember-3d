"""demo-shaders (F3-159): writes the assets of the check runLargeChecks, which the demo itself does not need: boxes of
three colours, an urn of 8 192 triangles with two simpler ones, and the bending column.

Usage: python make_large.py desktop/src/dev/large
"""
import json
import math
import sys
from pathlib import Path

from make_models import Builder, FLOAT, USHORT, material
from make_shadows import box, write

COLORS = {"stone": [0.45, 0.45, 0.42], "wood": [0.42, 0.27, 0.15], "plaster": [0.75, 0.72, 0.62]}


def radius(y):
    """Of the urn at a height from 0 to 1."""
    return 0.18 + 0.27 * math.sin(math.pi * min(1.0, y * 1.15)) ** 1.5 + 0.03 * math.cos(y * 40) * (1 - y)


def urn(sides, rings):
    places, normals, corners = [], [], []
    for r in range(rings + 1):
        y = r / rings
        slope = (radius(min(1, y + 1e-3)) - radius(max(0, y - 1e-3))) / 2e-3
        length = math.hypot(1, slope)
        for s in range(sides):
            a = 2 * math.pi * s / sides
            places += [radius(y) * math.sin(a), y, radius(y) * math.cos(a)]
            normals += [math.sin(a) / length, -slope / length, math.cos(a) / length]
    for r in range(rings):
        for s in range(sides):
            a, b = r * sides + s, r * sides + (s + 1) % sides
            corners += [a, b, b + sides, a, b + sides, a + sides]
    b = Builder()
    count = len(places) // 3
    at = b.add("f", places, count, FLOAT, "VEC3", 34962, True)
    normal = b.add("f", normals, count, FLOAT, "VEC3", 34962)
    index = b.add("H", corners, len(corners), USHORT, "SCALAR", 34963)
    clay = material([0.55, 0.25, 0.15])
    clay["doubleSided"] = True
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "urn", "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": at, "NORMAL": normal}, "indices": index,
                                    "material": 0}]}],
        "materials": [clay],
    })


def main():
    out = Path(sys.argv[1])
    models = {"urn": urn(64, 64), "urn-middle": urn(24, 24), "urn-far": urn(10, 10)}
    for name, color in COLORS.items():
        models[name] = box()
        models[name]["materials"][0]["pbrMetallicRoughness"]["baseColorFactor"] = color + [1.0]
    column = Path(__file__).parent / "core/assets/models/column.gltf"
    models["column"] = json.loads(column.read_text(encoding="utf-8"))
    for name, doc in models.items():
        write(out / f"models/{name}.gltf", doc)
    write(out / "materials/bright.material.json",
          {"version": 1, "shader": "ember.emissive", "params": {"emissionStrength": 6}})
    ids = {f"model.{n.replace('-', '.')}": n for n in models}
    ids["model.column.middle"] = "column"   # the same model, to compare the poses
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": i, "path": f"models/{n}.gltf", "type": "model", "group": "global"} for i, n in ids.items()] + [
        {"id": "material.bright", "path": "materials/bright.material.json", "type": "material", "group": "global"}]})


if __name__ == "__main__":
    main()
