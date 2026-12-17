package dev.ember3d.demo.platformer.component;

/** A zone where the hero comes back to after a fall. The hero appears at the entity's position,
 * which is on the ground. */
public final class Checkpoint {

    /** Its place along the level. A checkpoint before the one already reached changes nothing. */
    public int order;
}
