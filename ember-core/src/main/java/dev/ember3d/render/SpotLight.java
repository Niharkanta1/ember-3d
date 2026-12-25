package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A cone of light from its entity's world position along its world forward axis (+Z) (F3-013), for a flashlight or
 * a stage light. A component: add it next to a {@code Transform}. It falls off like a {@link PointLight} and lights
 * models by the same rules, at most two on each with {@code LOW_POLY} unless the game asks for {@link RenderFeature#MANY_LIGHTS}. In prefab JSON: {@code "SpotLight": { "intensity": 20, "outerAngle": 25, "innerAngle": 15 }}.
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

    /**
     * Whether things cast shadows in this light, on {@code SEMIREALISTIC} (F3-155); on {@code LOW_POLY} one lamp
     * does, with {@link RenderFeature#LAMP_SHADOWS} (F3-167), from 30 cm on.
     * Only the {@code GraphicsSettings.spotShadows} lights that matter most get one.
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
     * Sets {@link #intensity} and {@link #range} from the light a real lamp gives off (F3-156), all of it inside the
     * cone: set {@link #outerAngle} first. See {@link PointLight#lumens}.
     */
    public void lumens(float lumens) {
        double cone = 2.0 * Math.PI * (1.0 - Math.cos(Math.toRadians(Math.max(1f, outerAngle))));
        intensity = RealLight.intensity(lumens, cone);
        range = RealLight.range(intensity);
    }
}
