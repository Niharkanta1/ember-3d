package dev.ember3d.camera;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.core.PublicApi;

/**
 * Trauma-based camera shake (F3-019; Ember2D F-004). Put it on a camera entity next to a {@link TopDownCamera} or
 * {@link OrbitCamera} and add trauma on hits and explosions. Strength is trauma squared; the offset is smooth noise
 * along the camera's right and up axes plus a roll around its view direction. Trauma decays on scaled time.
 */
@PublicApi
public final class CameraShake {

    /** Largest offset at full trauma, in metres. */
    public float maxOffset = 0.3f;
    /** Largest roll at full trauma, in degrees. */
    public float maxRoll = 2f;
    /** Speed of the shake, in hertz. */
    public float frequency = 12f;
    /** Trauma lost per second of game time. */
    public float decay = 1.5f;

    private float trauma;
    private float time;
    private final float phaseX = MathUtils.random(MathUtils.PI2);
    private final float phaseY = MathUtils.random(MathUtils.PI2);
    private final float phaseRoll = MathUtils.random(MathUtils.PI2);

    /** Adds trauma; the total stays between 0 and 1. */
    public void addTrauma(float amount) {
        trauma = MathUtils.clamp(trauma + amount, 0f, 1f);
    }

    /** The current trauma, 0 to 1. */
    public float trauma() {
        return trauma;
    }

    /** Advances the noise and decays trauma; called by the rig systems once per frame. */
    void update(float delta) {
        time += delta;
        trauma = Math.max(0f, trauma - decay * delta);
    }

    /** Shake strength: trauma squared. */
    float strength() {
        return trauma * trauma;
    }

    /** Smooth noise in -1..1 for the x offset. */
    float noiseX() {
        return noise(phaseX);
    }

    /** Smooth noise in -1..1 for the y offset. */
    float noiseY() {
        return noise(phaseY);
    }

    /** Smooth noise in -1..1 for the roll. */
    float noiseRoll() {
        return noise(phaseRoll);
    }

    private float noise(float phase) {
        float t = MathUtils.PI2 * frequency * time;
        return (MathUtils.sin(t + phase) + 0.5f * MathUtils.sin(1.73f * t + 2.1f * phase)) / 1.5f;
    }
}
