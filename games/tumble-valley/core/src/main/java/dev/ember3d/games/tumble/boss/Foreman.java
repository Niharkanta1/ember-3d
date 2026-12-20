package dev.ember3d.games.tumble.boss;

/** The Foreman's state in its fight (F3-092); its values are in {@code boss/foreman.json}. */
public final class Foreman {
    /** 0: barrels, its armour shut; 1: stomps, from the armour's opening; 2: rage, at low health. */
    public int phase;
    /** Explosions near it while its armour was shut. */
    public int blasts;
    /** Seconds until the next barrel, stomp, call or throw. */
    public float barrelLeft;
    public float stompLeft;
    public float callLeft;
    public float throwLeft;
    /** Seconds it is still stunned (by a barrel in its rage). */
    public float stunLeft;
    /** The rack the next barrel comes from. */
    public int rack;
}
