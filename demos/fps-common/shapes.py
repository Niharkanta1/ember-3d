"""Shapes for the scripts beside this file (F3-163, F3-164), run in Blender. Everything is in the game's axes and metres:
x to the left, y up, z to the front, as a model in Ember3D looks. Blender's own axes appear only in here.
"""
import math

import bmesh
import bpy
from mathutils import Matrix, Quaternion, Vector


def there(p):
    """A place of the game in Blender's axes."""
    return Vector((p[0], -p[2], p[1]))


def clear():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    MATERIALS.clear()


MATERIALS = {}


def material(name, color=(.5, .5, .5), metal=0.0, rough=0.6):
    """A material by its name; the game replaces it when its manifest has material.<name>."""
    if name not in MATERIALS:
        m = bpy.data.materials.new(name)
        m.use_nodes = True
        b = m.node_tree.nodes["Principled BSDF"]
        b.inputs["Base Color"].default_value = (*color, 1)
        b.inputs["Metallic"].default_value = metal
        b.inputs["Roughness"].default_value = rough
        MATERIALS[name] = m
    return MATERIALS[name]


# What the rounded edges of a material are made of, where that is another one.
WORN = {}


def made(name, vertices, faces, mat, bevel=0.0, steps=2, angle=30.0):
    """An object from places of the game; its edges sharper than the angle are rounded."""
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([there(v) for v in vertices], [], faces)
    mesh.materials.append(MATERIALS[mat])
    if mat in WORN and bevel > 0:
        mesh.materials.append(MATERIALS[WORN[mat]])
    o = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(o)
    b = bmesh.new()
    b.from_mesh(mesh)
    bmesh.ops.remove_doubles(b, verts=b.verts, dist=1e-6)
    bmesh.ops.recalc_face_normals(b, faces=b.faces)
    if bevel > 0:
        sharp = [e for e in b.edges if len(e.link_faces) == 2 and e.calc_face_angle(0) > math.radians(angle)]
        bmesh.ops.bevel(b, geom=sharp, offset=bevel, segments=steps, profile=0.6, affect="EDGES", clamp_overlap=True,
                         material=1 if mat in WORN else -1)
    b.to_mesh(mesh)
    b.free()
    return o


def box(name, low, high, mat, bevel=0.002, steps=2):
    (a, b, c), (d, e, f) = low, high
    v = [(a, b, c), (d, b, c), (d, e, c), (a, e, c), (a, b, f), (d, b, f), (d, e, f), (a, e, f)]
    return made(name, v, [(0, 1, 2, 3), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], mat,
                bevel, steps)


def side(name, outline, half, mat, bevel=0.002, steps=2, middle=0.0):
    """A plate cut out along an outline of (z, y), so many metres thick to either side of its middle."""
    n = len(outline)
    v = [(middle - half, y, z) for z, y in outline] + [(middle + half, y, z) for z, y in outline]
    return made(name, v, [tuple(range(n)), tuple(range(n, 2 * n))]
                + [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)], mat, bevel, steps)


def ring(center, axis, radius, count, start=0.0, squash=1.0):
    axis = Vector(axis).normalized()
    a = axis.cross(Vector((0, 1, 0)) if abs(axis.y) < .9 else Vector((1, 0, 0))).normalized()
    b = axis.cross(a)
    c = Vector(center)
    return [tuple(c + a * math.cos(start + 2 * math.pi * i / count) * radius
                  + b * math.sin(start + 2 * math.pi * i / count) * radius * squash) for i in range(count)]


def lathe(name, start, axis, rings, mat, count=24, bevel=0.0, closed=True, squash=1.0, turn=0.0):
    """Turned on a lathe: rings of (metres along the axis, radius). An inner wall goes back along it."""
    axis = Vector(axis).normalized()
    v, f = [], []
    for along, radius in rings:
        v += ring(Vector(start) + axis * along, axis, max(radius, 1e-5), count, turn, squash)
    for r in range(len(rings) - 1):
        for i in range(count):
            j = (i + 1) % count
            f.append((r * count + i, r * count + j, (r + 1) * count + j, (r + 1) * count + i))
    if closed:
        f += [tuple(range(count)), tuple(range(len(v) - count, len(v)))]
    return made(name, v, f, mat, bevel, 2, 40.0)


def facing(o, way):
    """Turns a flat thing so that it is seen from where it faces."""
    normal = o.data.polygons[0].normal
    if Vector((normal.x, normal.z, -normal.y)).dot(Vector(way)) < 0:
        o.data.flip_normals()


def disc(name, center, axis, radius, mat, count=40):
    """A flat glass that faces along the axis, with texture coordinates from 0 to 1; v goes down, as pictures do."""
    v = [tuple(center)] + ring(center, axis, radius, count)
    o = made(name, v, [(0, 1 + i, 1 + (i + 1) % count) for i in range(count)], mat)
    uv = o.data.uv_layers.new(name="UVMap")
    n = Vector(axis).normalized()
    right = Vector((0, 1, 0)).cross(n).normalized()
    up = n.cross(right)
    c = Vector(center)
    for loop in o.data.loops:
        p = o.data.vertices[loop.vertex_index].co
        q = Vector((p.x, p.z, -p.y)) - c
        uv.data[loop.index].uv = (0.5 + q.dot(right) / radius / 2, 0.5 + q.dot(up) / radius / 2)
    facing(o, n)
    o["keep_uv"] = True
    return o


def tube(name, points, radii, mat, count=14, squash=1.0, caps=True):
    """A hose through some places, thicker and thinner on the way, with round ends."""
    pts = [Vector(p) for p in points]
    rings, where = [], []
    first = (pts[1] - pts[0]).normalized()
    last = (pts[-1] - pts[-2]).normalized()
    if caps:
        for s in (.98, .8, .45):
            rings.append((pts[0] - first * radii[0] * s, first, radii[0] * math.sqrt(1 - s * s)))
    for i, p in enumerate(pts):
        way = (pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]).normalized()
        rings.append((p, way, radii[i]))
    if caps:
        for s in (.45, .8, .98):
            rings.append((pts[-1] + last * radii[-1] * s, last, radii[-1] * math.sqrt(1 - s * s)))
    axis = rings[0][1]
    a = axis.cross(Vector((0, 1, 0)) if abs(axis.y) < .9 else Vector((1, 0, 0))).normalized()
    v, f = [], []
    for p, way, radius in rings:
        a = (a - way * a.dot(way)).normalized()
        b = way.cross(a)
        v += [tuple(p + (a * math.cos(2 * math.pi * i / count) + b * math.sin(2 * math.pi * i / count) * squash) * radius)
              for i in range(count)]
    for r in range(len(rings) - 1):
        for i in range(count):
            j = (i + 1) % count
            f.append((r * count + i, r * count + j, (r + 1) * count + j, (r + 1) * count + i))
    f += [tuple(range(count)), tuple(range(len(v) - count, len(v)))]
    return made(name, v, f, mat)


def moved(objects, by):
    for o in objects:
        o.data.transform(Matrix.Translation(there(by)))
    return objects


def select(objects):
    bpy.ops.object.select_all(action="DESELECT")
    for o in objects:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objects[0]


def joined(name, objects):
    select(objects)
    if len(objects) > 1:
        bpy.ops.object.join()
    o = bpy.context.view_layer.objects.active
    o.name = o.data.name = name
    return o


def modified(o, kind, **values):
    m = o.modifiers.new(kind, kind)
    for k, v in values.items():
        setattr(m, k, v)
    select([o])
    bpy.ops.object.modifier_apply(modifier=m.name)
    return o


def melted(name, objects, voxel, keep, smooth=6):
    """Several shapes as one skin, as of a glove: joined, made even and brought down to a share of its triangles."""
    o = joined(name, objects)
    modified(o, "REMESH", mode="VOXEL", voxel_size=voxel)
    modified(o, "SMOOTH", factor=0.5, iterations=smooth)
    modified(o, "DECIMATE", ratio=keep)
    return o


def finished(o, metres=0.25):
    """Smooth normals that keep flat faces flat, and texture coordinates laid from six sides, 1 for so many metres."""
    select([o])
    bpy.ops.object.shade_smooth_by_angle(angle=math.radians(50))
    for m in list(o.modifiers):
        bpy.ops.object.modifier_apply(modifier=m.name)
    if not o.get("keep_uv"):
        if not o.data.uv_layers:
            o.data.uv_layers.new(name="UVMap")
        uv = o.data.uv_layers[0].data
        for face in o.data.polygons:
            n = face.normal
            big = max(range(3), key=lambda i: abs(n[i]))
            for i in face.loop_indices:
                p = o.data.vertices[o.data.loops[i].vertex_index].co
                u, v = ((p.y, p.z), (p.x, p.z), (p.x, p.y))[big]
                uv[i].uv = (u / metres, v / metres)
    modified(o, "WEIGHTED_NORMAL", keep_sharp=True)
    return o


def bones(name, table):
    """An armature from {bone: (parent or None, head, tail)}, in the game's axes."""
    data = bpy.data.armatures.new(name)
    rig = bpy.data.objects.new(name, data)
    bpy.context.scene.collection.objects.link(rig)
    select([rig])
    bpy.ops.object.mode_set(mode="EDIT")
    for bone, (parent, head, tail) in table.items():
        b = data.edit_bones.new(bone)
        b.head, b.tail = there(head), there(tail)
        b.roll = 0
        if parent:
            b.parent = data.edit_bones[parent]
    bpy.ops.object.mode_set(mode="OBJECT")
    return rig


def hold(o, rig, weights):
    """Hangs an object on bones: a bone's name, or a function that gives {bone: share} for a place of the game."""
    if isinstance(weights, str):
        o.vertex_groups.new(name=weights).add(range(len(o.data.vertices)), 1.0, "REPLACE")
    else:
        for v in o.data.vertices:
            for bone, share in weights((v.co.x, v.co.z, -v.co.y)).items():
                if share > 0.001:
                    g = o.vertex_groups.get(bone) or o.vertex_groups.new(name=bone)
                    g.add([v.index], share, "REPLACE")
    o.parent = rig
    m = o.modifiers.new("Armature", "ARMATURE")
    m.object = rig


def clip(rig, name, keys, seconds):
    """A clip: {bone: [(time from 0 to 1, moved (x, y, z), turned (x, y, z) in degrees), ...]}, both from where the bone is at
    rest and along the axes of the game."""
    fps = bpy.context.scene.render.fps
    action = bpy.data.actions.new(name)
    rig.animation_data_create()
    rig.animation_data.action = action
    for pb in rig.pose.bones:
        pb.rotation_mode = "QUATERNION"
        pb.location = (0, 0, 0)
        pb.rotation_quaternion = (1, 0, 0, 0)
    for bone, all_keys in keys.items():
        pb = rig.pose.bones[bone]
        rest = pb.bone.matrix_local.to_3x3()
        back = rest.inverted()
        for t, move, turn in all_keys:
            frame = 1 + t * seconds * fps
            pb.location = back @ there(move)
            q = Quaternion()
            for axis, degrees in (((0, 1, 0), turn[1]), ((1, 0, 0), turn[0]), ((0, 0, 1), turn[2])):
                q = q @ Quaternion(there(axis), math.radians(degrees))
            pb.rotation_quaternion = (back @ q.to_matrix() @ rest).to_quaternion()
            pb.keyframe_insert("location", frame=frame)
            pb.keyframe_insert("rotation_quaternion", frame=frame)
    track = rig.animation_data.nla_tracks.new()
    track.name = name
    track.strips.new(name, 1, action)
    rig.animation_data.action = None


def export(path, animations=False):
    bpy.ops.export_scene.gltf(filepath=str(path), export_format="GLB", export_yup=True, export_apply=not animations,
                              export_animations=animations, export_animation_mode="NLA_TRACKS",
                              export_force_sampling=True, export_optimize_animation_size=True,
                              export_def_bones=False, export_rest_position_armature=True, export_tangents=False,
                              export_cameras=False, export_lights=False, export_extras=False)
    print("made", path.name, path.stat().st_size // 1024, "KB,",
          sum(len(o.data.loop_triangles) or sum(len(p.vertices) - 2 for p in o.data.polygons)
              for o in bpy.data.objects if o.type == "MESH"), "triangles")


def look(path, eye, at, size=(900, 600), view=45):
    """A quick picture for whoever writes the script."""
    s = bpy.context.scene
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    s.collection.objects.link(cam)
    cam.location = there(eye)
    cam.rotation_euler = (there(at) - there(eye)).to_track_quat("-Z", "Y").to_euler()
    cam.data.angle = math.radians(view)
    cam.data.clip_start = 0.01
    s.camera = cam
    sun = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
    sun.data.energy = 3
    sun.rotation_euler = (math.radians(50), math.radians(20), math.radians(30))
    s.collection.objects.link(sun)
    s.world = bpy.data.worlds.new("w")
    s.world.use_nodes = True
    s.world.node_tree.nodes["Background"].inputs[0].default_value = (.5, .55, .62, 1)
    s.render.engine = "BLENDER_EEVEE"
    s.render.resolution_x, s.render.resolution_y = size
    s.render.filepath = str(path)
    bpy.ops.render.render(write_still=True)
    for o in (cam, sun):
        bpy.data.objects.remove(o)
