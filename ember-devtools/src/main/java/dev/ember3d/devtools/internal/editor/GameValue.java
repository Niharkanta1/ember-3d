package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import java.util.Map;

/**
 * A component as it is in the played game, for the map its entity came from (F3-108).
 *
 * @param map the map's asset ID
 * @param object the name of the map object
 * @param values by field, or null for a pose
 * @param pose where the entity is in the world, or null for another component than its {@code Transform}
 */
public record GameValue(String map, String object, String component, Map<String, JsonValue> values, Transform pose) {
}
