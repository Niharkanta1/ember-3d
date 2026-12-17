package dev.ember3d.demo.platformer.component;

/** A zone that hurts the hero: spikes, the bottom of a pit, or water. */
public final class Hazard {

    /** Hearts it costs. */
    public int damage = 1;

    /** Brings the hero back to where it last stood on firm ground, not to the checkpoint: a brook and its bank. */
    public boolean returnsToBank;
}
