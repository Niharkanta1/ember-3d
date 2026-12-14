"""F3-035's room grid in glTF space, and the Blender <-> glTF axis change. No bpy: unit-tested anywhere.

glTF is +Y up and Blender +Z up; Blender's glTF exporter writes glTF (x, y, z) = Blender (x, z, -y). A node's glTF +Z
axis is its Blender -Y axis, and a turn about glTF +Y is the same angle about Blender +Z.

Mirrors RoomModules (ember-core): keep SOCKET_TOLERANCE, SOCKET_ANGLE and the edge search in step with it.
"""

import math
from dataclasses import dataclass

SIDES = ("+Z", "+X", "-Z", "-X")
STEP = ((0, 1), (1, 0), (0, -1), (-1, 0))
SOCKET_TOLERANCE = 0.05   # metres, RoomModules.SOCKET_TOLERANCE
SOCKET_ANGLE = 10.0       # degrees, RoomModules.SOCKET_ANGLE
MAX_CELLS = 16            # RoomModules.MAX_CELLS


def blender_to_gltf(x, y, z):
    return x, z, -y


def gltf_to_blender(x, y, z):
    return x, -z, y


@dataclass(frozen=True)
class Edge:
    cell_x: int
    cell_z: int
    side: int
    distance: float   # metres from the socket to the edge's middle

    def name(self):
        return "cell %d, %d, side %s" % (self.cell_x, self.cell_z, SIDES[self.side])


def nearest_edge(x, z, width, depth, cell):
    """The outer cell edge whose middle is nearest to (x, z), in glTF metres from the module origin."""
    half = cell / 2.0
    best = None
    for i in range(width):
        for j in range(depth):
            for side in range(4):
                sx, sz = STEP[side]
                if 0 <= i + sx < width and 0 <= j + sz < depth:
                    continue   # an inner edge
                d = math.hypot(x - (i * cell + sx * half), z - (j * cell + sz * half))
                if best is None or d < best.distance:
                    best = Edge(i, j, side, d)
    return best


def facing_error(fx, fz, side):
    """Degrees between the socket's +Z (fx, fz on XZ) and the side's outward direction; 180 for a vertical +Z."""
    length = math.hypot(fx, fz)
    if length < 1e-6:
        return 180.0
    sx, sz = STEP[side]
    dot = max(-1.0, min(1.0, (fx * sx + fz * sz) / length))
    return math.degrees(math.acos(dot))


def socket_problem(edge, fx, fz):
    """None when a socket at that edge facing (fx, fz) is accepted, else RoomModules' reason."""
    if edge.distance > SOCKET_TOLERANCE:
        return "socket is %.2f m from the middle of the nearest outer edge (%s)" % (edge.distance, edge.name())
    angle = facing_error(fx, fz, edge.side)
    if math.cos(math.radians(angle)) < math.cos(math.radians(SOCKET_ANGLE)):
        return "socket's +Z must point out of the room (%s); it is %.0f degrees off" % (edge.name(), angle)
    return None


def snap(x, z, width, depth, cell):
    """Where a socket near (x, z) belongs: (x, z, yaw degrees about +Y) on the nearest outer edge, facing out."""
    edge = nearest_edge(x, z, width, depth, cell)
    sx, sz = STEP[edge.side]
    half = cell / 2.0
    yaw = math.degrees(math.atan2(sx, sz))
    return edge.cell_x * cell + sx * half, edge.cell_z * cell + sz * half, yaw
