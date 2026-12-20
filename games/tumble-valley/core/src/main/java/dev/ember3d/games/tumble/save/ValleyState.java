package dev.ember3d.games.tumble.save;

import dev.ember3d.save.SaveData;
import java.util.Objects;

/**
 * One saved game (F3-093). The world: its seed, the versions of the generators that made it ({@code
 * SectorGenerator.VERSION}, {@code GroundRule.VERSION}) and the attempt of its sector, and the world flags (F3-040:
 * each area seen, visited or cleared, the props broken and the items taken in it, the arena opened, the weapons and
 * key found). The salvager: health, the arsenal, the inventory, the stats with the upgrades, the area last reached.
 * Moved props, live enemies and ragdolls are not saved: an area not cleared fills again.
 *
 * @param health the salvager's health; 0 or less resumes with full health
 * @param lastArea the area the salvager was last in, or -1
 */
public record ValleyState(long seed, int generator, int ground, int attempt, SaveData flags, int health,
        SaveData arsenal, SaveData inventory, SaveData stats, int lastArea, float playSeconds, boolean victory) {

    public ValleyState {
        Objects.requireNonNull(flags, "flags");
        Objects.requireNonNull(arsenal, "arsenal");
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(stats, "stats");
    }
}
