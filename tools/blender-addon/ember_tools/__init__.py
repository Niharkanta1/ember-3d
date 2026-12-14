"""Ember Tools (F3-037): mark, check and export Ember3D levels and room modules from Blender."""

import bpy

from . import export, panel, preferences, scene

_CLASSES = (preferences.EmberPreferences, scene.EmberSceneSettings) + panel.CLASSES


def register():
    for cls in _CLASSES:
        bpy.utils.register_class(cls)
    bpy.types.Scene.gltf_ember = bpy.props.PointerProperty(type=scene.EmberSceneSettings)
    if export.on_save not in bpy.app.handlers.save_post:
        bpy.app.handlers.save_post.append(export.on_save)


def unregister():
    if export.on_save in bpy.app.handlers.save_post:
        bpy.app.handlers.save_post.remove(export.on_save)
    del bpy.types.Scene.gltf_ember
    for cls in reversed(_CLASSES):
        bpy.utils.unregister_class(cls)
