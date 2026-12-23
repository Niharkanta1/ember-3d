package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/**
 * Something the player should know (F3-149); the game has the words.
 *
 * @param entity whom or what it is about; {@link dev.ember3d.ecs.World#NONE} for all of them
 * @param x where to look
 */
@PublicApi
public record Notice(Kind kind, int entity, float x, float z) {

    /** What is wrong. */
    public enum Kind {
        /** Less food than all eat in half a day. */
        FOOD_LOW,
        /** This one has nothing to eat. */
        HUNGRY,
        /** This one sleeps on the ground, as all beds are taken. */
        NO_BED,
        /** This one has had nothing to do for a while. */
        NO_WORK,
        /** Goods wait here, and no store has room. */
        STORE_FULL,
        /** There is work here that nobody takes. */
        NO_WORKERS
    }
}
