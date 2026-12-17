# Writes demo-viewer's small sky picture (F3-072), all around and from top to bottom, with only the standard library:
#   python make_sky.py core/assets/textures/sky-hills.png
# Hills under an evening sky. A red post stands in the picture's middle and a blue one a quarter to its right, so that
# a look at the screen tells whether "turn" is right.
import math, struct, sys, zlib
W, H = 512, 256
def hills(u):
    a = 2 * math.pi * u
    return 0.020 + 0.016 * math.sin(3 * a + 1) + 0.010 * math.sin(7 * a) + 0.005 * math.sin(17 * a + 2)
def mix(a, b, t):
    return tuple(x + (y - x) * t for x, y in zip(a, b))
rows = []
for y in range(H):
    row = bytearray([0])
    v = (y + 0.5) / H
    for x in range(W):
        u = (x + 0.5) / W
        up = 0.5 - v                                # 0.5 straight up, 0 at the horizon
        if abs(u - 0.5) < 0.004 and -0.02 < up < 0.09:
            c = (200, 50, 40)
        elif abs(u - 0.75) < 0.004 and -0.02 < up < 0.09:
            c = (50, 90, 200)
        elif up < hills(u):
            c = mix((70, 84, 70), (48, 52, 44), min(1.0, (hills(u) - up) * 5))
        else:
            c = mix((246, 190, 140), (78, 104, 160), min(1.0, (max(up, 0.0) / 0.5) ** 0.6))
            streak = math.sin(2 * math.pi * (u * 4 + up * 9)) * math.sin(math.pi * up * 14)
            c = mix(c, (255, 226, 200), max(0.0, streak - 0.55) * 0.9)
        row += bytes(int(max(0, min(255, round(p)))) for p in c)
    rows.append(bytes(row))
def chunk(t, d):
    return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 2, 0, 0, 0)) \
    + chunk(b'IDAT', zlib.compress(b''.join(rows), 9)) + chunk(b'IEND', b'')
open(sys.argv[1], 'wb').write(png)
