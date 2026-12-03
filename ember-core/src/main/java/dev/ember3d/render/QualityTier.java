package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * The visual quality tier of a game (ADR3-004), set once in {@code EngineConfig.qualityTier}. Phase 0 only records it;
 * the launchers pick the GL version from it (I3-050) and Phase 1 picks shaders and effects.
 */
@PublicApi
public enum QualityTier {
    /** Stylised low-poly and cartoon games; runs on OpenGL ES 3.0 phones. */
    LOW_POLY,
    /** Semirealistic games (Phase 10); desktop GL 3.3 core profile. */
    SEMIREALISTIC
}
