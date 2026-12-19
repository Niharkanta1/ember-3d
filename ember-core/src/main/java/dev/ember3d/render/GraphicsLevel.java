package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * How much the game draws (F3-083): the choice a player makes in a settings menu, set with
 * {@code renderer.setGraphicsLevel}. {@link GraphicsSettings} holds what each level means. It is not the
 * {@link QualityTier}, which is the game's art style.
 *
 * <p>Phones and tablets start at {@link #MEDIUM} and desktops at {@link #HIGH}, unless
 * {@code EngineConfig.graphicsLevel} names one.
 */
@PublicApi
public enum GraphicsLevel {
    /** For slow phones: a smaller picture, little grass and short shadows. */
    LOW,
    /** The default of phones and tablets. */
    MEDIUM,
    /** The default of desktops: everything. */
    HIGH
}
