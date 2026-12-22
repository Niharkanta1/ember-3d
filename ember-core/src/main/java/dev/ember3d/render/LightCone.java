package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Light that can be seen in the air (F3-074), for a street lamp or a window: a cone from the entity's world position
 * along its world forward axis (+Z). It is a picture only and lights nothing; add a {@link SpotLight} for that, whose
 * angle and colour it takes, and whose {@link Flicker}. In prefab JSON:
 * {@code "SpotLight": { }, "LightCone": { "length": 4 }}.
 *
 * <p>Where the depth of the scene can be read it ends softly at walls. The first one on the screen makes the world be
 * drawn into a picture first, on devices that can only copy the depth, as {@code ember.water} does.
 */
@PublicApi
public final class LightCone {

    /** Metres, above 0; it fades out on the way. */
    @FieldHelp(unit = "m", min = 0f)
    public float length = 4f;
    /** Half-angle of the cone in degrees, up to 80; 0 takes the spot light's outer angle, or 30 without one. */
    @FieldHelp(value = "0 takes the spot light's", unit = "deg", min = 0f, max = 89f)
    public float angle;
    /** Colour; with alpha 0 the light's. */
    public final Color color = new Color(0f, 0f, 0f, 0f);
    /** Brightness where the line of sight goes through its middle, 0 to 1. */
    @FieldHelp(min = 0f)
    public float strength = 0.25f;
    /** How much of it fades towards its sides, 0 (nearly even) to 1. */
    @FieldHelp(min = 0f, max = 1f)
    public float softness = 0.6f;
}
