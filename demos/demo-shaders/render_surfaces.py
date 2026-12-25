"""demo-shaders (F3-160): renders the balls of runSurfaceChecks in Blender (Cycles), for the check to compare with.

Usage: blender -b --factory-startup -P render_surfaces.py -- <the folder of make_surface_check.py>
Writes blender.png there: colours of the screen (gamma 2.2, no tone curve), as the check shows them.
"""
import math
import sys
from pathlib import Path

import bpy

folder = Path(sys.argv[sys.argv.index("--") + 1]).resolve()
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene

# The sky. Blender's pictures begin a quarter less far round than ours, and its up is z.
picture = bpy.data.images.load(str(folder / "textures/day_sky.hdr"))
width, height = picture.size
old = list(picture.pixels)
turned = [0.0] * len(old)
for y in range(height):
    for x in range(width):
        a, b = (y * width + x) * 4, (y * width + (x - width // 4) % width) * 4
        turned[a:a + 4] = old[b:b + 4]
sky = bpy.data.images.new("sky", width, height, float_buffer=True)
sky.colorspace_settings.name = "Non-Color"
sky.pixels = turned
world = bpy.data.worlds.new("world")
scene.world = world
world.use_nodes = True
nodes = world.node_tree.nodes
nodes.clear()
texture, back, out = (nodes.new(n) for n in ("ShaderNodeTexEnvironment", "ShaderNodeBackground",
                                             "ShaderNodeOutputWorld"))
texture.image = sky
world.node_tree.links.new(texture.outputs["Color"], back.inputs["Color"])
world.node_tree.links.new(back.outputs["Background"], out.inputs["Surface"])

bpy.ops.import_scene.gltf(filepath=str(folder / "models/things.gltf"))
ball = scene.objects["ball"]
for thing in list(scene.objects):
    if thing != ball:
        bpy.data.objects.remove(thing)
for face in ball.data.polygons:
    face.use_smooth = True


def surface(name):
    """The three pictures of a surface, as a glTF material has them."""
    material = bpy.data.materials.new(name)
    nodes, links = material.node_tree.nodes, material.node_tree.links
    shader = next(n for n in nodes if n.type == "BSDF_PRINCIPLED")

    def picture(end, space):
        node = nodes.new("ShaderNodeTexImage")
        node.image = bpy.data.images.load(str(next((folder / "textures").glob(f"{name}_{end}.*[gG]"))))
        node.image.colorspace_settings.name = "Non-Color"
        return node

    gamma = nodes.new("ShaderNodeGamma")      # the engine reads colours with a plain 2.2
    gamma.inputs["Gamma"].default_value = 2.2
    links.new(picture("Color", None).outputs["Color"], gamma.inputs["Color"])
    links.new(gamma.outputs["Color"], shader.inputs["Base Color"])
    split = nodes.new("ShaderNodeSeparateColor")
    links.new(picture("ORM", None).outputs["Color"], split.inputs["Color"])
    links.new(split.outputs["Green"], shader.inputs["Roughness"])
    links.new(split.outputs["Blue"], shader.inputs["Metallic"])
    bump = nodes.new("ShaderNodeNormalMap")
    links.new(picture("NormalGL", None).outputs["Color"], bump.inputs["Color"])
    links.new(bump.outputs["Normal"], shader.inputs["Normal"])
    return material


for i, name in enumerate(("brick", "tread", "tiles", "rust")):
    one = ball.copy()
    one.data = ball.data.copy()
    scene.collection.objects.link(one)
    one.location = ((i - 1.5) * 1.15, 0.0, 0.0)
    one.data.materials.clear()
    one.data.materials.append(surface(name))
    one.visible_diffuse = one.visible_glossy = one.visible_shadow = False   # nor see nor shade each other
bpy.data.objects.remove(ball)

camera = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
scene.collection.objects.link(camera)
camera.location = (0.0, -12.0, 0.0)
camera.rotation_euler = (math.radians(90), 0.0, 0.0)
camera.data.sensor_fit = "VERTICAL"
camera.data.angle = math.radians(14)
scene.camera = camera
scene.render.engine = "CYCLES"
scene.cycles.samples = 512
scene.cycles.use_denoising = False
scene.cycles.sample_clamp_indirect = 0
scene.cycles.max_bounces = 4
scene.render.resolution_x, scene.render.resolution_y, scene.render.resolution_percentage = 1280, 720, 100
scene.view_settings.view_transform = "Raw"
scene.render.image_settings.file_format = "OPEN_EXR"
scene.render.image_settings.color_depth = "32"
scene.render.filepath = str(folder / "blender.exr")
bpy.ops.render.render(write_still=True)

result = bpy.data.images.load(scene.render.filepath)
result.colorspace_settings.name = "Non-Color"
pixels = list(result.pixels)
shown = bpy.data.images.new("shown", 1280, 720)
shown.colorspace_settings.name = "Non-Color"
shown.pixels = [min(1.0, max(0.0, v)) ** (1 / 2.2) if i % 4 != 3 else 1.0 for i, v in enumerate(pixels)]
shown.file_format = "PNG"
shown.filepath_raw = str(folder / "blender.png")
shown.save()
(folder / "blender.exr").unlink()
