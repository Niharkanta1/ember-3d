"""Sample scenes for the Ember Blender add-on (F3-037), built with the add-on's own functions.

Each sample is (name, export path, build function, expected errors). Expected errors are substrings, one per error
the add-on's check must report; good samples expect none. tools/blender-addon/tests/run_tests.py builds, checks and
exports them; ember-core's BlenderExportTest loads the exports with the engine.
"""

import math

import bpy

from ember_tools import panel
from ember_tools import properties as P

CELL = 12.0


def clear():
    scene = bpy.context.scene
    for obj in list(scene.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    for mesh in list(bpy.data.meshes):
        if mesh.users == 0:
            bpy.data.meshes.remove(mesh)
    for light in list(bpy.data.lights):
        if light.users == 0:
            bpy.data.lights.remove(light)


def box(name, center, size):
    """A box mesh object; center and size in Blender axes (Z up)."""
    hx, hy, hz = (s / 2 for s in size)
    verts = [(x * hx, y * hy, z * hz) for x in (-1, 1) for y in (-1, 1) for z in (-1, 1)]
    faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    obj = bpy.data.objects.new(name, mesh)
    obj.location = center
    bpy.context.scene.collection.objects.link(obj)
    return obj


def empty(name, location=(0, 0, 0)):
    obj = bpy.data.objects.new(name, None)
    obj.location = location
    bpy.context.scene.collection.objects.link(obj)
    return obj


def marker(obj, kind, **values):
    P.set_marker(obj, kind)
    for key, value in values.items():
        obj[key] = value
    return obj


def room(width, depth, **values):
    return marker(empty("room"), "room", width=width, depth=depth, **values)


def socket(name, rough_location, width, depth, tag="door"):
    """A socket dropped near its edge, then snapped like the panel's Snap to Edge button."""
    obj = marker(empty(name, rough_location), "socket", socket=tag)
    bpy.context.view_layer.update()
    panel.snap_socket(obj, width, depth, CELL)
    return obj


def floor(width, depth):
    """Floor slab under a width x depth footprint: cells spread along Blender +X and -Y from the origin."""
    return box("floor", ((width - 1) * CELL / 2, -(depth - 1) * CELL / 2, -0.1), (width * CELL, depth * CELL, 0.2))


# ---- good samples ----

def level_room():
    box("floor", (0, 0, -0.1), (12, 12, 0.2))
    for name, center, size in (("wall-n", (0, 6, 1.5), (12, 0.4, 3)), ("wall-s", (0, -6, 1.5), (12, 0.4, 3)),
                               ("wall-e", (6, 0, 1.5), (0.4, 12, 3)), ("wall-w", (-6, 0, 1.5), (0.4, 12, 3))):
        box(name, center, size)["collider"] = "box"
    column = box("column", (2, 2, 1.5), (0.8, 0.8, 3))
    column["collider"] = "circle"
    column["Outline.width"] = 2.0
    crate = marker(box("crate-1", (-2, 1, 0.5), (1, 1, 1)), "prefab", prefab="prefab.crate")
    crate["Outline.width"] = 3.0
    marker(empty("spawn-player", (0, -3, 0)), "spawn", spawn="player")
    zone = box("zone", (3, -3, 1), (2, 2, 2))
    zone["collider"] = "box"
    zone[P.TRIGGER_KEY] = True
    zone["hidden"] = True
    # A cube sized by object scale and turned, as Blender's Add > Cube and S / R make it (not by its vertices).
    slab = box("slab", (-3, -3, 0.25), (2, 2, 2))
    slab.scale = (1.5, 0.5, 0.25)
    slab.rotation_euler = (0, 0, math.radians(30))
    light = bpy.data.objects.new("lamp", bpy.data.lights.new("lamp", 'POINT'))
    light.location = (0, 0, 4)
    light.data.energy = 25.0   # exported RAW: the engine's PointLight.intensity
    bpy.context.scene.collection.objects.link(light)


def room_hall():
    room(2, 1, weight=2.0, tags="hall, small")
    floor(2, 1)
    socket("socket-w", (-5.5, -0.3, 0), 2, 1)
    socket("socket-e", (17.6, 0.2, 0), 2, 1)["width"] = 2.5
    marker(box("crate-1", (3, -2, 0.5), (1, 1, 1)), "prefab", prefab="prefab.crate")["Outline.width"] = 3.0


def room_cross():
    room(1, 1)
    floor(1, 1)
    for name, at in (("socket-n", (0, -5.8, 0)), ("socket-e", (5.9, 0.1, 0)), ("socket-s", (0.2, 5.7, 0)),
                     ("socket-w", (-5.9, 0, 0))):
        socket(name, at, 1, 1)


# ---- one error each ----

def _crate(**values):
    obj = marker(box("crate-1", (0, 0, 0.5), (1, 1, 1)), "prefab", prefab="prefab.crate")
    for key, value in values.items():
        obj[key] = value
    return obj


def bad_prefab():
    _crate(prefab="prefab.crat")


def bad_component():
    _crate(**{"Glow.power": 1.0})


def bad_field():
    _crate(**{"Outline.widht": 3.0})


def bad_value():
    _crate(**{"Outline.width": "wide"})


def bad_enum():
    box("wall", (0, 0, 1), (4, 0.4, 2))["Collider.shape"] = "SQUARE"


def bad_collider():
    box("wall", (0, 0, 1), (4, 0.4, 2))["collider"] = "sphere"


def room_off_edge():
    room(2, 1)
    socket("socket-e", (17.6, 0, 0), 2, 1).location.x += 0.4


def room_facing_in():
    room(2, 1)
    socket("socket-e", (17.6, 0, 0), 2, 1).rotation_euler.z += math.pi


def room_two_rooms():
    room(1, 1)
    marker(empty("room-2"), "room", width=1, depth=1)


def room_same_edge():
    room(1, 1)
    socket("socket-a", (5.9, 0, 0), 1, 1)
    socket("socket-b", (5.8, 0.02, 0), 1, 1)


SAMPLES = [
    ("level-room", "levels/level-room.gltf", level_room, []),
    ("room-hall", "rooms/room-hall.gltf", room_hall, []),
    ("room-cross", "rooms/room-cross.gltf", room_cross, []),
    ("bad-prefab", "errors/bad-prefab.gltf", bad_prefab, ['crate-1: unknown prefab "prefab.crat"']),
    ("bad-component", "errors/bad-component.gltf", bad_component, ['crate-1: unknown component "Glow"']),
    ("bad-field", "errors/bad-field.gltf", bad_field, ['crate-1: unknown field "widht"']),
    ("bad-value", "errors/bad-value.gltf", bad_value, ["crate-1: Outline.width: expected a number"]),
    ("bad-enum", "errors/bad-enum.gltf", bad_enum, ['wall: Collider.shape: "SQUARE" is not a']),
    ("bad-collider", "errors/bad-collider.gltf", bad_collider, ['wall: collider must be "box" or "circle"']),
    ("room-off-edge", "errors/room-off-edge.gltf", room_off_edge,
     ["socket-e: socket is 0.40 m from the middle of the nearest outer edge"]),
    ("room-facing-in", "errors/room-facing-in.gltf", room_facing_in,
     ["socket-e: socket's +Z must point out of the room"]),
    ("room-two-rooms", "errors/room-two-rooms.gltf", room_two_rooms, ["is already the room node"]),
    ("room-same-edge", "errors/room-same-edge.gltf", room_same_edge, ["is on the same edge"]),
]
