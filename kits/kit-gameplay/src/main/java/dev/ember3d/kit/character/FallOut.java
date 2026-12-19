package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * What happens to a {@link CharacterController} that falls out of the world or into a {@link Pit} (F3-084):
 * {@link FallOutSystem} costs it health and puts it back where it last stood safely, or removes it. Dropping to lower
 * ground costs nothing. From data: {@code "FallOut": { "killHeight": -8, "fallDamage": 10 }}.
 */
@PublicApi
public final class FallOut {

    /** It has fallen out when its feet are below this, in metres in the world; the game sets its area's. */
    public float killHeight = -8f;
    /** The health it costs, by the rules of {@code HealthSystem.damage}: none while it is invulnerable. */
    public int fallDamage = 10;
    /** Seconds before it is back. */
    public float returnDelay = 0.5f;
    /** Whether it comes back; false for enemies, which are removed without any damage events. */
    public boolean returns = true;

    // ---- state, written by FallOutSystem ----
    /** It has fallen out and is not back yet. */
    public boolean out;
    /** How often it has fallen out (camera and sound can notice a new one). */
    public int falls;
    /** Where it last stood safely, or where it started while {@link #hasSafe} is false. */
    public final Vector3 safe = new Vector3();
    public boolean hasSafe;

    boolean started;
    /** It was put back and has not stood since: a pit's list of who is in it may be older than that. */
    boolean justBack;
    float returnLeft;
    float safeLeft;
}
