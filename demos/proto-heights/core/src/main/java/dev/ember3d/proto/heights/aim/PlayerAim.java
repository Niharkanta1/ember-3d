package dev.ember3d.proto.heights.aim;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.input.TwinStick;

/** Where the player aims this frame; written by {@link PlayerAimSystem}, read by the gun and the markers. */
public final class PlayerAim {

    /** The way to aim, switched by the player. */
    public AimMode mode = AimMode.LEVEL;

    // ---- written every frame ----
    /** The player that aims, or {@link World#NONE}. */
    public int shooter = World.NONE;
    /** Where shots start: the gun, beside the player at chest height. */
    public final Vector3 origin = new Vector3();
    /** Where shots fly, length 1; level in {@link AimMode#LEVEL}. */
    public final Vector3 direction = new Vector3(0f, 0f, 1f);
    /** The point aimed at, for the pointer's cross. */
    public final Vector3 point = new Vector3();
    /** The target the aim was drawn to (pointer, stick snap or aiming up and down), or {@link World#NONE}. */
    public int snapped = World.NONE;
    /** A stick is pushed or the pointer aims. */
    public boolean aiming;
    /** The fire action is held. */
    public boolean firing;
    /** The device the aim came from last. */
    public TwinStick.AimSource source = TwinStick.AimSource.NONE;
}
