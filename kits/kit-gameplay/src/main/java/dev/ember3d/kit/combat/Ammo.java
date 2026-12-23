package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/**
 * Rounds for a {@link Weapon} on the same entity (F3-129): each shot takes one, an empty magazine does not fire, and
 * reloading takes its time. Without this component a weapon never runs dry. {@link WeaponSystem} does all of it and
 * sends {@link Reloading}, {@link Reloaded} and {@link MagazineEmpty}.
 */
@PublicApi
public final class Ammo {

    /** Rounds that fit in. */
    public int magazine = 30;
    /** Rounds in it now. */
    public int loaded = 30;
    /** Rounds beside it; below 0: as many as one wants. */
    public int reserve = 90;
    /** Seconds for the whole magazine, or with {@link #singly} for each round. */
    public float reloadSeconds = 1.8f;
    /** One round at a time, as into a shotgun; firing stops it. */
    public boolean singly;
    /** Reloads by itself when it is fired empty. */
    public boolean auto = true;

    /**
     * Set to reload, by the game or AI; the system clears it when it is done or there is nothing to do. Clearing it
     * before stops reloading.
     */
    public boolean reload;
    /** Written: seconds until the rounds are in; 0 while it is not reloading. */
    public float reloadLeft;

    boolean began;
    boolean toldEmpty;

    /** Whether there is room in the magazine and something to put in. */
    public boolean canReload() {
        return loaded < magazine && reserve != 0;
    }
}
