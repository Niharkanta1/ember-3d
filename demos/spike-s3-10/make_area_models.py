"""Writes the spike's area slots (throwaway): a flat grid of 65 x 65 points over 32 x 32 m whose heights and colours the
spike fills in while playing, with a palette picture of eight colours. Run: python make_area_models.py"""
import base64, json, struct, zlib
from pathlib import Path

N, SIZE = 65, 32.0
PALETTE = [(0.36, 0.62, 0.30), (0.50, 0.70, 0.34), (0.72, 0.68, 0.42), (0.55, 0.52, 0.48),
           (0.38, 0.35, 0.33), (0.85, 0.75, 0.52), (0.92, 0.93, 0.95), (0.30, 0.50, 0.70)]


def png(colors):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    row = bytes(min(255, round(255 * c ** (1 / 2.2))) for color in colors for c in color)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(colors), 1, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"\0" + row)) + chunk(b"IEND", b""))


def area():
    pos, nor, uv, idx = [], [], [], []
    for j in range(N):
        for i in range(N):
            # Two points far up and down, so the bounds hold any height the spike writes.
            y = -4.0 if (i, j) == (0, 0) else 16.0 if (i, j) == (N - 1, N - 1) else 0.0
            pos += [i * SIZE / (N - 1), y, j * SIZE / (N - 1)]
            nor += [0.0, 1.0, 0.0]
            uv += [0.5 / len(PALETTE), 0.5]
    for j in range(N - 1):
        for i in range(N - 1):
            a, b, c, d = j * N + i, j * N + i + 1, (j + 1) * N + i, (j + 1) * N + i + 1
            idx += [a, c, b, b, c, d]
    p, n, t = struct.pack(f"<{len(pos)}f", *pos), struct.pack(f"<{len(nor)}f", *nor), struct.pack(f"<{len(uv)}f", *uv)
    k = struct.pack(f"<{len(idx)}H", *idx)
    data = p + n + t + k
    xs, ys, zs = pos[0::3], pos[1::3], pos[2::3]
    return {
        "asset": {"version": "2.0", "generator": "spike S3-10"},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "area", "mesh": 0}],
        "meshes": [{"primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1, "TEXCOORD_0": 2}, "indices": 3,
                                    "material": 0}]}],
        "materials": [{"name": "ground", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0},
                                                                    "metallicFactor": 0, "roughnessFactor": 1}}],
        "textures": [{"source": 0, "sampler": 0}], "samplers": [{"magFilter": 9728, "minFilter": 9728,
                                                                  "wrapS": 33071, "wrapT": 33071}],
        "images": [{"uri": "data:image/png;base64," + base64.b64encode(png(PALETTE)).decode()}],
        "buffers": [{"byteLength": len(data), "uri": "data:application/octet-stream;base64,"
                     + base64.b64encode(data).decode()}],
        "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": len(p), "target": 34962},
                        {"buffer": 0, "byteOffset": len(p), "byteLength": len(n), "target": 34962},
                        {"buffer": 0, "byteOffset": len(p) + len(n), "byteLength": len(t), "target": 34962},
                        {"buffer": 0, "byteOffset": len(p) + len(n) + len(t), "byteLength": len(k), "target": 34963}],
        "accessors": [
            {"bufferView": 0, "componentType": 5126, "count": N * N, "type": "VEC3",
             "min": [min(xs), min(ys), min(zs)], "max": [max(xs), max(ys), max(zs)]},
            {"bufferView": 1, "componentType": 5126, "count": N * N, "type": "VEC3"},
            {"bufferView": 2, "componentType": 5126, "count": N * N, "type": "VEC2"},
            {"bufferView": 3, "componentType": 5123, "count": len(idx), "type": "SCALAR"}],
    }


out = Path(__file__).parent / "core" / "assets" / "models"
for slot in range(4):
    (out / f"area-{slot}.gltf").write_text(json.dumps(area()), encoding="utf-8")
