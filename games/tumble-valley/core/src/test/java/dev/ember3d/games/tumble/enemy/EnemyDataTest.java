package dev.ember3d.games.tumble.enemy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** The enemies' data files (F3-092): the game's own read as written, and errors naming the file and the field. */
class EnemyDataTest {

    private static final Map<String, String> FILES = Map.of("world.fights", "world/fights.json",
            "enemy.scuttler", "enemies/scuttler.json", "enemy.lobber", "enemies/lobber.json",
            "enemy.bruiser", "enemies/bruiser.json");

    private static String file(String id) {
        try {
            return Files.readString(Path.of("assets", FILES.get(id)), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Function<String, JsonValue> files(Map<String, String> replaced) {
        return id -> new JsonReader().parse(replaced.containsKey(id) ? replaced.get(id) : file(id));
    }

    @Test
    void theGamesDataReadsAsWritten() {
        EnemyData data = EnemyData.read(files(Map.of()));
        assertThat(data.maxAlive()).isEqualTo(24);
        assertThat(data.budget("forest", 0)).isEqualTo(2);
        assertThat(data.budget("ruins", 3)).isEqualTo(10);
        assertThat(data.budget("nowhere", 3)).isZero();
        assertThat(data.pick("forest", 0.99f)).isEqualTo("scuttler");
        assertThat(data.pick("quarry", 0f)).isEqualTo("scuttler");
        assertThat(data.pick("nowhere", 0.5f)).isNull();
        EnemyKind scuttler = data.kind("scuttler");
        assertThat(scuttler.cost()).isEqualTo(1);
        assertThat(scuttler.swarmMin()).isEqualTo(4);
        assertThat(scuttler.bite()).isNotNull();
        assertThat(scuttler.lob()).isNull();
        assertThat(data.kind("lobber").lob().prefersHeight()).isEqualTo(1.5f);
        assertThat(data.kind("bruiser").charge().range()).isEqualTo(10f);
        assertThat(data.kind("bruiser").armour().frontDegrees()).isEqualTo(140f);
    }

    @Test
    void aHardLandingHurtsBySpeedAboveTheSafeOne() {
        EnemyKind.Landing landing = EnemyData.read(files(Map.of())).kind("scuttler").landing();
        assertThat(landing.damage(5f)).isZero();
        assertThat(landing.damage(6.5f)).isEqualTo(1);
        assertThat(landing.damage(9f)).isEqualTo(3);
    }

    @Test
    void errorsNameTheFileAndEveryWrongField() {
        Map<String, String> wrong = new HashMap<>();
        wrong.put("enemy.lobber", file("enemy.lobber").replace("\"every\": 2.2", "\"every\": -1")
                .replaceFirst("\\{", "{ \"speed\": 3,"));
        assertThatThrownBy(() -> EnemyData.read(files(wrong)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("enemies/lobber.json")
                .hasMessageContaining("every")
                .hasMessageContaining("speed");
    }

    @Test
    void aMixNamingAnUnknownKindIsRefused() {
        Map<String, String> wrong = Map.of("world.fights", file("world.fights").replace("\"bruiser\": 1",
                "\"brute\": 1"));
        assertThatThrownBy(() -> EnemyData.read(files(wrong)))
                .hasMessageContaining("world/fights.json")
                .hasMessageContaining("brute");
    }
}
