package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/**
 * What shooting does to the aim (F3-129), beside a {@link Weapon}: each shot sends a {@link Recoiled} with degrees for
 * the camera, and widens the spread, which gets smaller again by itself. {@link WeaponSystem} runs it.
 */
@PublicApi
public final class Recoil {

    /** Degrees up per shot. */
    public float up = 0.6f;
    /** Up to so many degrees to either side. */
    public float aside = 0.25f;
    /** Degrees that each shot adds to {@link Weapon#spread}. */
    public float spreadPerShot = 0.3f;
    /** That is added at most. */
    public float maxSpread = 4f;
    /** Degrees a second by which it gets smaller. */
    public float recovery = 8f;
    /** The share of all of it that is left when {@link #aimed}. */
    public float aimedShare = 0.5f;

    /** Set by the game while the player aims. */
    public boolean aimed;
    /** Written: degrees added to the weapon's spread now; a cross on the screen may show it. */
    public float spread;
}
