package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.particles.ParticleEffect;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Effect files (F3-074, criterion 5). */
class EffectFileTest {

    private final Map<String, JsonValue> files = new LinkedHashMap<>();
    private int generation;
    private final ParticlePool pool = new ParticlePool();

    private static ParticleEffect read(String text, List<String> problems) {
        return EffectFile.read(new JsonReader().parse(text), problems);
    }

    private void file(String text) {
        files.put("effect.rain", new JsonReader().parse(text));
        generation++;
    }

    private Assets assets() {
        return (Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> files.get((String) args[0]);
                    case "contains", "isLoaded" -> files.containsKey((String) args[0]);
                    case "type" -> files.containsKey((String) args[0]) ? "effect" : null;
                    case "ids" -> List.copyOf(files.keySet());
                    case "path" -> args[0];
                    case "generation" -> generation;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void everyKeyIsRead() {
        List<String> problems = new ArrayList<>();
        ParticleEffect e = read("""
                { "version": 1, "texture": "texture.drop", "additive": false, "count": 5, "lifetime": [1, 2],
                  "speed": [3, 4], "spread": 10, "gravity": 5, "drag": 6, "size": [0.2, 0.1],
                  "colors": ["#ff0000", "#00ff0080"], "randomRotation": false, "spin": [-7, 8], "stretch": 0.5,
                  "windShare": 0.6, "wander": 0.7, "fadeIn": 0.8, "floor": -9 }""", problems);
        assertThat(problems).isEmpty();
        assertThat(e).usingRecursiveComparison().isEqualTo(expected());
    }

    private static ParticleEffect expected() {
        ParticleEffect e = new ParticleEffect("texture.drop").setLifetime(1f, 2f).setSpeed(3f, 4f).setSizes(0.2f, 0.1f)
                .setColors(Color.RED, Color.valueOf("00ff0080"));
        e.additive = false;
        e.count = 5;
        e.spread = 10f;
        e.gravity = 5f;
        e.drag = 6f;
        e.randomRotation = false;
        e.minSpin = -7f;
        e.maxSpin = 8f;
        e.stretch = 0.5f;
        e.windShare = 0.6f;
        e.wander = 0.7f;
        e.fadeIn = 0.8f;
        e.floor = -9f;
        return e;
    }

    @Test
    void whatIsLeftOutHasTheFieldsDefault() {
        List<String> problems = new ArrayList<>();
        assertThat(read("{ \"version\": 1, \"texture\": null }", problems)).usingRecursiveComparison()
                .isEqualTo(new ParticleEffect());
        assertThat(problems).isEmpty();
    }

    @Test
    void allProblemsAreNamedAtOnce() {
        List<String> problems = new ArrayList<>();
        assertThat(read("""
                { "texture": 5, "count": -1, "speed": [4, 3], "size": 2, "colors": ["red", "#fff"], "windShare": 2,
                  "sped": [1, 2] }""", problems)).isNull();
        assertThat(String.join("\n", problems)).contains("\"texture\"", "\"count\"", "\"speed\" must have the smaller",
                "\"size\" must be two numbers", "\"colors\" must be two colours", "\"windShare\" must be from",
                "unknown key \"sped\"", "\"version\" is required");
        assertThat(problems).hasSize(8);
    }

    @Test
    void theEnginesOwnAreThere() {
        for (String name : EffectLibrary.BUILT_IN) {
            assertThat(pool.effect(name)).as(name).isNotNull();
        }
    }

    @Test
    void aFileIsUsedByItsIdAndReadAgain() {
        pool.bind(assets(), true);
        assertThat(pool.effect("effect.rain")).isNull();
        file("{ \"version\": 1, \"count\": 3 }");
        assertThat(pool.burst("effect.rain", 0f, 0f, 0f, 0f, 1f, 0f)).isEqualTo(3);
        file("{ \"version\": 1, \"count\": 4 }");
        assertThat(pool.burst("effect.rain", 0f, 0f, 0f, 0f, 1f, 0f)).isEqualTo(4);
        file("{ \"version\": 1, \"count\": \"many\" }");   // logged; what was read before stays
        assertThat(pool.burst("effect.rain", 0f, 0f, 0f, 0f, 1f, 0f)).isEqualTo(4);
        assertThatThrownBy(() -> pool.define("effect.rain", new ParticleEffect())).hasMessageContaining("effect file");
    }

    @Test
    void aWrongFileThrowsInDevRunsAndIsLoggedInReleases() {
        file("{ \"version\": 1, \"count\": -2, \"texture\": \"texture.gone\" }");
        pool.bind(assets(), true);
        assertThatThrownBy(() -> pool.effect("effect.rain")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("effect.rain").hasMessageContaining("\"count\"");
        pool.bind(assets(), false);
        assertThat(pool.burst("effect.rain", 0f, 0f, 0f, 0f, 1f, 0f)).isZero();
    }
}
