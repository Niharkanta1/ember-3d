package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * Scene-wide light settings (F3-013), from {@code renderer.lighting()}: ambient light, the default sun, the shadow map
 * and fog. The renderer reads them every frame, so changing a field takes effect on the next frame. They belong to the
 * renderer, not to a scene: set them in {@code Scene.enter}, and {@link #reset()} restores the defaults.
 *
 * <p>Turning {@link #shadows}, {@link #fog}, low fog, {@link #fogSky} or soft edges on or off compiles new shader variants once (milliseconds); other
 * changes cost nothing. Invalid values fail in dev runs, naming the field; release builds log once and clamp.
 */
@PublicApi
public final class Lighting {

    private static final float DEFAULT_SHADOW_BIAS = 0.01f;

    /** Ambient light colour, linear 0-1. */
    public final Color ambientColor = new Color(Color.WHITE);
    /** Ambient brightness, 0 or more. */
    public float ambientIntensity = 0.45f;
    /** Adds a sun (from above at an angle, intensity 3) when the world has no {@link DirectionalLight}. */
    public boolean defaultSun = true;

    /** Whether the first shadow-casting directional light renders the shadow map. */
    public boolean shadows = true;
    /**
     * Metres covered by the shadow map: a square centred half this distance ahead of the camera; 0 (the default) is
     * the graphics level's distance ({@link GraphicsSettings#shadowDistance}, F3-083).
     */
    public float shadowDistance;
    /**
     * Shadow map size in pixels: a power of two from 256 to 4096, or 0 (the default) for the graphics level's size
     * ({@link GraphicsSettings#shadowMapSize}, F3-083). Changing it re-creates the map.
     */
    public int shadowMapSize;
    /**
     * Metres behind a surface that its own shadow leaves out, 0 or more, against shadow acne (stripes on lit faces).
     * Larger values move shadows away from the things that cast them. The same at every shadow distance.
     */
    public float shadowBias = DEFAULT_SHADOW_BIAS;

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

    /** Low fog (F3-073): metres above which there is none. It works without {@link #fog} too. */
    public float fogLowTop;
    /** Metres below which it is full; less than {@link #fogLowTop}. */
    public float fogLowBottom = -1f;
    /** How much of a thing 10 metres of full low fog hide, 0 (the default: no low fog) to 1. */
    public float fogLowAmount;
    /** Low fog's colour; alpha 0 (the default) is the fog's. */
    public final Color fogLowColor = new Color(0f, 0f, 0f, 0f);
    /** Fog takes the colour of the sky behind it (F3-073). It needs an environment with a sky. */
    public boolean fogSky;

    /**
     * Width of the shadows' edges (F3-073): 0 (the default) is sharp with 4 samples, 1 about two map pixels with 9,
     * 2 about four with 16. Toon shading keeps its hard edge.
     */
    public int shadowSoftness;
    /** 1 (the default): no light of the sun in a shadow; 0: no shadow. */
    public float shadowStrength = 1f;

    /** Settings with their defaults. */
    public Lighting() {
    }

    /** Restores every default. Returns this. */
    public Lighting reset() {
        ambientColor.set(Color.WHITE);
        ambientIntensity = 0.45f;
        defaultSun = true;
        shadows = true;
        shadowDistance = 0f;
        shadowMapSize = 0;
        shadowBias = DEFAULT_SHADOW_BIAS;
        fog = false;
        fogColor.set(0f, 0f, 0f, 0f);
        fogStart = 20f;
        fogEnd = 80f;
        fogExponent = 1f;
        fogLowTop = 0f;
        fogLowBottom = -1f;
        fogLowAmount = 0f;
        fogLowColor.set(0f, 0f, 0f, 0f);
        fogSky = false;
        shadowSoftness = 0;
        shadowStrength = 1f;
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
        if (!(shadowDistance >= 0f)) {
            return "Lighting.shadowDistance must be > 0, or 0 for the graphics level's, got " + shadowDistance;
        }
        if (shadowMapSize != 0 && (shadowMapSize < 256 || shadowMapSize > 4096
                || Integer.bitCount(shadowMapSize) != 1)) {
            return "Lighting.shadowMapSize must be 0 (the graphics level's size) or a power of two from 256 to 4096, got "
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
        if (!(fogLowBottom < fogLowTop)) {
            return "Lighting.fogLowBottom (" + fogLowBottom + ") must be less than fogLowTop (" + fogLowTop + ")";
        }
        if (!(fogLowAmount >= 0f && fogLowAmount <= 1f)) {
            return "Lighting.fogLowAmount must be from 0 to 1, got " + fogLowAmount;
        }
        if (shadowSoftness < 0 || shadowSoftness > 2) {
            return "Lighting.shadowSoftness must be 0, 1 or 2, got " + shadowSoftness;
        }
        if (!(shadowStrength >= 0f && shadowStrength <= 1f)) {
            return "Lighting.shadowStrength must be from 0 to 1, got " + shadowStrength;
        }
        return null;
    }

    /** Clamps every value into its valid range (release builds, after {@link #problem()} reported it). */
    public void clamp() {
        if (!(ambientIntensity >= 0f)) {
            ambientIntensity = 0f;
        }
        if (!(shadowDistance >= 0f)) {
            shadowDistance = 0f;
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
        if (!(fogLowBottom < fogLowTop)) {
            fogLowTop = Float.isFinite(fogLowTop) ? fogLowTop : 0f;
            fogLowBottom = fogLowTop - 1f;
        }
        fogLowAmount = fogLowAmount >= 0f ? Math.min(1f, fogLowAmount) : 0f;
        shadowSoftness = Math.max(0, Math.min(2, shadowSoftness));
        shadowStrength = shadowStrength >= 0f ? Math.min(1f, shadowStrength) : 0f;
    }
}
