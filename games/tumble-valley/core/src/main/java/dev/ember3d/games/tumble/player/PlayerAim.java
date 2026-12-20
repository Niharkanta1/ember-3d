package dev.ember3d.games.tumble.player;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.input.TwinStick;

/** Where the player aims this frame; written by {@link PlayerAimSystem}, read by the camera, the cross and the HUD. */
public final class PlayerAim {

    /** The player that aims, or {@link World#NONE}. */
    public int shooter = World.NONE;
    /** Where shots start: the gun, at the shoulder over the player's feet. */
    public final Vector3 gun = new Vector3();
    /** The point aimed at. */
    public final Vector3 point = new Vector3();
    /** The way of aiming on the ground, length 1 or zero, for the camera's look-ahead. */
    public float wayX;
    public float wayZ;
    /** The target the aim went to, or {@link World#NONE}. */
    public int target = World.NONE;
    /** A stick is pushed or the pointer aims. */
    public boolean aiming;
    /** The fire action is held. */
    public boolean firing;
    /** The device the aim came from last. */
    public TwinStick.AimSource source = TwinStick.AimSource.NONE;
}
