"""Runs inside Blender: blender --background --factory-startup --python-exit-code 1 --python run_tests.py --
<export folder> <schema file>

1. The add-on's unit tests (unittest, test_*.py beside this file).
2. The sample scenes (assets-src/blender/sample_scenes.py): build, check (the errors must be exactly the expected
   ones), export into <export folder>, which also gets the test project's manifest and prefabs. Error samples are
   exported without the checks so the engine test (BlenderExportTest) can show the engine refuses them too.
"""

import os
import shutil
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ADDON = os.path.dirname(HERE)
ROOT = os.path.dirname(os.path.dirname(ADDON))
sys.path[:0] = [ADDON, os.path.join(ROOT, "assets-src", "blender"), HERE]

import bpy  # noqa: E402

import ember_tools  # noqa: E402


def main(export_dir, schema_file):
    ember_tools.register()
    failures = []
    suite = unittest.defaultTestLoader.discover(HERE, pattern="test_*.py")
    result = unittest.TextTestRunner(verbosity=1).run(suite)
    if not result.wasSuccessful():
        failures.append("unit tests: %d failures, %d errors" % (len(result.failures), len(result.errors)))

    from ember_tools import export, preferences
    import sample_scenes

    shutil.rmtree(export_dir, ignore_errors=True)
    shutil.copytree(os.path.join(HERE, "project"), export_dir)
    preferences.override(export_dir, schema_file)
    scene = bpy.context.scene
    for name, path, build, expected in sample_scenes.SAMPLES:
        sample_scenes.clear()
        build()
        bpy.context.view_layer.update()
        scene.gltf_ember.export_path = path
        scene.gltf_ember.cell_size = sample_scenes.CELL
        problems, written = export.export_scene(scene, skip_checks=bool(expected))
        errors = [str(p) for p in problems if p.error]
        warnings = [str(p) for p in problems if not p.error]
        ok = len(errors) == len(expected) and all(any(e in err for err in errors) for e in expected)
        ok = ok and written is not None and not warnings
        print("%-16s %s  errors=%s warnings=%s" % (name, "ok  " if ok else "FAIL", errors, warnings))
        if not ok:
            failures.append(name)
    print("Samples exported to", export_dir)
    if failures:
        print("FAILED:", ", ".join(failures))
        sys.exit(1)
    print("All Blender checks passed")


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    if len(args) != 2:
        sys.exit("usage: blender --background --python run_tests.py -- <export folder> <schema file>")
    main(os.path.abspath(args[0]), os.path.abspath(args[1]))
