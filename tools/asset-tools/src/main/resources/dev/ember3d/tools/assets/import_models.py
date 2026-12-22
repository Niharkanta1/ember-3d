"""Turns FBX and OBJ files into glTF for Ember3D (F3-106). Runs in Blender, without a window:

    blender --background --factory-startup --python-exit-code 1 --python import_models.py -- job.json

The job: {"files": [{"source", "target", "scale", "pivot": "file" | "base"}], "images": {"<name in lower case>": path},
"materials": {"<model>": {"<material>": "<texture>"}}, "bones": most,
"report": path}. One JSON line a file goes to the report as soon
as the file is done, so that a file that ends Blender costs only itself.
"""

import json
import os
import re
import shutil
import sys

import bpy
from mathutils import Matrix, Vector

READABLE = (".png", ".jpg", ".jpeg")   # what the engine loads


def stem(path):
    name = path.replace("\\", "/").rsplit("/", 1)[-1]
    return name.rsplit(".", 1)[0].lower()


def bring_in(source):
    lower = source.lower()
    if lower.endswith(".obj"):
        bpy.ops.wm.obj_import(filepath=source)
    elif hasattr(bpy.ops.wm, "fbx_import"):   # also reads the FBX written as text, which the older one refuses
        bpy.ops.wm.fbx_import(filepath=source)
    else:
        bpy.ops.import_scene.fbx(filepath=source)


def curves():
    """Every animation curve, in Blender's old and new actions."""
    for action in bpy.data.actions:
        if getattr(action, "layers", None):
            for layer in action.layers:
                for strip in layer.strips:
                    for bag in strip.channelbags:
                        yield from bag.fcurves
        else:
            yield from getattr(action, "fcurves", [])


def straighten(scale):
    """Turns and sizes go into the vertices and bones, so that every node of the model has scale 1."""
    objects = [o for o in bpy.data.objects if o.type in {"MESH", "ARMATURE", "EMPTY"}]
    if scale != 1.0:
        for o in objects:
            if o.parent is None:
                o.matrix_world = Matrix.Scale(scale, 4) @ o.matrix_world
        bpy.context.view_layer.update()
    for o in objects:
        if o.type == "ARMATURE":
            factor = o.matrix_world.to_scale().x
            if abs(factor - 1.0) > 1e-6:   # bones move in the skeleton's own units
                for curve in curves():
                    if curve.data_path.startswith("pose.bones") and curve.data_path.endswith("location"):
                        for key in curve.keyframe_points:
                            for point in (key.co, key.handle_left, key.handle_right):
                                point.y *= factor
    for o in objects:
        if o.data is not None and o.data.users > 1:
            o.data = o.data.copy()   # shared data cannot take a turn of its own
    bpy.ops.object.select_all(action="DESELECT")
    for o in objects:
        o.select_set(True)
    if objects:
        bpy.context.view_layer.objects.active = objects[0]
        bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)


def spare_bones(most):
    """Removes bones at the ends that move no vertex, while a skeleton has more than the engine can draw."""
    removed = 0
    for rig in [o for o in bpy.data.objects if o.type == "ARMATURE"]:
        used = set()
        for o in bpy.data.objects:
            if o.type == "MESH":
                names = {g.index: g.name for g in o.vertex_groups}
                used |= {names[g.group] for v in o.data.vertices for g in v.groups if g.weight > 0 and g.group in names}
        if len(rig.data.bones) <= most:
            continue
        bpy.context.view_layer.objects.active = rig
        bpy.ops.object.mode_set(mode="EDIT")
        bones = rig.data.edit_bones
        while len(bones) > most:
            ends = [b for b in bones if not b.children and b.name not in used]
            if not ends:
                break
            for bone in ends[:len(bones) - most]:
                bones.remove(bone)
                removed += 1
        bpy.ops.object.mode_set(mode="OBJECT")
    return removed


def to_base():
    """The model's origin goes to the middle of its base."""
    corners = [o.matrix_world @ Vector(c) for o in bpy.data.objects if o.type == "MESH" for c in o.bound_box]
    if not corners:
        return
    low = [min(c[i] for c in corners) for i in range(3)]
    high = [max(c[i] for c in corners) for i in range(3)]
    move = Matrix.Translation((-(low[0] + high[0]) / 2, -(low[1] + high[1]) / 2, -low[2]))
    for o in bpy.data.objects:
        if o.parent is None:
            o.matrix_world = move @ o.matrix_world


def find_image(name, images):
    """A texture by its name, or by the longest name that it begins with (..._01_A_2k is ..._01)."""
    if not name:
        return None
    name = stem(name)
    if name in images:
        return images[name]
    begins = [known for known in images if len(known) > 5 and name.startswith(known)]
    return images[max(begins, key=len)] if begins else None


def base_colour(material):
    """The shader node of a material, and the picture node of its colour or None."""
    material.use_nodes = True
    nodes = material.node_tree.nodes
    shader = next((n for n in nodes if n.type == "BSDF_PRINCIPLED"), None)
    if shader is None:
        return None, None
    links = shader.inputs["Base Color"].links
    picture = links[0].from_node if links and links[0].from_node.type == "TEX_IMAGE" else None
    return shader, picture


def textures(job, model, folder):
    """Finds each material's texture, puts it once into the folder, and names those that are missing."""
    missing = []
    named = job["materials"].get(re.sub(r"^s[mk]_", "", model.lower()), {})
    for material in {s.material for o in bpy.data.objects if o.type == "MESH" for s in o.material_slots if s.material}:
        shader, picture = base_colour(material)
        if shader is None:
            continue
        own = picture.image.filepath_raw if picture is not None and picture.image is not None else ""
        there = bpy.path.abspath(own) if own else ""
        path = there if there and os.path.isfile(there) else None
        path = path or find_image(own, job["images"])
        listed = named.get(re.sub(r"\.\d+$", "", material.name).lower())
        if path is None and (listed or named):
            # The list of the pack; a model with one texture needs no matching names.
            path = find_image(listed or (list(set(named.values()))[0] if len(set(named.values())) == 1 else ""),
                              job["images"])
        if path is None:
            if own:
                missing.append(own.replace("\\", "/").rsplit("/", 1)[-1])
            if picture is not None:
                material.node_tree.nodes.remove(picture)
            continue
        image = bpy.data.images.load(path, check_existing=True)
        os.makedirs(folder, exist_ok=True)
        if path.lower().endswith(READABLE):
            target = os.path.join(folder, os.path.basename(path))
            if not os.path.exists(target) or os.path.getsize(target) != os.path.getsize(path):
                shutil.copyfile(path, target)
        else:
            target = os.path.join(folder, os.path.basename(path).rsplit(".", 1)[0] + ".png")
            if not os.path.exists(target):
                image.file_format = "PNG"
                image.save(filepath=target)
        if picture is None:
            picture = material.node_tree.nodes.new("ShaderNodeTexImage")
            shader.inputs["Base Color"].default_value = (1, 1, 1, 1)
            material.node_tree.links.new(picture.outputs["Color"], shader.inputs["Base Color"])
        picture.image = bpy.data.images.load(target, check_existing=True)
    return sorted(set(missing))


def convert(job, entry):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    source, target = entry["source"], entry["target"]
    bring_in(source)
    for o in list(bpy.data.objects):
        if o.type not in {"MESH", "ARMATURE", "EMPTY"}:
            bpy.data.objects.remove(o)
    if not any(o.type in {"MESH", "ARMATURE"} for o in bpy.data.objects):
        raise ValueError("it has no meshes")
    bpy.context.view_layer.update()
    straighten(entry.get("scale", 1.0))
    removed = spare_bones(job["bones"])
    if entry.get("pivot") == "base":
        to_base()
    folder = os.path.dirname(target)
    missing = textures(job, os.path.basename(source).rsplit(".", 1)[0], os.path.join(folder, "textures"))
    os.makedirs(folder, exist_ok=True)
    bpy.ops.export_scene.gltf(filepath=target, export_format="GLTF_SEPARATE", export_keep_originals=True,
                              export_cameras=False, export_lights=False, export_yup=True, export_extras=True,
                              export_animations=bool(bpy.data.actions))
    return {"missingTextures": missing, "removedBones": removed}


def main():
    with open(sys.argv[sys.argv.index("--") + 1], encoding="utf-8") as f:
        job = json.load(f)
    for entry in job["files"]:
        with open(job["report"], "a", encoding="utf-8") as report:
            report.write(json.dumps({"started": entry["source"]}) + "\n")
        try:
            result = {"source": entry["source"], "ok": True, **convert(job, entry)}
        except Exception as e:  # one file must not stop the others
            result = {"source": entry["source"], "ok": False, "problem": str(e).strip() or type(e).__name__}
        with open(job["report"], "a", encoding="utf-8") as report:
            report.write(json.dumps(result) + "\n")


main()
