package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * A wheel (F3-138), on a child of an entity with a {@link Vehicle}. The child's {@code Transform} is the middle of the
 * wheel when the car stands; {@code VehicleSystem} moves it up and down, steers and rolls it from there. The model's
 * axle is along X.
 */
@PublicApi
public final class Wheel {

    public float radius = 0.35f;
    /** Metres that it can go up from where it stands. */
    public float travel = 0.2f;
    /** How stiff the spring is: swings a second. 1.5 is soft, 3 hard. */
    public float spring = 2.2f;
    /** How soon the swinging ends: 0 never, 1 at once. */
    public float damping = 0.55f;
    /** 1 holds as much as the wheel is pressed to the ground; games like more. */
    public float grip = 1.8f;
    /** It turns with the steering. */
    public boolean steers;
    /** The engine turns it. */
    public boolean drives = true;
    /** The hand brake holds it. */
    public boolean handBrake;

    /** Written: it touches something. */
    public boolean grounded;
    /** Written: newtons that press it to the ground. */
    public float load;
    /** Written: 0 rolls, 1 slides. */
    public float slip;
    /** Written: where it touches, and how the ground lies there; as they were when it last did. */
    public final Vector3 contact = new Vector3();
    public final Vector3 normal = new Vector3(0f, 1f, 0f);
    /** Written: what it stands on, or {@code World.NONE}. */
    public int ground = World.NONE;
    /** Written: metres above ({@code > 0}) or below where it stands at rest. */
    public float lifted;

    /** Written by the system: the place at rest, once it is known. */
    public final Vector3 rest = new Vector3();
    public boolean known;
    /** Written by the system: degrees that it has rolled. */
    public float rolled;
}
