package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The manifest tool (F3-007): Ember2D's manifest cases, plus the 3D file types. */
class AssetToolsTest {

    @TempDir
    Path dir;

    // ------------------------------------------------------------------------------------------------
    // Manifest
    // ------------------------------------------------------------------------------------------------

    @Test
    void newFilesGetTypesIdsAndGroups() throws IOException {
        write("manifest.json", "{ \"version\": 1, \"assets\": [\n  {\"id\": \"input\", \"path\": \"input.json\", "
                + "\"type\": \"json\", \"group\": \"global\"}\n] }\n");
        write("input.json", "{}");
        image("gfx/hero/Idle Strip.png", 64, 16);
        image("bg/forest.png", 8, 8);
        write("sfx/jump.wav", "x");
        write("music/theme.ogg", "x");
        write("maps/yard.map.json", "{}");
        write("maps/level1.tmx", "<map><tileset source=\"tiles.tsx\"/></map>");
        write("maps/tiles.tsx", "<tileset><image source=\"tiles.png\" width=\"8\" height=\"8\"/></tileset>");
        image("maps/tiles.png", 8, 8);
        write("gfx/ui.atlas", "\nui.png\nsize: 8,8\nbutton\n  bounds: 0,0,8,8\n");
        image("gfx/ui.png", 8, 8);
        write("fx/spark.p", "spark\n- Image Paths -\nC:\\work\\dot.png\n");
        image("fx/dot.png", 2, 2);
        write("fonts/Pixel.ttf", "x");
        write("fonts/OFL.txt", "licence");
        write("fonts/tiny.fnt", "info face=\"tiny\"\ncommon lineHeight=9\npage id=0 file=\"tiny.png\"\n");
        image("fonts/tiny.png", 8, 8);
        write("prefabs/enemy/bat.json", "{}");
        write("anim/bat.clips.json", "{}");
        write("anim/bat.asm.json", "{}");
        write("environments/dusk.env.json", "{}");
        write("effects/rain.effect.json", "{}");
        write("trails/smoke.trail.json", "{}");
        write("ink/intro.ink.json", "{}");
        write("weapons/bow.json", "{}");
        write("i18n/de.json", "{}");
        write("ink/intro.de.ink.json", "{}");
        write(".hidden/x.png", "x");

        ManifestTool.Result result = ManifestTool.update(dir, false);
        Map<String, JsonValue> m = byPath(dir);
        assertThat(m.keySet()).containsExactlyInAnyOrder("input.json", "gfx/hero/Idle Strip.png", "bg/forest.png",
                "sfx/jump.wav", "music/theme.ogg", "maps/level1.tmx", "maps/yard.map.json", "gfx/ui.atlas", "fx/spark.p", "fonts/Pixel.ttf",
                "prefabs/enemy/bat.json", "anim/bat.clips.json", "anim/bat.asm.json", "environments/dusk.env.json",
                "effects/rain.effect.json", "trails/smoke.trail.json", "ink/intro.ink.json",
                "weapons/bow.json", "i18n/de.json", "ink/intro.de.ink.json", "fonts/tiny.fnt");
        assertEntry(m, "fonts/tiny.fnt", "font.tiny", "font");
        assertEntry(m, "gfx/hero/Idle Strip.png", "tex.hero_idle_strip", "texture");
        assertEntry(m, "bg/forest.png", "bg.forest", "texture");
        assertEntry(m, "sfx/jump.wav", "sfx.jump", "sound");
        assertEntry(m, "music/theme.ogg", "music.theme", "music");
        assertEntry(m, "maps/level1.tmx", "map.level1", "map");
        assertThat(m.get("maps/level1.tmx").getString("group")).isEqualTo("level1");
        assertEntry(m, "maps/yard.map.json", "map.yard", "json");
        assertThat(m.get("maps/yard.map.json").getString("group")).isEqualTo("global");
        assertEntry(m, "gfx/ui.atlas", "atlas.ui", "atlas");
        assertEntry(m, "fx/spark.p", "fx.spark", "particle");
        assertEntry(m, "fonts/Pixel.ttf", "font.pixel", "freetype");
        assertThat(m.get("fonts/Pixel.ttf").get("font").getInt("size")).isEqualTo(16);
        assertEntry(m, "prefabs/enemy/bat.json", "enemy/bat", "prefab");
        assertEntry(m, "anim/bat.clips.json", "anim.bat", "clips");
        assertEntry(m, "anim/bat.asm.json", "asm.bat", "asm");
        assertEntry(m, "environments/dusk.env.json", "env.dusk", "environment");
        assertEntry(m, "effects/rain.effect.json", "effect.rain", "effect");
        assertEntry(m, "trails/smoke.trail.json", "trail.smoke", "trail");
        assertEntry(m, "ink/intro.ink.json", "ink.intro", "json");
        assertEntry(m, "weapons/bow.json", "weapon.bow", "json");
        assertEntry(m, "i18n/de.json", "strings.de", "json");
        assertEntry(m, "ink/intro.de.ink.json", "ink.intro.de", "json");
        assertThat(result.added()).hasSize(20);

        // Running again changes nothing.
        assertThat(ManifestTool.update(dir, false).written()).isFalse();
    }

    @Test
    void existingEntriesAreKeptAndMissingFilesReportedOrPruned() throws IOException {
        write("manifest.json", "{ \"version\": 1, \"assets\": [\n"
                + "  {\"id\": \"font.big\", \"path\": \"fonts/a.ttf\", \"type\": \"freetype\", \"group\": \"menu\", "
                + "\"font\": {\"size\": 24, \"shadowColor\": \"#000000A0\", \"scale\": 0.5}},\n"
                + "  {\"id\": \"tex.gone\", \"path\": \"gfx/gone.png\", \"type\": \"texture\", \"group\": \"global\"}\n"
                + "] }\n");
        write("fonts/a.ttf", "x");
        image("gfx/new.png", 4, 4);

        ManifestTool.Result first = ManifestTool.update(dir, false);
        assertThat(first.missing()).containsExactly("tex.gone (gfx/gone.png)");
        assertThat(first.added()).containsExactly("tex.new (gfx/new.png, texture)");
        String text = Files.readString(dir.resolve("manifest.json"));
        assertThat(text).contains("{\"id\": \"font.big\", \"path\": \"fonts/a.ttf\", \"type\": \"freetype\", "
                + "\"group\": \"menu\", \"font\": {\"size\": 24, \"shadowColor\": \"#000000A0\", \"scale\": 0.5}}");
        assertThat(text).contains("tex.gone");

        ManifestTool.Result pruned = ManifestTool.update(dir, true);
        assertThat(pruned.removed()).containsExactly("tex.gone (gfx/gone.png)");
        assertThat(Files.readString(dir.resolve("manifest.json"))).doesNotContain("tex.gone");
    }

    @Test
    void takenIdsGetANumber() throws IOException {
        image("gfx/a/b.png", 4, 4);
        image("gfx/a_b.png", 4, 4);
        ManifestTool.update(dir, false);
        Map<String, JsonValue> m = byPath(dir);
        assertThat(List.of(m.get("gfx/a/b.png").getString("id"), m.get("gfx/a_b.png").getString("id")))
                .containsExactlyInAnyOrder("tex.a_b", "tex.a_b_2");
    }

    @Test
    void aBrokenManifestIsNotOverwritten() throws IOException {
        write("manifest.json", "{ broken");
        image("gfx/a.png", 4, 4);
        assertThatThrownBy(() -> ManifestTool.update(dir, false)).isInstanceOf(IOException.class)
                .hasMessageContaining("cannot be read");
        assertThat(Files.readString(dir.resolve("manifest.json"))).isEqualTo("{ broken");
    }

    // ------------------------------------------------------------------------------------------------
    // 3D types (F3-007)
    // ------------------------------------------------------------------------------------------------

    /** A minimal glTF file naming the given buffer and image URIs. */
    private static String gltf(String buffer, String... images) {
        StringBuilder out = new StringBuilder("{ \"asset\": {\"version\": \"2.0\"}, \"buffers\": [{\"byteLength\": 4, "
                + "\"uri\": \"" + buffer + "\"}], \"images\": [");
        for (int i = 0; i < images.length; i++) {
            out.append(i == 0 ? "" : ", ").append("{\"uri\": \"").append(images[i]).append("\"}");
        }
        return out.append("] }").toString();
    }

    @Test
    void modelsGetModelEntriesEnvironmentsWaitAndModelFilesAreNotTextures() throws IOException {
        write("models/crate.gltf", gltf("crate.bin", "crate_albedo.png", "../textures/shared%20wood.png"));
        write("models/crate.bin", "xxxx");
        image("models/crate_albedo.png", 4, 4);
        image("textures/shared wood.png", 4, 4);
        write("models/barrel.glb", "glTF");
        image("models/barrel_albedo.png", 4, 4);
        write("env/sky.hdr", "#?RADIANCE");

        ManifestTool.Result result = ManifestTool.update(dir, false);

        assertThat(result.waiting()).containsExactly("env/sky.hdr (environment)");
        Map<String, JsonValue> m = byPath(dir);
        assertThat(m.keySet()).as("a .gltf's buffers and images are not entries; a .glb's neighbour is a texture")
                .containsExactlyInAnyOrder("models/barrel.glb", "models/crate.gltf", "models/barrel_albedo.png");
        assertEntry(m, "models/crate.gltf", "model.crate", "model");
        assertEntry(m, "models/barrel.glb", "model.barrel", "model");
        assertEntry(m, "models/barrel_albedo.png", "model.barrel_albedo", "texture");
        assertThat(Files.readString(dir.resolve("manifest.json"))).doesNotContain("environment");
    }

    @Test
    void embeddedGltfDataIsNotAFileAndBlenderFilesAreIgnored() throws IOException {
        write("models/cube.gltf", gltf("data:application/octet-stream;base64,AAAA"));
        write("models/cube.blend", "BLENDER");
        write("models/cube.blend1", "BLENDER");
        image("gfx/cube.png", 4, 4);

        ManifestTool.Result result = ManifestTool.update(dir, false);

        assertThat(result.waiting()).isEmpty();
        assertThat(byPath(dir).keySet()).containsExactlyInAnyOrder("models/cube.gltf", "gfx/cube.png");
    }

    @Test
    void aBrokenGltfLeavesItsNeighboursAsOrdinaryFiles() throws IOException {
        write("models/broken.gltf", "{ not json");
        image("models/broken_albedo.png", 4, 4);

        ManifestTool.Result result = ManifestTool.update(dir, false);

        assertThat(result.waiting()).isEmpty();
        assertThat(byPath(dir).keySet()).containsExactlyInAnyOrder("models/broken.gltf", "models/broken_albedo.png");
    }

    private void write(String path, String content) throws IOException {
        Path p = dir.resolve(path);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content, StandardCharsets.UTF_8);
    }

    private void image(String path, int w, int h) throws IOException {
        Path p = dir.resolve(path);
        Files.createDirectories(p.getParent());
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB), "png", p.toFile());
    }

    private static JsonValue json(Path file) throws IOException {
        return new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    private static Map<String, JsonValue> byPath(Path assets) throws IOException {
        Map<String, JsonValue> out = new java.util.LinkedHashMap<>();
        for (JsonValue e = json(assets.resolve("manifest.json")).get("assets").child; e != null; e = e.next) {
            out.put(e.getString("path"), e);
        }
        return out;
    }

    private static void assertEntry(Map<String, JsonValue> m, String path, String id, String type) {
        assertThat(m.get(path)).as(path).isNotNull();
        assertThat(m.get(path).getString("id")).as(path).isEqualTo(id);
        assertThat(m.get(path).getString("type")).as(path).isEqualTo(type);
    }
}
