"""demo-shaders (F3-155): writes the assets of the check runShadowChecks, which the demo itself does not need.

models/box.gltf      a grey 1 m box with its middle at the origin
models/leaf.gltf     an upright 1 m square with two quarters cut out by its texture
models/column.gltf   the demo's skinned column
manifest.json

Usage: python make_shadows.py desktop/src/dev/shadows
"""
import base64
import json
import struct
import sys
import zlib
from pathlib import Path

from make_models import Builder, FLOAT, box_triangles, static_model


def png(rows):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    raw = b"".join(b"\0" + b"".join(bytes(p) for p in row) for row in rows)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def leaf():
    """The lower left and the upper right quarter are there, seen from +Z."""
    size = 64
    rows = [[(200, 200, 200, 255 if (x < size // 2) == (y >= size // 2) else 0) for x in range(size)]
            for y in range(size)]
    b = Builder()
    at = b.add("f", [-0.5, 0, 0, 0.5, 0, 0, 0.5, 1, 0, -0.5, 0, 0, 0.5, 1, 0, -0.5, 1, 0], 6, FLOAT, "VEC3", 34962, True)
    normal = b.add("f", [0, 0, 1] * 6, 6, FLOAT, "VEC3", 34962)
    uv = b.add("f", [0, 1, 1, 1, 1, 0, 0, 1, 1, 0, 0, 0], 6, FLOAT, "VEC2", 34962)
    return b.gltf({
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "leaf", "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": at, "NORMAL": normal, "TEXCOORD_0": uv},
                                    "material": 0}]}],
        "materials": [{"alphaMode": "MASK", "alphaCutoff": 0.5, "doubleSided": True, "pbrMetallicRoughness": {
            "baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}}],
        "textures": [{"source": 0, "sampler": 0}], "samplers": [{"magFilter": 9728, "minFilter": 9728}],
        "images": [{"uri": "data:image/png;base64," + base64.b64encode(png(rows)).decode()}],
    })


def box():
    doc = static_model(box_triangles(1, 1, 1, -0.5), [0.4, 0.4, 0.4])
    doc["materials"][0]["pbrMetallicRoughness"]["roughnessFactor"] = 1.0
    return doc


def write(path, doc):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(doc, indent=1) + "\n", encoding="utf-8", newline="\n")


def main():
    out = Path(sys.argv[1])
    write(out / "models/box.gltf", box())
    write(out / "models/leaf.gltf", leaf())
    column = Path(__file__).parent / "core/assets/models/column.gltf"
    write(out / "models/column.gltf", json.loads(column.read_text(encoding="utf-8")))
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": f"model.{n}", "path": f"models/{n}.gltf", "type": "model", "group": "global"}
        for n in ("box", "leaf", "column")]})


if __name__ == "__main__":
    main()
