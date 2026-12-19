package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/** Settings of one scene's {@link Physics}, read when it is made (F3-060). */
@PublicApi
public final class PhysicsConfig {

    /** Metres per second squared. Later changes go through {@link Physics#setGravity}. */
    public final Vector3 gravity = new Vector3(0f, -9.81f, 0f);
    /** The most bodies of all types. */
    public int maxBodies = 8192;
    /**
     * The most dynamic and kinematic bodies. It sets the memory for contacts, about 19 kB for each. Bodies beyond the
     * limit are refused, as too many contacts would end the program.
     */
    public int maxMovingBodies = 512;
    /** World Y in metres; a dynamic body below it is stopped and put to sleep. */
    public float fallLimit = -100f;
    /**
     * Ragdolls at once (F3-089); a new one beyond it ends the oldest. Set it from the graphics level: 3 on phones, 6 on
     * desktops.
     */
    public int maxRagdolls = 3;
}
