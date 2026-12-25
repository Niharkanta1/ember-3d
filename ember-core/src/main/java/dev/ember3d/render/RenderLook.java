package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/** How a {@link RenderView} draws the world's models (F3-123). For tools and debugging; a game uses {@link #LIT}. */
@PublicApi
public enum RenderLook {
    /** With the world's lights and shadows. */
    LIT,
    /** The materials' own colours, as bright from every side. */
    UNLIT,
    /** The edges of the triangles only. Desktop dev runs; elsewhere it is drawn as {@link #LIT}. */
    WIRE,
    /** With the world's lights, and each map of the sun's shadow in a colour (F3-155); LIT on {@code LOW_POLY}. */
    CASCADES,
    /** Only how much light from around reaches each place (F3-157); LIT on {@code LOW_POLY}. */
    OCCLUSION
}
