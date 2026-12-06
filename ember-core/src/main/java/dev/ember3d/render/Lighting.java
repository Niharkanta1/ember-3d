package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * Scene-wide light settings (F3-013), from {@code renderer.lighting()}: ambient light, the default sun, the shadow map
 * and fog. The renderer reads them every frame, so changing a field takes effect on the next frame. They belong to the
 * renderer, not to a scene: set them in {@code Scene.enter}, and {@link #reset()} restores the defaults.
 *
 * <p>Turning {@link #shadows} or {@link #fog} on or off compiles new shader variants once (milliseconds); other
 * changes cost nothing. Invalid values fail in dev runs, naming the field; release builds log once and clamp.
 */
@PublicApi
public final class Lighting {

    /** Ambient light colour, linear 0-1. */
    public final Color ambientColor = new Color(Color.WHITE);
    /** Ambient brightness, 0 or more. */
    public float ambientIntensity = 0.45f;
    /** Adds a sun (from above at an angle, intensity 3) when the world has no {@link DirectionalLight}. */
    public boolean defaultSun = true;

    /** Whether the first shadow-casting directional light renders the shadow map. */
    public boolean shadows = true;
    /** Metres covered by the shadow map: a square centred half this distance ahead of the camera. Above 0. */
    public float shadowDistance = 30f;
    /**
     * Shadow map size in pixels: a power of two from 256 to 4096, or 0 (the default) for the quality tier's size
     * (1024 on {@code LOW_POLY}, 2048 on {@code SEMIREALISTIC}). Changing it re-creates the map.
     */
    public int shadowMapSize;
    /** Depth bias against shadow acne (stripes on lit faces), in depth-map units, 0 or more. */
    public float shadowBias = 0.002f;

    /** Whether distant models fade into {@link #fogColor}. */
    public boolean fog;
    /** Fog colour; alpha 0 (the default) uses the renderer's clear colour, so models fade into the background. */
    public final Color fogColor = new Color(0f, 0f, 0f, 0f);
    /** Metres from the camera where fog starts, 0 or more. */
    public float fogStart = 20f;
    /** Metres where fog is complete; greater than {@link #fogStart}. */
    public float fogEnd = 80f;
    /** Shape of the fog between start and end: 1 is linear, above 1 keeps near things clear longer. Above 0. */
    public float fogExponent = 1f;

    /** Settings with their defaults. */
    public Lighting() {
    }

    /** Restores every default. Returns this. */
    public Lighting reset() {
        ambientColor.set(Color.WHITE);
        ambientIntensity = 0.45f;
        defaultSun = true;
        shadows = true;
        shadowDistance = 30f;
        shadowMapSize = 0;
        shadowBias = 0.002f;
        fog = false;
        fogColor.set(0f, 0f, 0f, 0f);
        fogStart = 20f;
        fogEnd = 80f;
        fogExponent = 1f;
        return this;
    }

    /**
     * The first invalid setting as a message ({@code "Lighting.fogEnd (10.0) must be greater than fogStart (20.0)"}),
     * or null when every value is valid. Allocates only when a value is invalid.
     */
    public String problem() {
        if (!(ambientIntensity >= 0f)) {
            return "Lighting.ambientIntensity must be >= 0, got " + ambientIntensity;
        }
        if (!(shadowDistance > 0f)) {
            return "Lighting.shadowDistance must be > 0, got " + shadowDistance;
        }
        if (shadowMapSize != 0 && (shadowMapSize < 256 || shadowMapSize > 4096
                || Integer.bitCount(shadowMapSize) != 1)) {
            return "Lighting.shadowMapSize must be 0 (the tier's size) or a power of two from 256 to 4096, got "
                    + shadowMapSize;
        }
        if (!(shadowBias >= 0f)) {
            return "Lighting.shadowBias must be >= 0, got " + shadowBias;
        }
        if (!(fogStart >= 0f)) {
            return "Lighting.fogStart must be >= 0, got " + fogStart;
        }
        if (!(fogEnd > fogStart)) {
            return "Lighting.fogEnd (" + fogEnd + ") must be greater than fogStart (" + fogStart + ")";
        }
        if (!(fogExponent > 0f)) {
            return "Lighting.fogExponent must be > 0, got " + fogExponent;
        }
        return null;
    }

    /** Clamps every value into its valid range (release builds, after {@link #problem()} reported it). */
    public void clamp() {
        if (!(ambientIntensity >= 0f)) {
            ambientIntensity = 0f;
        }
        if (!(shadowDistance > 0f)) {
            shadowDistance = 30f;
        }
        if (shadowMapSize != 0 && (shadowMapSize < 256 || shadowMapSize > 4096
                || Integer.bitCount(shadowMapSize) != 1)) {
            shadowMapSize = 0;
        }
        if (!(shadowBias >= 0f)) {
            shadowBias = 0f;
        }
        if (!(fogStart >= 0f)) {
            fogStart = 0f;
        }
        if (!(fogEnd > fogStart)) {
            fogEnd = fogStart + 1f;
        }
        if (!(fogExponent > 0f)) {
            fogExponent = 1f;
        }
    }
}
