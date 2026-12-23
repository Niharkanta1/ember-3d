package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/** How light of any strength becomes a colour of the screen (F3-153), at the end of the picture. */
@PublicApi
public enum ToneMap {
    /** Cut off at white. */
    NONE,
    /** Leaves colours as they are up to three quarters of white and brings brighter ones softly below it. */
    NEUTRAL,
    /** The curve of film: more contrast, darker shadows, bright colours go to white. */
    FILMIC
}
