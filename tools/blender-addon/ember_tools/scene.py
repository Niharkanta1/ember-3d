"""Blender objects to plain check records, and Ember's per-scene settings."""

import bpy
from mathutils import Matrix

from .checks import Node

# Blender -> glTF axes, as the glTF exporter applies them with +Y up: glTF (x, y, z) = Blender (x, z, -y).
_TO_GLTF = Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, -1, 0, 0), (0, 0, 0, 1)))
_FROM_GLTF = _TO_GLTF.inverted()


class EmberSceneSettings(bpy.types.PropertyGroup):
    """Stored in the .blend as scene.gltf_ember. The glTF exporter skips custom properties whose names start with
    "gltf", so these never reach the exported file's extras."""
    export_path: bpy.props.StringProperty(
        name="Export path", description="Where the scene is exported, relative to the game's assets folder",
        default="levels/level.gltf")
    collection: bpy.props.StringProperty(
        name="Collection", description="Export only this collection (empty: the whole scene)", default="")
    cell_size: bpy.props.FloatProperty(
        name="Cell size", description="The game's room grid cell, in metres (RoomModules)", default=12.0,
        min=0.1, unit='LENGTH')
    live_link: bpy.props.BoolProperty(
        name="Live link", description="Check and export every time the .blend is saved", default=False)


def settings(scene):
    return scene.gltf_ember


def plain(value):
    """An IDProperty value as plain Python, as the glTF exporter writes it to extras."""
    if hasattr(value, "to_dict"):
        return {k: plain(v) for k, v in value.to_dict().items()}
    if hasattr(value, "to_list"):
        return [plain(v) for v in value.to_list()]
    if isinstance(value, dict):
        return {k: plain(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [plain(v) for v in value]
    return value


def props_of(obj):
    return {k: plain(obj[k]) for k in obj.keys() if not k.startswith("gltf") and not k.startswith("_")}


def to_gltf(matrix):
    return _TO_GLTF @ matrix @ _FROM_GLTF


def from_gltf(matrix):
    return _FROM_GLTF @ matrix @ _TO_GLTF


def flat(matrix):
    """A 4x4 matrix as 16 floats, column-major."""
    return tuple(matrix[r][c] for c in range(4) for r in range(4))


def exported_objects(scene):
    s = settings(scene)
    if s.collection:
        coll = bpy.data.collections.get(s.collection)
        return list(coll.all_objects) if coll else []
    return list(scene.objects)


def node(obj):
    return Node(obj.name, props_of(obj), flat(to_gltf(obj.matrix_world)),
                obj.type == 'MESH', obj.type == 'MESH' and len(obj.modifiers) > 0)


def nodes(scene):
    return [node(o) for o in exported_objects(scene)]


def room_node(scene):
    for o in exported_objects(scene):
        if "room" in o.keys() and "socket" not in o.keys():
            return o
    return None
