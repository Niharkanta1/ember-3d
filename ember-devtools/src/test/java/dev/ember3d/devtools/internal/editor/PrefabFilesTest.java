package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Writing prefabs and manifest lines (F3-056), in a temporary folder. */
class PrefabFilesTest {

    private static final String MANIFEST = """
            {
              "version": 1,
              "assets": [
                {"id": "a", "path": "a.json",   "type": "json", "group": "global"},
                {"id": "b", "path": "b.ttf", "type": "freetype", "group": ["x", "y"], "font": {"size": 12}}
              ]
            }
            """;

    @TempDir
    Path dir;

    private static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    @Test
    void layoutIsOneComponentPerLineWrappedWhenLong() {
        JsonValue prefab = json("{\"version\":2,\"components\":{\"Hurtbox\":{},\"Transform\":{\"scale\":[2.2,2,1.0]},"
                + "\"Weapon\":{\"projectile\":\"prefab.bolt.enemy.with-a-long-name\",\"rate\":0.5,\"count\":12,"
                + "\"burstInterval\":0.1,\"impactDecal\":\"scorch\",\"fireSound\":\"sfx.enemy-shot\",\"map\":{\"a\":\"b\"}}}}");
        String text = PrefabFiles.text(prefab);
        assertThat(text).isEqualTo("""
                {
                 "version": 2,
                 "components": {
                  "Hurtbox": {},
                  "Transform": { "scale": [2.2, 2, 1] },
                  "Weapon": {
                   "projectile": "prefab.bolt.enemy.with-a-long-name", "rate": 0.5, "count": 12, "burstInterval": 0.1,
                   "impactDecal": "scorch", "fireSound": "sfx.enemy-shot", "map": { "a": "b" }
                  }
                 }
                }
                """);
        assertThat(text.lines()).allMatch(line -> line.length() <= 120);
        assertThat(PrefabDocument.same(json(text), prefab)).isTrue();
        assertThat(PrefabFiles.text(PrefabDocument.empty(1))).isEqualTo("{\n \"version\": 1,\n \"components\": {}\n}\n");
    }

    @Test
    void numbersAreTheShortestThatReadBack() {
        assertThat(PrefabFiles.inline(new JsonValue(0.53f))).isEqualTo("0.53");
        assertThat(PrefabFiles.inline(json("[0.53, 1.0, -0.0, 7, 0.1234567890123, null, true, \"a\\\"b\\\\\"]")))
                .isEqualTo("[0.53, 1, 0, 7, 0.1234567890123, null, true, \"a\\\"b\\\\\"]");
        for (float f : new float[] {1e-5f, 3.3333333f, 16777216f, 0.1f + 0.2f}) {
            assertThat(json("[" + PrefabFiles.inline(new JsonValue(f)) + "]").child.asFloat()).isEqualTo(f);
        }
    }

    @Test
    void savingKeepsLineEndingsAndStaysInTheFolder() throws IOException {
        Files.createDirectories(dir.resolve("prefabs"));
        Files.writeString(dir.resolve("prefabs/old.json"), "{\r\n}");
        String text = PrefabFiles.save(dir, "prefabs/old.json", PrefabDocument.empty(1));
        assertThat(text).contains("\r\n");
        assertThat(PrefabFiles.read(dir, "prefabs/old.json")).isEqualTo(text);
        assertThat(PrefabFiles.save(dir, "prefabs/sub/new.json", PrefabDocument.empty(1))).doesNotContain("\r");
        assertThat(PrefabFiles.read(dir, "prefabs/none.json")).isNull();
        assertThatThrownBy(() -> PrefabFiles.save(dir, "../out.json", PrefabDocument.empty(1)))
                .isInstanceOf(IOException.class).hasMessageContaining("outside");
        assertThat(dir.resolveSibling("out.json")).doesNotExist();
    }

    @Test
    void newNamesAreChecked() throws IOException {
        PrefabFiles.save(dir, "prefabs/taken.json", PrefabDocument.empty(1));
        assertThat(PrefabFiles.problem(dir, "crate-heavy_2.b")).isNull();
        assertThat(PrefabFiles.problem(dir, "taken")).contains("exists already");
        for (String bad : new String[] {"", "a b", "../a", "a/b", ".a", "a.", "ä"}) {
            assertThat(PrefabFiles.problem(dir, bad)).as(bad).isNotNull();
        }
    }

    @Test
    void theManifestGetsOneLineAndKeepsItsText() throws IOException {
        for (String text : new String[] {MANIFEST, MANIFEST.replace("\n", "\r\n")}) {
            Files.writeString(dir.resolve("manifest.json"), text);
            PrefabFiles.addToManifest(dir, "manifest.json", "prefab.x", "prefabs/x.json");
            String now = Files.readString(dir.resolve("manifest.json"));
            String nl = text.contains("\r\n") ? "\r\n" : "\n";
            assertThat(now).isEqualTo(text.replace("{\"size\": 12}}", "{\"size\": 12}}," + nl
                    + "    {\"id\": \"prefab.x\", \"path\": \"prefabs/x.json\", \"type\": \"prefab\", \"group\": \"global\"}"));
            PrefabFiles.addToManifest(dir, "manifest.json", "prefab.x", "prefabs/x.json");
            assertThat(Files.readString(dir.resolve("manifest.json"))).as("only once").isEqualTo(now);
        }
    }

    @Test
    void otherManifestLayoutsAreExtendedOrRefusedWithoutAChange() throws IOException {
        Path file = dir.resolve("manifest.json");
        for (String ok : new String[] {"{ \"version\": 1, \"assets\": [] }",
                "{ \"version\": 1, \"assets\": [\n  { \"id\": \"a\", \"path\": \"a.json\" }\n] }",
                "{\"assets\": [\n  {\n    \"id\": \"a\"\n  }\n], \"version\": 1}"}) {
            Files.writeString(file, ok);
            PrefabFiles.addToManifest(dir, "manifest.json", "p", "prefabs/p.json");
            assertThat(json(Files.readString(file)).get("assets")).as(ok)
                    .anySatisfy(e -> assertThat(e.getString("id")).isEqualTo("p"));
        }
        for (String bad : new String[] {"{\"assets\": [{\"id\": \"a\"}], \"other\": [{\"id\": \"b\"}]}", "{\"x\": 1}",
                "{\"assets\": [{\"id\": \"p\", \"path\": \"else.json\"}]}"}) {
            Files.writeString(file, bad);
            assertThatThrownBy(() -> PrefabFiles.addToManifest(dir, "manifest.json", "p", "prefabs/p.json")).as(bad)
                    .isInstanceOf(IOException.class);
            assertThat(Files.readString(file)).isEqualTo(bad);
        }
    }

    @Test
    void aFailedWriteThrowsAndLeavesWhatWasThere() throws IOException {
        Files.createDirectories(dir.resolve("prefabs/folder.json"));
        assertThatThrownBy(() -> PrefabFiles.save(dir, "prefabs/folder.json", PrefabDocument.empty(1)))
                .isInstanceOf(IOException.class);
        assertThat(dir.resolve("prefabs/folder.json")).isDirectory();
        assertThatThrownBy(() -> PrefabFiles.addToManifest(dir, "none.json", "p", "prefabs/p.json"))
                .isInstanceOf(IOException.class);
        assertThat(dir.resolve("none.json")).doesNotExist();
    }
}
