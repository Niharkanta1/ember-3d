package dev.ember3d.demo.platformer.component;

/** A zone where the hero comes back to after a fall. The hero appears at the entity's position,
 * which is on the ground. */
public final class Checkpoint {

    /**
     * Its place along the level: a checkpoint before the one already reached changes nothing. 0, in a level without an
     * order, counts whenever the hero comes in.
     */
    public int order;
}
