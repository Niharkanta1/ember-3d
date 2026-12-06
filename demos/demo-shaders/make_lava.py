# Writes demo-shaders' tileable 64x64 lava texture (F3-016) with only the standard library:
#   python make_lava.py core/assets/textures/lava.png
import math, random, struct, sys, zlib
N, CELLS = 64, 8
random.seed(16)
grid = [[random.random() for _ in range(CELLS)] for _ in range(CELLS)]
def noise(x, y, cells):
    gx, gy = x * cells / N, y * cells / N
    ix, iy = int(gx), int(gy)
    fx, fy = gx - ix, gy - iy
    ux, uy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    s = CELLS // cells
    g = lambda i, j: grid[(j % cells) * s % CELLS][(i % cells) * s % CELLS]
    a = g(ix, iy) + (g(ix + 1, iy) - g(ix, iy)) * ux
    b = g(ix, iy + 1) + (g(ix + 1, iy + 1) - g(ix, iy + 1)) * ux
    return a + (b - a) * uy
rows = []
for y in range(N):
    row = bytearray([0])
    for x in range(N):
        n = 0.6 * noise(x, y, 4) + 0.4 * noise(x, y, 8)
        crack = abs(n - 0.5)   # bright veins where the noise crosses its middle
        if crack < 0.035:
            c = (255, 226, 120)
        elif crack < 0.08:
            c = (255, 130, 30)
        elif n > 0.5:
            c = (120, 28, 14)
        else:
            c = (70, 16, 12)
        row += bytes(c) + b'\xff'
    rows.append(bytes(row))
def chunk(t, d):
    return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', N, N, 8, 6, 0, 0, 0)) \
    + chunk(b'IDAT', zlib.compress(b''.join(rows), 9)) + chunk(b'IEND', b'')
open(sys.argv[1], 'wb').write(png)
