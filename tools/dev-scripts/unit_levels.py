"""Makes the simpler models of an animated unit for DetailLevels (F3-143), in Blender without a window:

blender -b --factory-startup -P tools/dev-scripts/unit_levels.py -- in.glb out-folder/name Clip_A,Clip_B 0.27 0.08

writes name.glb (whole), name-middle.glb and name-far.glb with the shares of the triangles given, all with the same
bones and only the clips named. Weights and texture places are kept.
"""
import sys

import bpy

source, target, clips, *shares = sys.argv[sys.argv.index("--") + 1:]
clips = clips.split(",")


def levels():
    for suffix, share in zip(["", "-middle", "-far"], [1.0] + [float(s) for s in shares]):
        bpy.ops.wm.read_factory_settings(use_empty=True)
        bpy.ops.import_scene.gltf(filepath=source)
        have = {a.name for a in bpy.data.actions}
        missing = [c for c in clips if c not in have]
        if missing:
            raise SystemExit(f"no clip {missing}; there are {sorted(have)}")
        for rig in bpy.data.objects:
            if rig.animation_data:
                for track in list(rig.animation_data.nla_tracks):
                    if track.name not in clips:
                        rig.animation_data.nla_tracks.remove(track)
        for action in list(bpy.data.actions):
            if action.name not in clips:
                bpy.data.actions.remove(action)
        before = after = 0
        for o in [o for o in bpy.data.objects if o.type == "MESH"]:
            if not o.data.uv_layers or o.name.startswith("Icosphere"):
                bpy.data.objects.remove(o)   # what the importer adds to show bones
                continue
            before += len(o.data.polygons)
            if share < 1.0:
                bpy.context.view_layer.objects.active = o
                bpy.ops.object.mode_set(mode="EDIT")
                bpy.ops.mesh.select_all(action="SELECT")
                bpy.ops.mesh.remove_doubles(threshold=0.0005)   # corners split at texture seams tear otherwise
                bpy.ops.object.mode_set(mode="OBJECT")
                m = o.modifiers.new("less", "DECIMATE")
                m.ratio = share
                bpy.ops.object.modifier_move_to_index(modifier="less", index=0)
                bpy.ops.object.modifier_apply(modifier="less")
                for p in o.data.polygons:
                    p.use_smooth = False
            after += len(o.data.polygons)
        bpy.ops.export_scene.gltf(filepath=target + suffix + ".glb", export_format="GLB", export_yup=True,
                                  export_animation_mode="ACTIONS", export_force_sampling=False,
                                  export_optimize_animation_size=False)
        print(f"LEVEL {target}{suffix}.glb: {after} of {before} triangles")


levels()
