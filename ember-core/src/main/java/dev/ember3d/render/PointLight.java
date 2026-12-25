package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A light at its entity's world position, shining every way (F3-013), for a torch or a lamp. A component: add it next
 * to a {@code Transform}. Its light falls off as {@code intensity / (1 + d²)} with the distance {@code d} in metres.
 *
 * <p>On {@code LOW_POLY} each model is lit by the four point lights that reach it most strongly; lights farther than
 * {@link #range} from a model do not light it. Choosing them costs lights × models simple operations per frame.
 * With {@link RenderFeature#MANY_LIGHTS} and on
 * {@code SEMIREALISTIC} every light shines on all it reaches (F3-156), up to {@link Lighting#mostLights} in a view, and
 * fades out over the last part of its range. In prefab JSON:
 * {@code "PointLight": { "color": "#ffb060", "intensity": 8, "range": 6 }}.
 */
@PublicApi
public final class PointLight {

    /** Light colour, linear 0-1. */
    public final Color color = new Color(Color.WHITE);
    /** Brightness, 0 or more; at 1 m the light is {@code intensity / 2}. */
    @FieldHelp(min = 0f)
    public float intensity = 10f;
    /**
     * Metres, above 0: models farther away than this are not lit by it. Not a fade on {@code LOW_POLY}. On
     * {@code SEMIREALISTIC} the light ends there; short ranges keep many lights cheap.
     */
    @FieldHelp(value = "how far the light reaches", unit = "m", min = 0f)
    public float range = 10f;

    /**
     * Whether things cast shadows in this light, on {@code SEMIREALISTIC} (F3-155); on {@code LOW_POLY} it does nothing.
     * Only the {@code GraphicsSettings.pointShadows} lights that matter most get one, as each costs six pictures.
     * Keep the light outside the lamp's own model: what is farther than 10 cm from it casts one.
     */
    @FieldHelp("shadows on SEMIREALISTIC, for the lights that matter most")
    public boolean castsShadows;
    /** Times how much it matters when more lights want shadows than there is room for, 0 or more. */
    @FieldHelp(value = "how much its shadow matters beside others", min = 0f)
    public float shadowImportance = 1f;
    /** How much of its light fog shows on {@code SEMIREALISTIC} (F3-166): 0 for none, above 1 for a weak lamp. */
    @FieldHelp(value = "how much of its light fog shows", min = 0f, max = 10f)
    public float fogAmount = 1f;

    /**
     * Sets {@link #intensity} and {@link #range} from the light a real lamp gives off (F3-156), as its box says: a
     * candle about 12, a bulb 400 to 1500. An intensity of 1 stands for 10 candela. The range ends where little is
     * left; make it shorter where walls stop the light.
     */
    public void lumens(float lumens) {
        intensity = RealLight.intensity(lumens, 4.0 * Math.PI);
        range = RealLight.range(intensity);
    }
}
