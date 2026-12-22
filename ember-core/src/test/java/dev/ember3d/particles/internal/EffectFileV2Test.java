package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Effect files of version 2 (F3-120). */
class EffectFileV2Test {

    private final List<String> problems = new ArrayList<>();

    private EffectData read(String text) {
        problems.clear();
        return EffectReader.read(TestEffects.parse(text), problems);
    }

    private EffectData emitters(String text) {
        return read("{ \"version\": 2, \"emitters\": [ " + text + " ] }");
    }

    @Test
    void everyKeyIsRead() {
        EffectData data = read("""
                { "version": 2, "priority": 3, "maxDistance": 40, "emitters": [
                  { "name": "fire", "delay": 0.1, "length": 2, "loop": true, "rate": 30, "perMetre": 4,
                    "bursts": [[0, 12], [0.5, 3, 6]], "max": 99, "space": "source", "inherit": 0.5,
                    "shape": { "type": "cone", "radius": 0.3, "angle": 20, "from": "edge" },
                    "offset": [0, 1, 0], "direction": [1, 0, 0], "lifetime": [0.4, 0.8],
                    "speed": { "value": [1, 2], "curve": [[0, 1], [1, 0]] },
                    "size": { "value": [0.5, 1], "curve": [[0, 0.2], [0.5, 1], [1, 0]] },
                    "turn": [0, 90], "spin": [-10, 10], "color": { "gradient": [[0, "#ff0000"], [1, "#00ff0000"]] },
                    "alpha": { "curve": [[0, 0], [1, 1]] }, "gravity": -1, "drag": 0.5, "wind": 0.6, "wander": 0.1,
                    "turbulence": { "strength": 0.4, "scale": 1, "speed": 2 },
                    "swirl": { "speed": 90, "axis": [0, 0, 2] }, "pull": { "strength": 3, "to": [0, 2, 0], "end": 0.1 },
                    "floor": -3, "collide": { "with": "shapes", "then": "stick", "bounce": 0.1, "friction": 0.3,
                      "radius": 0.05, "hits": 2, "height": 1 },
                    "onHit": { "decal": { "texture": "texture.scorch", "size": 0.4, "lifetime": 3,
                      "color": "#000000" }, "sound": "sfx.hit", "volume": 0.5, "chance": 0.7 },
                    "onDeath": { "start": "smoke" },
                    "draw": "flat", "stretch": 0.2, "texture": "texture.fire", "blend": "alpha", "soft": 0.3,
                    "sort": true, "lit": 0.8, "sheet": { "columns": 4, "rows": 2, "frames": 7, "random": true },
                    "light": { "color": "#ff8800", "intensity": 20, "range": 5, "flicker": 0.3 } },
                  { "name": "smoke", "bursts": [[0, 1]], "color": ["#111111", "#222222"] } ] }""");
        assertThat(problems).isEmpty();
        assertThat(data.priority).isEqualTo(3);
        assertThat(data.maxDistance).isEqualTo(40f);
        EmitterData e = data.emitters[0];
        assertThat(e.max).isEqualTo(99);
        assertThat(e.bursts).containsExactly(0f, 12f, 12f, 0.5f, 3f, 6f);
        assertThat(e.speed.at(0.5f)).isEqualTo(0.5f);
        assertThat(e.minSize).isEqualTo(0.5f);
        assertThat(e.size.at(0.5f)).isEqualTo(1f);
        assertThat(e.color.at(1f, 1)).isEqualTo(1f);
        assertThat(e.color.at(0.5f, 3)).as("half gone, times a half").isBetween(0.24f, 0.26f);
        assertThat(e.swirlZ).isEqualTo(1f);
        assertThat(e.onHit).isEqualTo(EmitterData.Hit.STICK);
        assertThat(e.hit.decal.texture).isEqualTo("texture.scorch");
        assertThat(e.death.emitter).isEqualTo(1);
        assertThat(e.draw).isEqualTo(EmitterData.Draw.FLAT);
        assertThat(e.frames).isEqualTo(7);
        assertThat(data.emitters[1].onlyByEvent).isTrue();
        assertThat(data.emitters[1].color2).isNotNull();
        assertThat(data.loops()).isTrue();
    }

    @Test
    void everyMistakeIsNamedWithItsEmitter() {
        assertThat(emitters("""
                { "name": "a", "rate": -1, "sise": 2, "lifetime": [3, 2], "shape": "star", "color": "red",
                  "size": { "curve": [[0.5, 1], [0.2, 1]] }, "draw": "model", "collide": { "wiht": "x" } }"""))
                .isNull();
        assertThat(problems).allMatch(p -> p.startsWith("emitter \"a\": ") || !p.startsWith("emitter"))
                .anyMatch(p -> p.contains("\"rate\" must be from 0 to 10000"))
                .anyMatch(p -> p.contains("unknown key \"sise\""))
                .anyMatch(p -> p.contains("\"lifetime\"")).anyMatch(p -> p.contains("halfBall"))
                .anyMatch(p -> p.contains("\"red\"") || p.contains("\"color\""))
                .anyMatch(p -> p.contains("a curve must be")).anyMatch(p -> p.contains("needs a \"model\""))
                .anyMatch(p -> p.contains("\"wiht\"")).anyMatch(p -> p.contains("makes no particles"));
    }

    @Test
    void circlesAndLostEmittersAreRefused() {
        assertThat(emitters("""
                { "name": "a", "bursts": [[0, 1]], "onDeath": { "start": "b" } },
                { "name": "b", "bursts": [[0, 1]], "onHit": { "start": "c" } },
                { "name": "c", "bursts": [[0, 1]], "onBirth": { "start": "b" } }""")).isNull();
        assertThat(problems).singleElement().asString().contains("starts itself");
        assertThat(emitters("{ \"name\": \"a\", \"bursts\": [[0, 1]], \"onDeath\": { \"start\": \"x\" } }")).isNull();
        assertThat(problems).singleElement().asString().contains("\"x\", which is no emitter");
        assertThat(emitters("""
                { "name": "a", "bursts": [[0, 1]], "onDeath": { "start": "b" } }, { "name": "b", "rate": 3 }"""))
                .isNull();
        assertThat(problems).singleElement().asString().contains("no \"bursts\"");
    }

    @Test
    void theLimitFollowsFromRateAndLife() {
        assertThat(emitters("{ \"rate\": 30, \"lifetime\": [1, 2], \"bursts\": [[0, 5]] }").emitters[0].max)
                .isEqualTo(65);
        assertThat(emitters("{ \"rate\": 9000, \"lifetime\": 5 }").emitters[0].max)
                .isEqualTo(EffectReader.MAX_PARTICLES);
    }
}
