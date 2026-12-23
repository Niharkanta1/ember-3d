package dev.ember3d.devtools.internal;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.debug.DebugOverlay;

/**
 * What the program adds to a map that is edited, for things the tools do not know because their modules are optional,
 * such as navmeshes (F3-117).
 */
public interface MapExtra {

    /** Draws over the scene; each frame while a map is edited. */
    void shapes(DebugOverlay debug);

    /**
     * An object of the open map with its game's own properties.
     *
     * @param number for {@link EmbeddedTools#setProperties}
     * @param pose in the world, not to be changed
     * @param properties not to be changed
     */
    record Marked(int number, String name, Matrix4 pose, JsonValue properties) {
    }
}
