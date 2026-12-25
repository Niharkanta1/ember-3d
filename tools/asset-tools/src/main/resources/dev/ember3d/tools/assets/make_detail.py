"""Makes the simpler models of a glTF model for DetailLevels (F3-159). Runs in Blender, without a window:

    blender --background --factory-startup --python-exit-code 1 --python make_detail.py -- job.json

The job: {"source": path, "clips": [names to keep], "levels": [{"target": path, "share": of the triangles}],
"report": path}. The report gets one JSON line for each level.
"""

import json
import math
import sys

import bpy

SHARP = math.radians(40)   # edges that stay edges


def keep_clips(clips):
    for rig in bpy.data.objects:
        if rig.animation_data:
            for track in list(rig.animation_data.nla_tracks):
                if track.name not in clips:
                    rig.animation_data.nla_tracks.remove(track)
    for action in list(bpy.data.actions):
        if action.name not in clips:
            bpy.data.actions.remove(action)


def triangles(mesh):
    mesh.calc_loop_triangles()
    return len(mesh.loop_triangles)


def simplify(thing, share):
    bpy.context.view_layer.objects.active = thing
    if thing.data.users > 1:
        thing.data = thing.data.copy()
    if thing.data.shape_keys:
        thing.shape_key_clear()
    if thing.data.has_custom_normals:
        bpy.ops.mesh.customdata_custom_splitnormals_clear()
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.remove_doubles(threshold=0.0002)   # corners split at texture seams tear otherwise
    bpy.ops.object.mode_set(mode="OBJECT")
    less = thing.modifiers.new("less", "DECIMATE")
    less.ratio = share
    bpy.ops.object.modifier_move_to_index(modifier="less", index=0)
    bpy.ops.object.modifier_apply(modifier="less")
    for polygon in thing.data.polygons:
        polygon.use_smooth = True
    if hasattr(thing.data, "set_sharp_from_angle"):
        thing.data.set_sharp_from_angle(angle=SHARP)
    else:   # before Blender 4.1
        thing.data.use_auto_smooth = True
        thing.data.auto_smooth_angle = SHARP


def make(job, level):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=job["source"])
    keep_clips(set(job["clips"]))
    before = after = 0
    for thing in [o for o in bpy.data.objects if o.type == "MESH"]:
        if thing.name.startswith("Icosphere") and not thing.data.materials:
            bpy.data.objects.remove(thing)   # what the importer adds to show bones
            continue
        before += triangles(thing.data)
        simplify(thing, level["share"])
        after += triangles(thing.data)
    kind = {"export_format": "GLB"} if level["target"].endswith(".glb") else {
        "export_format": "GLTF_SEPARATE", "export_keep_originals": True}
    bpy.ops.export_scene.gltf(filepath=level["target"], export_cameras=False, export_lights=False, export_yup=True,
                              export_extras=True, export_animations=bool(bpy.data.actions), **kind)
    return {"before": before, "after": after}


def main():
    with open(sys.argv[sys.argv.index("--") + 1], encoding="utf-8") as f:
        job = json.load(f)
    for level in job["levels"]:
        done = make(job, level)
        with open(job["report"], "a", encoding="utf-8") as report:
            report.write(json.dumps({"target": level["target"], **done}) + "\n")


main()
