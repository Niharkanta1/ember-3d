package dev.ember3d.demo.platformer.component;

/** A board to balance on, along its Z axis: walking roughly along it is eased towards it. */
public final class NarrowBoard {

    /** How much of the difference between the player's way and the board's is taken away, from 0 to 1. */
    public float easing = 0.7f;
}
