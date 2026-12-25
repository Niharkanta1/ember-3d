package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/** Fights from cover (F3-130): {@link Brains#takeCover} and {@link Brains#peekAndShoot} use it. Seconds and metres. */
@PublicApi
public final class CoverUser {

    /** How long it hides between two times of shooting. */
    public float hideSeconds = 1.4f;
    /** How long it comes out to shoot. */
    public float peekSeconds = 1.6f;
    /** How long it takes to leave a place where it is seen. */
    public float reactSeconds = 0.5f;
    /** It changes its place after having shot so many times from it; 0 stays. */
    public int peeks = 3;
    /** Aims this high above the target's feet. */
    public float aimHeight = 1.1f;
    /**
     * Coming out without seeing the enemy, it fires at where it was last, if it has seen it within so many seconds
     * (F3-162); 0 never does.
     */
    public float suppressSeconds;
    /** After so many seconds without seeing an enemy that it knows of, it asks to throw a grenade; 0 never does. */
    public float grenadeAfter;
    /** How many it has. */
    public int grenades;
    /** What cover it looks for. */
    public final CoverWish wish = new CoverWish();

    /** Written: the place it has; its {@code point} is -1 without one. */
    public final CoverSpot spot = new CoverSpot();
    /** Written: it is out to shoot. */
    public boolean peeking;
    /** Written: it is seen where it hides. */
    public boolean exposed;

    /** Written: it wants to throw a grenade at {@link #throwAt}; the game throws it and sets this back. */
    public boolean wantsThrow;
    public final Vector3 throwAt = new Vector3();

    float throwWait;
    float time;
    float nextLook;
    float seen;
    int shotFrom;
    boolean walks;
    /** It saw the enemy while it was out. */
    boolean sees;
    float arrival;
    int tries;
}
