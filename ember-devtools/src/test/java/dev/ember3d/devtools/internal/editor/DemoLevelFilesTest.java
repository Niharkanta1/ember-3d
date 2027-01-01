package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The levels of demo-editor and demo-fps are as the editor saves them (F3-117, criterion 2; F3-131): each opens and
 * saves without a difference. With {@code EMBER_WRITE_LEVELS=1} it saves them so, after {@code make_levels.py}.
 */
class DemoLevelFilesTest {

    @Test
    void eachFileOpensAndSavesWithoutADifference() throws IOException {
        assertThat(files("demo-editor")).isGreaterThan(25);
        assertThat(files("demo-fps")).isGreaterThan(15);
        assertThat(files("demo-rpg3d")).isGreaterThan(40);
        assertThat(files("demo-racing")).isGreaterThan(15);
        assertThat(files("demo-strategy")).isGreaterThan(20);
        assertThat(files("demo-sim")).isGreaterThan(20);
        assertThat(files("demo-wilds")).isGreaterThan(80);
    }

    private static int files(String demo) throws IOException {
        Path assets = Path.of("..", "demos", demo, "core", "assets");
        int seen = 0;
        for (String folder : List.of("maps", "tilemaps", "tilesets", "dungeons", "environments", "materials", "prefabs",
                "effects", "trails", "lands/wilds")) {
            if (!Files.isDirectory(assets.resolve(folder))) {
                continue;
            }
            try (Stream<Path> files = Files.list(assets.resolve(folder))) {
                for (Path file : files.filter(f -> isRead(folder, f.toString())).toList()) {
                    String before = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
                    String after = saved(folder, new JsonReader().parse(before));
                    if ("1".equals(System.getenv("EMBER_WRITE_LEVELS"))) {
                        Files.writeString(file, after, StandardCharsets.UTF_8);
                    } else {
                        assertThat(after).as(file.toString()).isEqualTo(before);
                    }
                    seen++;
                }
            }
        }
        return seen;
    }

    /** A land's folder has its pieces' maps; the grounds are saved together (F3-184). */
    private static boolean isRead(String folder, String file) {
        return file.endsWith(folder.startsWith("lands") ? ".map.json" : ".json");
    }

    private static String saved(String folder, JsonValue json) {
        Document<?> document = switch (folder) {
            case "maps", "lands/wilds" -> new MapDocument("map.x", json);
            case "tilemaps" -> new TileMapDocument("tilemap.x", json);
            case "tilesets" -> new TileSetDocument("tileset.x", json);
            case "dungeons" -> new DungeonDocument("dungeon.x", json);
            case "environments" -> new EnvironmentDocument("env.x", json);
            case "materials" -> new MaterialDocument("material.x", json);
            case "prefabs" -> new PrefabDocument("prefab.x", json, null);
            default -> new EffectDocument("effect.x", folder.equals("trails"), json);
        };
        return document.text().get();
    }
}
