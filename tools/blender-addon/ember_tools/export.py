"""Check and export a scene as glTF for Ember; the live link on save."""

import os
import shutil
import tempfile

import bpy
from bpy.app.handlers import persistent

from . import checks
from . import preferences
from . import scene as S

last_problems = {}   # scene name -> the latest check's problems (shown by the panel; not saved)
last_result = {}     # scene name -> one line about the latest export


def check_scene(scene, proj=None):
    proj = proj or preferences.current_project()
    s = S.settings(scene)
    problems = checks.check(S.nodes(scene), proj, s.cell_size, s.export_path)
    last_problems[scene.name] = problems
    return problems


def _gltf(target, collection):
    # Lights in RAW mode: a light's Power in Blender is written as its glTF intensity, which the engine uses as is.
    options = dict(filepath=target, export_format='GLTF_SEPARATE', export_extras=True, export_yup=True,
                   export_lights=True, export_import_convert_lighting_mode='RAW', export_cameras=False,
                   export_apply=True, use_selection=False)
    if collection:
        options["collection"] = collection
    bpy.ops.export_scene.gltf(**options)


def export_scene(scene, skip_checks=False):
    """Checks, then exports into the assets folder. Returns (problems, written path or None).
    skip_checks is for tests that need the engine to see a broken file."""
    proj = preferences.current_project()
    problems = check_scene(scene, proj)
    s = S.settings(scene)
    if (checks.has_errors(problems) and not skip_checks) or not proj.assets_dir or not s.export_path:
        last_result[scene.name] = "Not exported: fix the errors first"
        return problems, None
    target = os.path.normpath(os.path.join(proj.assets_dir, s.export_path))
    folder = os.path.dirname(target)
    os.makedirs(folder, exist_ok=True)
    temp = tempfile.mkdtemp(prefix="ember-export-")   # outside the assets, so a watching game sees only the result
    try:
        _gltf(os.path.join(temp, os.path.basename(target)), s.collection)
        # Copied over the old files (seen as changes, not deletions), buffers and textures first and the .gltf last,
        # so a watching game never reads a new .gltf with old buffers.
        names = sorted(os.listdir(temp), key=lambda n: n.lower().endswith(".gltf"))
        for name in names:
            shutil.copyfile(os.path.join(temp, name), os.path.join(folder, name))
    finally:
        shutil.rmtree(temp, ignore_errors=True)
    count = len(S.exported_objects(scene))
    last_result[scene.name] = "Exported %s (%d nodes)" % (s.export_path, count)
    return problems, target


@persistent
def on_save(_dummy=None):
    scene = bpy.context.scene
    if scene is None or not S.settings(scene).live_link:
        return
    problems, written = export_scene(scene)
    for p in problems:
        print("Ember:", p)
    print("Ember:", last_result.get(scene.name, ""))
