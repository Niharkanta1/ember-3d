"""Writes the engine's two see-through window masks (F3-081) into ember-core's resources: 128 x 128, grey stored as RGB,
white open and black closed inside the inscribed circle. Run from anywhere: python tools/dev-scripts/make_window_masks.py"""
import math
import struct
import zlib
from pathlib import Path

S = 128
OUT = Path(__file__).resolve().parents[2] / "ember-core" / "src" / "main" / "resources" / "ember" / "textures"


def png(rows):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    raw = b"".join(b"\0" + bytes(row) for row in rows)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", S, S, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def smooth(a, b, x):
    t = min(1.0, max(0.0, (x - a) / (b - a)))
    return t * t * (3 - 2 * t)


def soft(x, y):
    """Open in the middle, fading out over its outer 40%."""
    return 1.0 - smooth(0.6, 1.0, math.hypot(x, y))


def leafy(x, y):
    """A ragged, leafy edge: the radius wobbles with the angle."""
    a = math.atan2(y, x)
    edge = 0.78 + 0.10 * math.sin(7 * a) + 0.06 * math.sin(13 * a + 1.3) + 0.04 * math.sin(23 * a + 0.4)
    return 1.0 - smooth(edge - 0.12, edge, math.hypot(x, y))


OUT.mkdir(parents=True, exist_ok=True)
for name, shape in (("window-soft", soft), ("window-leafy", leafy)):
    rows = [[c for i in range(S) for c in [round(255 * shape((i + 0.5) / S * 2 - 1, (j + 0.5) / S * 2 - 1))] * 3]
            for j in range(S)]
    (OUT / f"{name}.png").write_bytes(png(rows))
