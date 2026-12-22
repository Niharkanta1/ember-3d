package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** FBX through the user's Blender (F3-106, ED-061). The files are made by Blender itself; skipped without it. */
class BlenderImportTest {

    @TempDir
    Path dir;

    /** A wall of 1 x 3 x 0.1 m whose texture is on another disk, and a skeleton of 60 bones, one of them used. */
    private static final String MAKE = """
            import bpy, sys
            to = sys.argv[-1]
            bpy.ops.wm.read_factory_settings(use_empty=True)
            bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 0, 1.5))
            wall = bpy.context.object
            wall.scale = (1, 0.1, 3)
            m = bpy.data.materials.new("Paint")
            m.use_nodes = True
            t = m.node_tree.nodes.new("ShaderNodeTexImage")
            t.image = bpy.data.images.new("Paint_01", 4, 4)
            t.image.filepath_raw = "//elsewhere/Paint_01.png"
            t.image.source = "FILE"
            m.node_tree.links.new(t.outputs["Color"], m.node_tree.nodes["Principled BSDF"].inputs["Base Color"])
            wall.data.materials.append(m)
            bpy.ops.export_scene.fbx(filepath=to + "/wall.fbx")
            bpy.ops.wm.read_factory_settings(use_empty=True)
            bpy.ops.object.armature_add()
            rig = bpy.context.object
            bpy.ops.object.mode_set(mode="EDIT")
            for i in range(59):
                b = rig.data.edit_bones.new("spare%d" % i)
                b.head, b.tail, b.parent = (0, 0, 1), (0, 0, 2), rig.data.edit_bones[0]
            bpy.ops.object.mode_set(mode="OBJECT")
            bpy.ops.mesh.primitive_cube_add(size=1)
            cube = bpy.context.object
            cube.vertex_groups.new(name="Bone").add(range(8), 1.0, "REPLACE")
            cube.modifiers.new("a", "ARMATURE").object = rig
            cube.parent = rig
            bpy.ops.export_scene.fbx(filepath=to + "/doll.fbx", add_leaf_bones=False)
            """;

    @Test
    void fbxComesInWithItsSizeItsTextureAndBonesTheEngineCanDraw() throws Exception {
        Path blender = BlenderFinder.find(null);
        assumeTrue(blender != null, "no Blender on this computer");
        Path from = Files.createDirectories(dir.resolve("pack"));
        Path assets = Files.createDirectories(dir.resolve("assets"));
        Path script = dir.resolve("make.py");
        Files.writeString(script, MAKE);
        assertThat(new ProcessBuilder(blender.toString(), "--background", "--factory-startup", "--python-exit-code",
                "1", "--python", script.toString(), "--", from.toString()).redirectErrorStream(true)
                .redirectOutput(dir.resolve("log.txt").toFile()).start().waitFor())
                .as(Files.readString(dir.resolve("log.txt"), java.nio.charset.StandardCharsets.ISO_8859_1)).isZero();
        TestModels.picture(from.resolve("Textures/Paint_01.png"), 16, 16);
        Files.writeString(from.resolve("broken.fbx"), "no model");

        Importer.Result result = new Importer(Importer.Settings.standard(assets), line -> { }, () -> false)
                .run(List.of(from));

        Importer.Item broken = item(result, "broken.fbx");
        assertThat(broken.problem()).isNotBlank();
        Importer.Item wall = item(result, "wall.fbx");
        assertThat(wall.problem()).isNull();
        assertThat(wall.id()).isEqualTo("model.wall");
        assertThat(wall.report().size()[0]).isCloseTo(1f, within(0.001f));
        assertThat(wall.report().size()[1]).isCloseTo(3f, within(0.001f));
        assertThat(wall.report().size()[2]).isCloseTo(0.1f, within(0.001f));
        assertThat(wall.report().base()).isCloseTo(0f, within(0.001f));
        assertThat(wall.report().missing()).isEmpty();
        assertThat(wall.report().texture()).isEqualTo(16);
        assertThat(assets.resolve("models/textures/Paint_01.png")).exists();
        Importer.Item doll = item(result, "doll.fbx");
        assertThat(doll.problem()).isNull();
        assertThat(doll.report().bones()).isBetween(1, ModelReport.MOST_BONES);
        assertThat(doll.notes()).containsExactly("12 bones that move nothing were left out");
    }

    @Test
    void withoutBlenderOnlyFbxAndObjFail() throws IOException {
        Path from = Files.createDirectories(dir.resolve("pack"));
        assumeTrue(BlenderFinder.find(null) == null, "there is a Blender here");
        Files.writeString(from.resolve("a.fbx"), "x");
        TestModels.sheet(from.resolve("b.gltf"), null, 0);
        Path assets = Files.createDirectories(dir.resolve("assets"));
        Importer.Result result = new Importer(Importer.Settings.standard(assets), line -> { }, () -> false)
                .run(List.of(from));
        assertThat(item(result, "a.fbx").problem()).contains("Blender");
        assertThat(item(result, "b.gltf").ok()).isTrue();
    }

    private static Importer.Item item(Importer.Result result, String file) {
        return result.items().stream().filter(i -> i.source().endsWith(file)).findFirst().orElseThrow();
    }
}
