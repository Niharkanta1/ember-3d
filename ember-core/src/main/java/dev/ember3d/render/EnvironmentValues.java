package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * The environment as it is drawn (F3-072), from {@link Environments#values()}. Colours are linear, 0-1; brightness is
 * in the intensities. Writing here lasts for one frame. Values that are no numbers are ignored.
 */
@PublicApi
public final class EnvironmentValues {

    /** The sky straight above; of a picture, the average of its upper part. The clear colour without a sky. */
    public final Color skyTop = new Color(Color.BLACK);
    /** The sky at the horizon. */
    public final Color skyHorizon = new Color(Color.BLACK);
    /** The sky below the horizon. */
    public final Color skyGround = new Color(Color.BLACK);
    /** The sun's colour, also of its disc in the sky. */
    public final Color sunColor = new Color(Color.WHITE);
    /** Ambient light on faces that look up. */
    public final Color ambientSky = new Color(Color.WHITE);
    /** Ambient light on faces that look down. */
    public final Color ambientGround = new Color(Color.WHITE);
    /** The fog's colour; alpha is its strength, 0 without fog. */
    public final Color fogColor = new Color(0f, 0f, 0f, 0f);
    /** Multiplies the finished picture's colours. */
    public final Color tint = new Color(Color.WHITE);

    /** The way the sunlight falls, from the sun into the world; length 1. */
    public final Vector3 sunDirection = new Vector3(0f, -1f, 0f);
    /** Brightness of the environment's sun; 0 when there is none. A {@link DirectionalLight} is not counted. */
    public float sunIntensity;
    /** Width of the sun's disc in degrees; 0 for none. The real sun has 0.5. */
    public float sunSize;
    /** Brightness of the glow around the sun, 0 for none. */
    public float sunGlow;
    /** Brightness of the ambient light. */
    public float ambientIntensity;
    /** Metres from the camera where fog starts. */
    public float fogStart;
    /** Metres where fog is complete. */
    public float fogEnd;
    /** Grading: multiplies the picture's brightness; 1 changes nothing. */
    public float exposure = 1f;
    /** Grading: 1 changes nothing, above 1 is stronger. */
    public float contrast = 1f;
    /** Grading: 1 changes nothing, 0 is grey. */
    public float saturation = 1f;

    /** Made by the renderer; games get theirs from {@link Environments#values()}. */
    public EnvironmentValues() {
    }
}
