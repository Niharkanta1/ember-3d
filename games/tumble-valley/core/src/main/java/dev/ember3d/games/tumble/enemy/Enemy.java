package dev.ember3d.games.tumble.enemy;

import dev.ember3d.ecs.World;

/**
 * One of the valley's enemies (F3-092), of the kind named in its prefab ({@code "Enemy": {"kind": "lobber"}}); its
 * values come from {@code enemies/<kind>.json}. The other fields are its state in a fight.
 */
public final class Enemy {
    /** {@code scuttler}, {@code lobber} or {@code bruiser}. */
    public String kind = "";

    /** The area whose fight it belongs to, or -1. */
    public int area = -1;
    /** Seconds until it may bite, lob or charge again. */
    public float cooldown;
    /** Seconds it is still stunned. */
    public float stunLeft;
    /** The state to go back to after a stun. */
    public String afterStun = "";
    /** Where it is going: a Lobber's high place, a Bruiser's charge. */
    public float goalX;
    public float goalZ;
    /** The next point of its path to {@link #goalX}, {@link #goalZ}. */
    public int pathAt;
    /** Seconds until a Lobber looks for another high place. */
    public float repickLeft;
    /** The entity it last hit in a charge, so that one charge hits once. */
    public int hit = World.NONE;
    /** Its speed from the prefab, which a charge raises for a while. */
    public float baseSpeed = -1f;
}
