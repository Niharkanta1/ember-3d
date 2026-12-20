package dev.ember3d.games.tumble.item;

/**
 * Temporary armour from a shield cell (F3-093): while {@link #secondsLeft} lasts, damage is multiplied by
 * {@link #armour}, a whole number as health's multiplier is (0: none gets through). {@link ShieldSystem} keeps the health's multiplier and takes the shield off at the end.
 */
public final class Shield {
    public float secondsLeft;
    /** The multiplier of damage while it lasts. */
    public int armour;
}
