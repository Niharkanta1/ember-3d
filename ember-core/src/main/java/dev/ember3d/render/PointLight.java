package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A light at its entity's world position, shining every way (F3-013), for a torch or a lamp. A component: add it next
 * to a {@code Transform}. Its light falls off as {@code intensity / (1 + d²)} with the distance {@code d} in metres.
 *
 * <p>Each model is lit by the point lights that reach it most strongly, up to the quality tier's slots (4 on
 * {@code LOW_POLY}, 8 on {@code SEMIREALISTIC}); lights farther than {@link #range} from a model do not light it.
 * Choosing them costs lights × models simple operations per frame. In prefab JSON:
 * {@code "PointLight": { "color": "#ffb060", "intensity": 8, "range": 6 }}.
 */
@PublicApi
public final class PointLight {

    /** Light colour, linear 0-1. */
    public final Color color = new Color(Color.WHITE);
    /** Brightness, 0 or more; at 1 m the light is {@code intensity / 2}. */
    @FieldHelp(min = 0f)
    public float intensity = 10f;
    /** Metres, above 0: models farther away than this are not lit by it. Not a fade. */
    @FieldHelp(value = "how far the light reaches", unit = "m", min = 0f)
    public float range = 10f;
}
