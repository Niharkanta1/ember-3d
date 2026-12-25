package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * Holds an entity, usually a weapon, before the main camera (F3-128): at the {@link #hip} or, {@link #aimed}, at the
 * {@link #sight}, behind the turns of the view, with the walk, and kicked by shots. {@link ViewModelSystem} moves it.
 *
 * <p>Put its {@code Model}s and those of its children into the layer given to {@code Renderer.setNearLayer}, or it goes
 * through walls. Offsets are in metres from the eyes: x to the right, y up, z ahead; the model's front is +Z.
 */
@PublicApi
public final class ViewModel {

    public final Vector3 hip = new Vector3(0.22f, -0.2f, 0.45f);
    public final Vector3 sight = new Vector3(0f, -0.12f, 0.35f);
    /** Where shots leave it, in the model's own space: x to its left, y up, z to its front. */
    public final Vector3 muzzle = new Vector3(0f, 0.05f, 0.5f);
    /** From 0, at the hip, to 1, at the sight; by the game, which also eases it. */
    public float aimed;
    /** From 0 to 1, out of the picture: changing weapons, reloading; by the game. */
    public float lowered;
    /** How far down {@link #lowered} 1 is, in metres. */
    public float lowerBy = 0.45f;
    /** How slowly it comes after the view: 1 is a tenth of a second behind it, 2 twice as much (F3-163). */
    public float weight = 1f;
    /** How much it stays behind when the view turns; 1 is up to 3 cm. Less when aimed. */
    public float sway = 1f;
    /** It turns by so many degrees for each that it is behind, and rolls by so many. */
    public float swayTurn;
    public float swayRoll;
    /** How far it goes down after a {@link #land} at 1 m/s, in metres; 6 cm at most. */
    public float dip = 0.008f;
    /**
     * Its length before the eyes, in metres: nearer to a wall it is pulled back by what is missing and turned up, with a
     * probe in the {@link ViewModelSystem}. 0 does nothing.
     */
    public float length;
    /** Whose body is no wall for that; may be null. */
    public EntityRef holder;
    /** Degrees that it is turned up when a wall takes half its length. */
    public float wallTurn = 25f;
    /** How much it moves with the walk; 1 is about 1 cm. Less when aimed. */
    public float bob = 1f;
    /** How far a shot pushes it back, in metres. */
    public float kick = 0.06f;
    /** How far a shot turns it up, in degrees. */
    public float kickTurn = 4f;
    /** Whether the holder stands on ground: only then it bobs. By the game. */
    public boolean walking = true;

    // Runtime state of the system (not data).
    int kicks;
    boolean started;
    float lastYaw;
    float lastPitch;
    final Vector3 lastEye = new Vector3();
    /** How far behind it is, in degrees of the view. */
    float swayX;
    float swayY;
    /** How fast it turns, in degrees a second. */
    float turnX;
    float turnY;
    /** How far down, in metres, and its speed. */
    float down;
    float downSpeed;
    /** The share of its length that a wall takes. */
    float pushed;
    float pushedSpeed;
    /** Metres walked, and how much of the bob there is now. */
    float walked;
    float strides;
    /** 0 to about 1, and its speed. */
    float back;
    float backSpeed;

    /** The holder came down with so many m/s. */
    public void land(float speed) {
        downSpeed += Math.max(0f, speed) * dip * ViewModelSystem.DIP * 2.7f;
    }

    /** A shot: pushes it back and up in the next frame. */
    public void kick() {
        kicks++;
    }
}
