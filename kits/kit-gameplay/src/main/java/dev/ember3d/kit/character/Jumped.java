package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/** A character jumped (F3-065): for sound, dust and animation. */
@PublicApi
public record Jumped(int entity, Kind kind) {

    /** How it jumped. */
    public enum Kind {
        GROUND,
        /** A moment after it walked off an edge. */
        COYOTE,
        AIR,
        /** Off a wall, {@link WallMoves}. */
        WALL,
        /** Off a ledge it hung on, {@link LedgeGrab}. */
        LEDGE,
        /** {@link Jump#launch}. */
        LAUNCH
    }
}
