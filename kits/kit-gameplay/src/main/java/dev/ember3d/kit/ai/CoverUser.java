package dev.ember3d.kit.ai;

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
    /** What cover it looks for. */
    public final CoverWish wish = new CoverWish();

    /** Written: the place it has; its {@code point} is -1 without one. */
    public final CoverSpot spot = new CoverSpot();
    /** Written: it is out to shoot. */
    public boolean peeking;
    /** Written: it is seen where it hides. */
    public boolean exposed;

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
