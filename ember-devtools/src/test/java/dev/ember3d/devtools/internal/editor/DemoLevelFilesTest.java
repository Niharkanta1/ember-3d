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
 * The levels of demo-editor are as the editor saves them (F3-117, criterion 2): each opens and saves without a
 * difference. With {@code EMBER_WRITE_LEVELS=1} it saves them so, after {@code make_levels.py}.
 */
class DemoLevelFilesTest {

    private static final Path ASSETS = Path.of("..", "demos", "demo-editor", "core", "assets");

    @Test
    void eachFileOpensAndSavesWithoutADifference() throws IOException {
        int seen = 0;
        for (String folder : List.of("maps", "tilemaps", "tilesets", "dungeons", "environments", "materials", "prefabs",
                "effects", "trails")) {
            try (Stream<Path> files = Files.list(ASSETS.resolve(folder))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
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
        assertThat(seen).isGreaterThan(25);
    }

    private static String saved(String folder, JsonValue json) {
        Document<?> document = switch (folder) {
            case "maps" -> new MapDocument("map.x", json);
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
