# Writes demo-shaders' 64x64 scorch-mark decal texture (F3-018) with only the standard library:
#   python make_scorch.py core/assets/textures/scorch.png
import math, random, struct, sys, zlib
N = 64
random.seed(18)
lobes = [(random.uniform(0, 2 * math.pi), random.uniform(0.015, 0.05), random.randint(5, 13)) for _ in range(5)]
rows = []
for y in range(N):
    row = bytearray([0])
    for x in range(N):
        dx, dy = (x + 0.5) / N - 0.5, (y + 0.5) / N - 0.5
        r = math.hypot(dx, dy) * 2.0
        a = math.atan2(dy, dx)
        edge = 0.78 + sum(amp * math.sin(k * a + ph) for ph, amp, k in lobes)   # a ragged rim
        t = r / edge
        if t >= 1.0:
            row += bytes((0, 0, 0, 0))
            continue
        alpha = 1.0 - t ** 3                       # soft towards the rim
        core = max(0.0, 1.0 - t / 0.35)            # a glowing ember in the middle
        speck = 0.85 + 0.15 * random.random()
        c = (int((30 + 200 * core) * speck), int((22 + 90 * core * core) * speck), int(18 * speck))
        row += bytes((*c, int(255 * alpha * (0.85 + 0.15 * speck))))
    rows.append(bytes(row))
def chunk(t, d):
    return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', N, N, 8, 6, 0, 0, 0)) \
    + chunk(b'IDAT', zlib.compress(b''.join(rows), 9)) + chunk(b'IEND', b'')
open(sys.argv[1], 'wb').write(png)
