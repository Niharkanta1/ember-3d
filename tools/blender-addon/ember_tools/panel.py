"""The "Ember" panel (3D view sidebar) and its operators. Every operator edits the object's custom properties only."""

import math

import bpy
from mathutils import Matrix, Vector

from . import export
from . import grid
from . import preferences
from . import properties as P
from . import scene as S

MARKER_LABELS = {"none": "None", "prefab": "Prefab", "spawn": "Spawn", "room": "Room", "socket": "Socket"}


def _obj(context):
    return context.active_object


class EMBER_OT_set_marker(bpy.types.Operator):
    """Make the object one kind of Ember node (removes the other kinds' properties)"""
    bl_idname = "ember.set_marker"
    bl_label = "Set Marker"
    bl_options = {'REGISTER', 'UNDO'}
    marker: bpy.props.EnumProperty(items=[(m, MARKER_LABELS[m], "") for m in P.MARKERS])

    def execute(self, context):
        P.set_marker(_obj(context), self.marker)
        return {'FINISHED'}


def _prefab_items(self, context):
    return [(i, i, "") for i in preferences.current_project(context).prefab_ids()] or [("", "(no prefabs)", "")]


class EMBER_OT_pick_prefab(bpy.types.Operator):
    """Pick a prefab from the game's manifest"""
    bl_idname = "ember.pick_prefab"
    bl_label = "Pick Prefab"
    bl_options = {'REGISTER', 'UNDO'}
    bl_property = "prefab"
    prefab: bpy.props.EnumProperty(items=_prefab_items)

    def invoke(self, context, event):
        context.window_manager.invoke_search_popup(self)
        return {'RUNNING_MODAL'}

    def execute(self, context):
        if self.prefab:
            _obj(context)["prefab"] = self.prefab
        return {'FINISHED'}


class EMBER_OT_set_collider(bpy.types.Operator):
    """Give the node's entity a collider from its mesh bounds (F3-023)"""
    bl_idname = "ember.set_collider"
    bl_label = "Set Collider"
    bl_options = {'REGISTER', 'UNDO'}
    shape: bpy.props.EnumProperty(items=[("none", "None", ""), ("box", "Box", ""), ("circle", "Circle", "")])

    def execute(self, context):
        P.set_word(_obj(context), "collider", self.shape)
        return {'FINISHED'}


class EMBER_OT_set_word(bpy.types.Operator):
    """Give the node's entity a component that fits its mesh, such as a physics body (F3-062)"""
    bl_idname = "ember.set_word"
    bl_label = "Set From Mesh"
    bl_options = {'REGISTER', 'UNDO'}
    key: bpy.props.StringProperty()
    value: bpy.props.StringProperty()

    def execute(self, context):
        P.set_word(_obj(context), self.key, self.value)
        return {'FINISHED'}


class EMBER_OT_toggle(bpy.types.Operator):
    """Turn a true/false Ember property on or off"""
    bl_idname = "ember.toggle"
    bl_label = "Toggle"
    bl_options = {'REGISTER', 'UNDO'}
    key: bpy.props.StringProperty()

    def execute(self, context):
        obj = _obj(context)
        if self.key in obj.keys():
            del obj[self.key]
        else:
            obj[self.key] = True
        return {'FINISHED'}


def _field_items(self, context):
    obj = _obj(context)
    have = set(obj.keys()) if obj else set()
    project = preferences.current_project(context)
    keys = [k for k in project.field_keys() if k not in have]
    # Blender needs the texts to live on
    _field_items.kept = [(k, k, P.help_text(project.field(*P.split_field(k)))) for k in keys]
    return _field_items.kept or [("", "(no schema)", "")]


class EMBER_OT_add_field(bpy.types.Operator):
    """Set a component field on this node (from the game's component schema)"""
    bl_idname = "ember.add_field"
    bl_label = "Add Component Field"
    bl_options = {'REGISTER', 'UNDO'}
    bl_property = "key"
    key: bpy.props.EnumProperty(items=_field_items)

    def invoke(self, context, event):
        context.window_manager.invoke_search_popup(self)
        return {'RUNNING_MODAL'}

    def execute(self, context):
        if not self.key:
            return {'CANCELLED'}
        proj = preferences.current_project(context)
        spec = proj.field(*P.split_field(self.key)) or {}
        value = P.default_value(spec)
        kind = spec.get("kind")
        if value is None:
            value = {"string": "", "enum": (spec.get("values") or [""])[0]}.get(kind, {})
        if kind in ("rectangle", "stringMap") and not isinstance(value, dict):
            value = {}
        _obj(context)[self.key] = value
        return {'FINISHED'}


class EMBER_OT_remove_key(bpy.types.Operator):
    """Remove this property from the node"""
    bl_idname = "ember.remove_key"
    bl_label = "Remove"
    bl_options = {'REGISTER', 'UNDO'}
    key: bpy.props.StringProperty()

    def execute(self, context):
        obj = _obj(context)
        if self.key in obj.keys():
            del obj[self.key]
        return {'FINISHED'}


class EMBER_OT_set_enum(bpy.types.Operator):
    """Choose one of the field's values"""
    bl_idname = "ember.set_enum"
    bl_label = "Choose Value"
    bl_options = {'REGISTER', 'UNDO'}
    bl_property = "value"
    key: bpy.props.StringProperty()

    def _items(self, context):
        spec = preferences.current_project(context).field(*P.split_field(self.key)) or {}
        return [(v, v, "") for v in spec.get("values", [])] or [("", "(none)", "")]

    value: bpy.props.EnumProperty(items=_items)

    def invoke(self, context, event):
        context.window_manager.invoke_search_popup(self)
        return {'RUNNING_MODAL'}

    def execute(self, context):
        if self.value:
            _obj(context)[self.key] = self.value
        return {'FINISHED'}


def _room_size(context):
    room = S.room_node(context.scene)
    if room is None:
        return None
    w, d = room.get("width"), room.get("depth")
    if not isinstance(w, (int, float)) or not isinstance(d, (int, float)) or w < 1 or d < 1:
        return None
    return int(w), int(d)


class EMBER_OT_snap_socket(bpy.types.Operator):
    """Move and turn the socket onto the nearest outer edge middle of the room's footprint, facing out"""
    bl_idname = "ember.snap_socket"
    bl_label = "Snap to Edge"
    bl_options = {'REGISTER', 'UNDO'}

    @classmethod
    def poll(cls, context):
        obj = _obj(context)
        return obj is not None and "socket" in obj.keys() and _room_size(context) is not None

    def execute(self, context):
        obj = _obj(context)
        snap_socket(obj, *_room_size(context), S.settings(context.scene).cell_size)
        return {'FINISHED'}


def snap_socket(obj, width, depth, cell):
    """Places obj on its nearest outer edge, facing out; keeps its scale."""
    m = S.to_gltf(obj.matrix_world)
    x, z, yaw = grid.snap(m[0][3], m[2][3], width, depth, cell)
    bx, by, bz = grid.gltf_to_blender(x, m[1][3], z)
    scale = obj.matrix_world.to_scale()
    obj.matrix_world = (Matrix.Translation(Vector((bx, by, bz))) @ Matrix.Rotation(math.radians(yaw), 4, 'Z')
                        @ Matrix.Diagonal(scale.to_4d()))


def socket_line(context, obj):
    size = _room_size(context)
    if size is None:
        return "No room node with a valid width and depth", True
    m = S.to_gltf(obj.matrix_world)
    edge = grid.nearest_edge(m[0][3], m[2][3], size[0], size[1], S.settings(context.scene).cell_size)
    reason = grid.socket_problem(edge, m[0][2], m[2][2])
    return (reason, True) if reason else (edge.name(), False)


class EMBER_OT_check(bpy.types.Operator):
    """Check the scene against the engine's rules"""
    bl_idname = "ember.check"
    bl_label = "Check"

    def execute(self, context):
        problems = export.check_scene(context.scene)
        errors = sum(1 for p in problems if p.error)
        self.report({'WARNING'} if errors else {'INFO'},
                    "%d errors, %d warnings" % (errors, len(problems) - errors))
        return {'FINISHED'}


class EMBER_OT_export(bpy.types.Operator):
    """Check, then export the scene as glTF into the game's assets"""
    bl_idname = "ember.export"
    bl_label = "Export"

    def execute(self, context):
        problems, written = export.export_scene(context.scene)
        self.report({'INFO'} if written else {'ERROR'}, export.last_result.get(context.scene.name, ""))
        return {'FINISHED'} if written else {'CANCELLED'}


class EMBER_OT_reload(bpy.types.Operator):
    """Read the game's manifest and component schema again"""
    bl_idname = "ember.reload"
    bl_label = "Reload Project"

    def execute(self, context):
        preferences._projects.clear()
        preferences.current_project(context)
        return {'FINISHED'}


def _draw_value(layout, obj, key, spec):
    row = layout.row(align=True)
    if spec and spec.get("kind") == "enum":
        row.label(text=key)
        row.operator(EMBER_OT_set_enum.bl_idname, text=str(obj[key])).key = key
    elif isinstance(obj[key], (int, float, str, bool)) or hasattr(obj[key], "to_list"):
        row.prop(obj, '["%s"]' % key, text=key)
    else:
        row.label(text="%s: %s" % (key, S.plain(obj[key])))
    row.operator(EMBER_OT_remove_key.bl_idname, text="", icon='X').key = key


class EMBER_PT_panel(bpy.types.Panel):
    bl_label = "Ember"
    bl_idname = "EMBER_PT_panel"
    bl_space_type = 'VIEW_3D'
    bl_region_type = 'UI'
    bl_category = "Ember"

    def draw(self, context):
        layout = self.layout
        proj = preferences.current_project(context)
        obj = _obj(context)
        if obj is not None:
            self._draw_object(context, layout, obj, proj)
        self._draw_scene(context, layout, proj)

    def _draw_object(self, context, layout, obj, proj):
        box = layout.box()
        box.label(text=obj.name, icon='OBJECT_DATA')
        marker = P.marker_of(obj.keys())
        row = box.row(align=True)
        for m in P.MARKERS:
            row.operator(EMBER_OT_set_marker.bl_idname, text=MARKER_LABELS[m], depress=(m == marker)).marker = m
        if marker == "prefab":
            row = box.row(align=True)
            row.prop(obj, '["prefab"]', text="Prefab")
            row.operator(EMBER_OT_pick_prefab.bl_idname, text="", icon='VIEWZOOM')
        elif marker == "spawn":
            box.prop(obj, '["spawn"]', text="Tag")
        elif marker == "room":
            for key in ("room", "width", "depth", "weight", "tags"):
                if key in obj.keys():
                    box.prop(obj, '["%s"]' % key, text=key.capitalize())
            box.label(text="Cells spread along Blender +X and -Y from the origin")
        elif marker == "socket":
            box.prop(obj, '["socket"]', text="Tag")
            if "width" in obj.keys():
                box.prop(obj, '["width"]', text="Width (m)")
            text, bad = socket_line(context, obj)
            box.label(text=text, icon='ERROR' if bad else 'CHECKMARK')
            box.operator(EMBER_OT_snap_socket.bl_idname)
        col = box.column(align=True)
        col.label(text="Collision")
        row = col.row(align=True)
        current = obj.get("collider", "none")
        for shape in ("none", "box", "circle"):
            row.operator(EMBER_OT_set_collider.bl_idname, text=shape.capitalize(),
                         depress=(current == shape)).shape = shape
        row = col.row(align=True)
        row.operator(EMBER_OT_toggle.bl_idname, text="Trigger", depress=P.TRIGGER_KEY in obj.keys()).key = \
            P.TRIGGER_KEY
        row.operator(EMBER_OT_toggle.bl_idname, text="Hidden", depress="hidden" in obj.keys()).key = "hidden"
        if marker != "prefab":   # a prefab has its own
            for word, values in proj.words.items():
                col = box.column(align=True)
                col.label(text="Physics body" if word == P.BODY else word.capitalize())
                cells = col.grid_flow(row_major=True, columns=4, even_columns=True, align=True)
                now = obj.get(word, "none")
                for value in ("none", *values):
                    op = cells.operator(EMBER_OT_set_word.bl_idname, text=value.capitalize(), depress=(now == value))
                    op.key = word
                    op.value = value
                if word == P.BODY:
                    col.operator(EMBER_OT_toggle.bl_idname, text="Body is a trigger",
                                 depress=P.BODY_TRIGGER_KEY in obj.keys()).key = P.BODY_TRIGGER_KEY
        col = box.column(align=True)
        col.label(text="Components")
        if proj.components is None:
            col.label(text="No component schema (see preferences)", icon='INFO')
        else:
            shown = (P.TRIGGER_KEY, P.BODY_TRIGGER_KEY)   # as buttons above
            for key in sorted(k for k in obj.keys() if P.is_field_key(k) and k not in shown):
                _draw_value(col, obj, key, proj.field(*P.split_field(key)))
            col.operator(EMBER_OT_add_field.bl_idname, icon='ADD')

    def _draw_scene(self, context, layout, proj):
        s = S.settings(context.scene)
        box = layout.box()
        box.label(text="Scene", icon='SCENE_DATA')
        box.prop(s, "export_path")
        box.prop_search(s, "collection", bpy.data, "collections")
        box.prop(s, "cell_size")
        box.prop(s, "live_link")
        row = box.row(align=True)
        row.operator(EMBER_OT_check.bl_idname, icon='CHECKMARK')
        row.operator(EMBER_OT_export.bl_idname, icon='EXPORT')
        row.operator(EMBER_OT_reload.bl_idname, text="", icon='FILE_REFRESH')
        result = export.last_result.get(context.scene.name)
        if result:
            box.label(text=result)
        for p in export.last_problems.get(context.scene.name, []):
            box.label(text=str(p), icon='ERROR' if p.error else 'INFO')


CLASSES = (EMBER_OT_set_marker, EMBER_OT_pick_prefab, EMBER_OT_set_collider, EMBER_OT_set_word, EMBER_OT_toggle,
           EMBER_OT_add_field, EMBER_OT_remove_key, EMBER_OT_set_enum, EMBER_OT_snap_socket, EMBER_OT_check,
           EMBER_OT_export, EMBER_OT_reload, EMBER_PT_panel)
