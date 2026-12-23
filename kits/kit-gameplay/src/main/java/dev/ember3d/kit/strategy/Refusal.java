package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** Why something cannot be built or made (F3-148); the game has the words for it. */
@PublicApi
public enum Refusal {
    /** It can. */
    NONE,
    /** Over the edge of the map. */
    OUTSIDE,
    /** Something stands there, or the ground is closed. */
    TAKEN,
    TOO_STEEP,
    NOT_EXPLORED,
    /** Too far from the team's other buildings. */
    TOO_FAR,
    /** Another building must be there first. */
    NEEDS_BUILDING,
    /** Too little of a resource. */
    TOO_EXPENSIVE,
    QUEUE_FULL,
    /** This building does not make it, or is not finished. */
    NOT_HERE
}
