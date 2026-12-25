package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * The parts of a dark mood that {@link QualityTier#LOW_POLY}, and so a phone, draws only for games that ask for them
 * (F3-167). Each is on its own: a game names those it wants in {@code EngineConfig.features}, and each
 * {@link GraphicsLevel} may leave some out or have them turned off while the game runs, with
 * {@link GraphicsSettings#features}. {@code renderer.has(...)} says which are drawn. One that is off costs nothing.
 *
 * <pre>{@code
 * config.features.add(RenderFeature.LIT_FOG);                        // in the launcher's configuration
 *
 * renderer.graphics().features.remove(RenderFeature.LIT_FOG);        // a settings menu turns it off
 * renderer.setGraphicsLevel(renderer.graphicsLevel());               // from the next frame on
 * }</pre>
 *
 * <p>{@link QualityTier#SEMIREALISTIC} has all of them, its own way, without being asked.
 */
@PublicApi
public enum RenderFeature {
    /** The curves of {@link ToneMap}, so that bright colours do not end flat. */
    TONE_MAPPING,
    /** The table of colours of {@link Exposure#table}. */
    COLOR_TABLE,
    /**
     * Lamps, sky and glow may be brighter than white, and {@link Exposure#automatic} works. Not every phone can draw
     * it; the others go without.
     */
    BRIGHT_TARGET,
    /** {@link LitFog}, by {@link GraphicsSettings#litFog} in one go or in steps; no {@link FogVolume}. */
    LIT_FOG,
    /** Up to 32 lamps in a view, each reaching everything, in place of the few that reach a model. */
    MANY_LIGHTS,
    /** One {@link SpotLight} with {@link SpotLight#castsShadows} casts a shadow. */
    LAMP_SHADOWS,
    /** Soft light and reflections from the sky ({@link SkyLight}), but on shaders that draw like a cartoon. */
    SKY_LIGHT,
    /** The dark corners that the importer baked into a model. */
    DARK_CORNERS
}
