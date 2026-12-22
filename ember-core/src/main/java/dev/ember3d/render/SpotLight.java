package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A cone of light from its entity's world position along its world forward axis (+Z) (F3-013), for a flashlight or
 * a stage light. A component: add it next to a {@code Transform}. It falls off like a {@link PointLight} and is chosen
 * per model the same way, up to the tier's spot slots (2 on {@code LOW_POLY}, 4 on {@code SEMIREALISTIC}). In prefab
 * JSON: {@code "SpotLight": { "intensity": 20, "outerAngle": 25, "innerAngle": 15 }}.
 */
@PublicApi
public final class SpotLight {

    /** Light colour, linear 0-1. */
    public final Color color = new Color(Color.WHITE);
    /** Brightness, 0 or more. */
    @FieldHelp(min = 0f)
    public float intensity = 20f;
    /** Metres, above 0: models farther away than this are not lit by it. */
    @FieldHelp(value = "how far the light reaches", unit = "m", min = 0f)
    public float range = 15f;
    /** Half-angle of the cone in degrees (0-90]: no light outside it. */
    @FieldHelp(value = "from the middle to where the light ends", unit = "deg", min = 0f, max = 89f)
    public float outerAngle = 30f;
    /** Half-angle in degrees, at most {@link #outerAngle}: full light inside it. */
    @FieldHelp(value = "from the middle to where it starts to fade", unit = "deg", min = 0f, max = 89f)
    public float innerAngle = 20f;
}
