package dev.ember3d.render;

import dev.ember3d.core.PublicApi;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * What a {@link GraphicsLevel} means (F3-083). {@code renderer.graphics()} returns the live settings of the level in
 * force; the renderer keeps one object per level, so what a game changes in it stays with that level.
 *
 * <p>The renderer reads {@link #renderScale}, {@link #shadowMapSize}, {@link #shadowDistance},
 * {@link #instancedShadows}, {@link #unitShadows} and {@link #smoothSeeThrough} only in {@code setGraphicsLevel}: after changing one, set
 * the same level again. The others are read by the systems that build or spawn by level (grass, ragdolls, streaming),
 * so a change shows in what is made after it.
 *
 * <pre>{@code
 * renderer.graphics().shadowDistance = 30f;                 // this game's rooms are small
 * renderer.setGraphicsLevel(renderer.graphicsLevel());      // takes effect from the next frame on
 * }</pre>
 */
@PublicApi
public final class GraphicsSettings {

    /** Whether it is for {@link QualityTier#LOW_POLY}, which has plain edges at first. */
    private final boolean lowPoly;

    private static final int SMALLEST_SHADOW_MAP = 256;
    private static final int LARGEST_SHADOW_MAP = 4096;

    /** The share of the window's width and height the world is drawn at, 0.25 to 1. */
    public float renderScale;
    /** Shadow map size in pixels, a power of two from 256 to 4096; {@link Lighting#shadowMapSize} goes first. */
    public int shadowMapSize;
    /** Metres covered by the shadow map, above 0; {@link Lighting#shadowDistance} goes first. */
    public float shadowDistance;
    /** The share of the grass that is planted, 0 to 1. */
    public float grassDensity;
    /** Metres from the camera at which grass is gone, above 0. */
    public float grassFadeEnd;
    /** How many of a theme's grass kinds are planted, the shortest first; 1 or more. */
    public int grassKinds;
    /** Maps of the sun's shadow on {@code SEMIREALISTIC} (F3-155), 1 to 4; {@link Lighting#cascades} goes first. */
    public int cascades;
    /** Metres from the camera to where the last of them ends; {@link Lighting#shadowDistance} goes first. */
    public float cascadeDistance;
    /**
     * Lamps that shine in a view (F3-156), 0 to 256; the strongest go first. On {@code LOW_POLY} for
     * {@link RenderFeature#MANY_LIGHTS}, at most 32.
     */
    public int mostLights;
    /** Spot lights that cast shadows at once, 0 to 8; on {@code LOW_POLY} for {@link RenderFeature#LAMP_SHADOWS}, 0 or 1. */
    public int spotShadows;
    /** Point lights that do on {@code SEMIREALISTIC}, 0 to 2. */
    public int pointShadows;
    /** Instanced models, such as trees, cast shadows. */
    public boolean instancedShadows;
    /** Instanced models with a {@code BakedAnimator} cast shadows (F3-143). */
    public boolean unitShadows;
    /** {@link SeeThroughWindow.Style#SMOOTH} is drawn smooth; otherwise it is drawn dithered. */
    public boolean smoothSeeThrough;
    /** Ragdolls that move at the same time, 0 or more. */
    public int ragdolls;
    /** Generated areas drawn around the player, 1 or more. */
    public int areasDrawn;

    /** The post effects that environments bring along (F3-124) are drawn; those the game adds always are. */
    public boolean environmentEffects;

    private final GraphicsLevel level;

    /** Most particles of effects that play (F3-120) at once; the least important effects end first. */
    public int particles;
    /** The share of its particles that each emitter of an effect makes, 0 to 1. */
    public float particleShare;
    /** How many particles ask in a frame whether a wall is in their way; the others wait for their turn. */
    public int particleRays;
    /**
     * Whether particles that ask for it fade out in front of what stands behind them. At {@link GraphicsLevel#MEDIUM}
     * only on devices that read the depth in place; elsewhere it needs a copy of the picture's depth.
     */
    public boolean softParticles;

    /**
     * How finely lit fog (F3-166) is worked out on {@link QualityTier#SEMIREALISTIC}: 1 to 3, in 160 x 90 to 288 x 162
     * places across the picture; 0 for none. On {@code LOW_POLY}, for {@link RenderFeature#LIT_FOG}, 1 works it out in
     * one go and without shadows in it, 2 and 3 in eight steps with the sun's.
     */
    public int litFog;

    /**
     * How finely the darker corners of {@link Occlusion} are worked out on {@link QualityTier#SEMIREALISTIC}: 1 or 2;
     * 0 for none, and for no {@link Lighting#contactShadows} either.
     */
    public int occlusion;

    /**
     * Samples of each pixel (F3-158): 1, 2 or 4. More make smooth edges, on desktops alone. Read, as the three below, in
     * {@code setGraphicsLevel}.
     */
    public int samples;
    /** Smooths what samples do not reach, such as cut-out leaves, in the finished picture. */
    public boolean fxaa;
    /** Whether {@code ember.focus} is drawn where the game or an environment uses it. */
    public boolean depthOfField;
    /** Whether {@code ember.motion} is; off at first, as it makes some people feel sick. */
    public boolean motionBlur;

    /**
     * How large models count for their {@code DetailLevels} (F3-159), above 0: at 2 the simpler ones come at half the size
     * on the screen, at 0.5 at twice the size.
     */
    public float detail;
    /**
     * On {@link QualityTier#LOW_POLY}, which of the parts that {@code EngineConfig.features} asks for are drawn at this
     * level (F3-167). Take one out to turn it off, put it back to turn it on; read in {@code setGraphicsLevel}. At
     * first all of them, and at {@link GraphicsLevel#LOW} only those that cost least.
     */
    public final Set<RenderFeature> features = EnumSet.noneOf(RenderFeature.class);

    /** Whether the GPU is asked what walls hide (F3-159), which is then not drawn; on desktops alone. */
    public boolean occlusionQueries;

    private GraphicsSettings(GraphicsLevel level, boolean lowPoly) {
        this.level = level;
        this.lowPoly = lowPoly;
    }

    /** New settings with a level's values. */
    public static GraphicsSettings of(GraphicsLevel level) {
        return of(level, QualityTier.SEMIREALISTIC);
    }

    /** As {@link #of(GraphicsLevel)}, for a tier: on {@code LOW_POLY} edges are not smoothed at first (F3-158). */
    public static GraphicsSettings of(GraphicsLevel level, QualityTier tier) {
        GraphicsSettings s = new GraphicsSettings(Objects.requireNonNull(level, "level"),
                tier == QualityTier.LOW_POLY);
        s.reset();
        return s;
    }

    /** Restores the level's own values. */
    public void reset() {
        switch (level) {
            case LOW -> {
                renderScale = 0.6f;
                shadowMapSize = 1024;
                shadowDistance = 25f;
                cascades = 2;
                cascadeDistance = 60f;
                mostLights = 64;
                spotShadows = 2;
                pointShadows = 0;
                grassDensity = 0.35f;
                grassFadeEnd = 14f;
                grassKinds = 1;
                ragdolls = 3;
                areasDrawn = 3;
                particles = 1000;
                particleShare = 0.4f;
                particleRays = 32;
                litFog = 1;
                occlusion = 0;
                samples = 1;
            }
            case MEDIUM -> {
                renderScale = 0.75f;
                shadowMapSize = 2048;
                shadowDistance = 40f;
                cascades = 3;
                cascadeDistance = 100f;
                mostLights = 128;
                spotShadows = 4;
                pointShadows = 0;
                grassDensity = 0.5f;
                grassFadeEnd = 18f;
                grassKinds = 2;
                ragdolls = 3;
                areasDrawn = 5;
                particles = 2000;
                particleShare = 0.7f;
                particleRays = 64;
                litFog = 2;
                occlusion = 1;
                samples = 2;
            }
            case HIGH -> {
                renderScale = 1f;
                shadowMapSize = 2048;
                shadowDistance = 60f;
                cascades = 4;
                cascadeDistance = 150f;
                mostLights = 256;
                spotShadows = 8;
                pointShadows = 2;
                grassDensity = 1f;
                grassFadeEnd = 35f;
                grassKinds = Integer.MAX_VALUE;
                ragdolls = 6;
                areasDrawn = 9;
                particles = 20_000;
                particleShare = 1f;
                particleRays = 256;
                litFog = 3;
                occlusion = 2;
                samples = 4;
            }
        }
        instancedShadows = level == GraphicsLevel.HIGH;
        unitShadows = level != GraphicsLevel.LOW;
        smoothSeeThrough = level == GraphicsLevel.HIGH;
        environmentEffects = true;
        samples = lowPoly ? 1 : samples;
        fxaa = !lowPoly;
        depthOfField = true;
        motionBlur = false;
        detail = 1f;
        occlusionQueries = true;
        softParticles = level != GraphicsLevel.LOW;
        features.clear();
        if (level == GraphicsLevel.LOW) {
            features.add(RenderFeature.TONE_MAPPING);
            features.add(RenderFeature.COLOR_TABLE);
            features.add(RenderFeature.DARK_CORNERS);
        } else {
            features.addAll(EnumSet.allOf(RenderFeature.class));
        }
        if (lowPoly) {
            mostLights = 32;
            spotShadows = 1;
            pointShadows = 0;
            litFog = level == GraphicsLevel.HIGH ? 2 : 1;
        }
    }

    /**
     * Moves every value into its range and returns what was wrong, one sentence for each field, or null when nothing
     * was. The renderer calls it when the settings are applied.
     */
    public String clamp() {
        StringBuilder wrong = new StringBuilder();
        renderScale = within(wrong, "renderScale", renderScale, 0.25f, 1f, 1f);
        shadowMapSize = powerOfTwo(wrong, shadowMapSize);
        shadowDistance = within(wrong, "shadowDistance", shadowDistance, 1f, 1000f, 30f);
        cascades = Math.round(within(wrong, "cascades", cascades, 1f, 4f, 4f));
        cascadeDistance = within(wrong, "cascadeDistance", cascadeDistance, 1f, 1000f, 100f);
        mostLights = Math.round(within(wrong, "mostLights", mostLights, 0f, lowPoly ? 32f : 256f, lowPoly ? 32f : 128f));
        spotShadows = Math.round(within(wrong, "spotShadows", spotShadows, 0f, lowPoly ? 1f : 8f, lowPoly ? 1f : 4f));
        pointShadows = Math.round(within(wrong, "pointShadows", pointShadows, 0f, 2f, 0f));
        grassDensity = within(wrong, "grassDensity", grassDensity, 0f, 1f, 1f);
        grassFadeEnd = within(wrong, "grassFadeEnd", grassFadeEnd, 1f, 1000f, 20f);
        grassKinds = atLeast(wrong, "grassKinds", grassKinds, 1);
        ragdolls = atLeast(wrong, "ragdolls", ragdolls, 0);
        areasDrawn = atLeast(wrong, "areasDrawn", areasDrawn, 1);
        particles = atLeast(wrong, "particles", particles, 0);
        particleShare = within(wrong, "particleShare", particleShare, 0f, 1f, 1f);
        particleRays = atLeast(wrong, "particleRays", particleRays, 0);
        litFog = Math.round(within(wrong, "litFog", litFog, 0f, 3f, 3f));
        occlusion = Math.round(within(wrong, "occlusion", occlusion, 0f, 2f, 2f));
        int s = Math.round(within(wrong, "samples", samples, 1f, 4f, 1f));
        if (s == 3) {
            report(wrong, "samples", "1, 2 or 4", s, 2);
            s = 2;
        }
        samples = s;
        detail = within(wrong, "detail", detail, 0.1f, 10f, 1f);
        return wrong.length() == 0 ? null : wrong.toString();
    }

    private static float within(StringBuilder wrong, String field, float value, float min, float max, float ifNaN) {
        if (value >= min && value <= max) {
            return value;
        }
        float used = Float.isNaN(value) ? ifNaN : Math.max(min, Math.min(max, value));
        report(wrong, field, "from " + min + " to " + max, value, used);
        return used;
    }

    private static int atLeast(StringBuilder wrong, String field, int value, int min) {
        if (value < min) {
            report(wrong, field, min + " or more", value, min);
            return min;
        }
        return value;
    }

    private static int powerOfTwo(StringBuilder wrong, int value) {
        if (value >= SMALLEST_SHADOW_MAP && value <= LARGEST_SHADOW_MAP && Integer.bitCount(value) == 1) {
            return value;
        }
        int used = Integer.highestOneBit(Math.max(SMALLEST_SHADOW_MAP, Math.min(LARGEST_SHADOW_MAP, value)));
        report(wrong, "shadowMapSize", "a power of two from " + SMALLEST_SHADOW_MAP + " to " + LARGEST_SHADOW_MAP,
                value, used);
        return used;
    }

    private static void report(StringBuilder wrong, String field, String range, Object was, Object used) {
        wrong.append(wrong.length() == 0 ? "" : " ").append("GraphicsSettings.").append(field).append(" must be ")
                .append(range).append(", got ").append(was).append("; using ").append(used).append('.');
    }
}
