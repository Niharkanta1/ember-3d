"""Add-on preferences: the game's assets folder and its component schema file."""

import bpy

from . import project as project_module

_override = {}      # set by tests and scripts that import the add-on without installing it
_projects = {}


def override(assets_dir, schema_file=""):
    _override["assets"] = assets_dir
    _override["schema"] = schema_file
    _projects.clear()


def _prefs(context):
    addon = context.preferences.addons.get(__package__)
    return addon.preferences if addon else None


def current_project(context=None):
    context = context or bpy.context
    if "assets" in _override:
        assets, schema = _override["assets"], _override["schema"]
    else:
        p = _prefs(context)
        assets, schema = (bpy.path.abspath(p.assets_dir), bpy.path.abspath(p.schema_file)) if p else ("", "")
    key = (assets, schema)
    proj = _projects.get(key)
    if proj is None:
        _projects.clear()
        proj = _projects[key] = project_module.Project(assets, schema)
    else:
        proj.reload_if_changed()
    return proj


class EmberPreferences(bpy.types.AddonPreferences):
    bl_idname = __package__

    assets_dir: bpy.props.StringProperty(
        name="Game assets folder", subtype='DIR_PATH',
        description="The game's core/assets folder: manifest.json is read here and exports are written here")
    schema_file: bpy.props.StringProperty(
        name="Component schema", subtype='FILE_PATH',
        description="ember-component-schema.json (empty: <game>/android/build/generated/)")

    def draw(self, context):
        self.layout.prop(self, "assets_dir")
        self.layout.prop(self, "schema_file")
        proj = current_project(context)
        self.layout.label(text="Schema: " + (proj.schema_file or "-"))
        for w in proj.warnings:
            self.layout.label(text=w, icon='ERROR')
