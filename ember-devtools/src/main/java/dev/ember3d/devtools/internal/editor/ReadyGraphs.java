package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Shader graphs that new ones can begin as (F3-119). {@link ReadyEffects#bring} brings their pictures. */
final class ReadyGraphs {

    record Ready(String title, String file) {

        JsonValue json() {
            try (InputStream in = ReadyGraphs.class.getResourceAsStream("/ember/editor/graphs/" + file
                    + ShaderGraphDocument.ENDING)) {
                return new JsonReader().parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read " + file, e);
            }
        }

        ShaderGraph graph() {
            return ShaderGraph.of(json());
        }
    }

    static final List<Ready> ALL = List.of(
            new Ready("Dissolve", "dissolve"), new Ready("Hologram", "hologram"), new Ready("Moving water", "water"),
            new Ready("Flag in the wind", "flag"), new Ready("Rock from three sides", "rock"),
            new Ready("Heat haze (post effect)", "heat-haze"), new Ready("Outline (post effect)", "outline"));

    private ReadyGraphs() {
    }
}
