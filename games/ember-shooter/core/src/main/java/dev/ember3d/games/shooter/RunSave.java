package dev.ember3d.games.shooter;

import dev.ember3d.core.Log;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.save.SlotState;
import dev.ember3d.save.WorldFlags;
import java.util.Locale;

/**
 * A run's save slot (F3-044): the world flags (F3-040: seed, generator version, rooms, exits, keys) and the sector the
 * player was last in, where Continue and a death put them back in the safe room. Slots are numbered 1 to
 * {@link ShooterGame#SLOTS}; the save store's index is one less, here only.
 */
final class RunSave {

    private static final Log LOG = Log.get("shooter");

    static final String SECTOR_X = "run.sx";
    static final String SECTOR_Z = "run.sz";
    static final String VISITED = "run.visited";
    /** The player's stat modifiers (F3-045): upgrades and buffs. */
    static final String STATS = "run.stats";
    /** The player's inventory (F3-046): scrap. */
    static final String INVENTORY = "run.inventory";
    /** The held weapon's ID (F3-048). */
    static final String WEAPON = "run.weapon";
    /** Upgrades bought at workbenches (F3-048): the next price. */
    static final String PURCHASES = "run.purchases";

    /** The player's health (F3-050); left out while dead, which resumes at full health. */
    static final String HEALTH = "run.health";
    /** The {@link RunTotals} (F3-050). */
    static final String TOTALS = "run.totals";

    /**
     * What the player carries between sessions (F3-045, F3-046, F3-048, F3-050); null parts and a health below 1 are not
     * written. {@code wardenDefeated} is only for the slot's summary.
     */
    record Carry(Stats stats, Inventory inventory, String weapon, int purchases, int health, RunTotals totals,
            boolean wardenDefeated) {
    }

    /**
     * What the title shows about a slot: its state, the saved data when it loads ({@link SlotState#OK}), the summary
     * ("Seed 48211, 9 rooms") and the play time.
     */
    record Slot(int index, SlotState state, SaveData data, String summary, float playSeconds) {

        boolean filled() {
            return state == SlotState.OK;
        }

        /** "Seed 48211, 9 rooms, 6 min" for a filled slot. */
        String describe() {
            int minutes = Math.round(playSeconds / 60f);
            return summary + ", " + (minutes < 1 ? "under 1 min" : minutes + " min");
        }
    }

    private RunSave() {
    }

    /** The slot's state and, when it loads, its data. A damaged or too new slot is logged with its cause. */
    static Slot read(SaveStore saves, int slot) {
        LoadResult r = saves.load(index(slot));
        if (r.ok() && r.data() != null) {
            String summary = r.info() != null && r.info().summary() != null ? r.info().summary() : "";
            float play = r.info() != null ? r.info().playTimeSeconds() : 0f;
            return new Slot(slot, SlotState.OK, r.data(), summary, play);
        }
        SlotState state = r.state() == SlotState.OK ? SlotState.DAMAGED : r.state();
        if (state != SlotState.EMPTY) {
            LOG.warn("Slot " + slot + " cannot be loaded (" + state + "): "
                    + (r.info() != null ? r.info().problem() : "no data"));
        }
        return new Slot(slot, state, null, "", 0f);
    }

    /**
     * Captures removed props (F3-040) and writes the slot. Returns the size of the saved data in bytes (its JSON), or
     * -1 if writing failed.
     */
    static int write(SaveStore saves, int slot, WorldState state, WorldFlags flags, int sx, int sz, int visited,
            float playSeconds, Carry carry) {
        SaveData data = data(state, flags, sx, sz, visited, carry);
        SaveResult r = saves.save(index(slot), meta(state, visited, playSeconds, carry), data);
        return r.ok() ? data.toJson().length() : -1;
    }

    /** As {@link #write}, over the next frames (F3-176): for saving while playing. The log tells a failure. */
    static void writeLater(SaveStore saves, int slot, WorldState state, WorldFlags flags, int sx, int sz, int visited,
            float playSeconds, Carry carry) {
        saves.saveLater(index(slot), meta(state, visited, playSeconds, carry),
                data(state, flags, sx, sz, visited, carry), null);
    }

    private static SaveData data(WorldState state, WorldFlags flags, int sx, int sz, int visited, Carry carry) {
        state.capture();
        SaveData data = new SaveData();
        flags.save(data);
        data.set(SECTOR_X, sx);
        data.set(SECTOR_Z, sz);
        data.set(VISITED, visited);
        if (carry != null) {
            if (carry.stats() != null) {
                carry.stats().save(data.child(STATS));
            }
            if (carry.inventory() != null) {
                carry.inventory().save(data.child(INVENTORY));
            }
            if (carry.weapon() != null) {
                data.set(WEAPON, carry.weapon());
            }
            data.set(PURCHASES, carry.purchases());
            if (carry.health() > 0) {
                data.set(HEALTH, carry.health());
            }
            if (carry.totals() != null) {
                carry.totals().save(data.child(TOTALS));
            }
        }
        return data;
    }

    private static SlotMeta meta(WorldState state, int visited, float playSeconds, Carry carry) {
        String summary = String.format(Locale.ROOT, "Seed %d, %d %s", state.seed(), visited,
                visited == 1 ? "room" : "rooms") + (carry != null && carry.wardenDefeated() ? ", Warden defeated" : "");
        return new SlotMeta("run", playSeconds, summary);
    }

    /** Deletes the slot (and its backup). */
    static boolean delete(SaveStore saves, int slot) {
        return saves.delete(index(slot));
    }

    private static int index(int slot) {
        if (slot < 1 || slot > ShooterGame.SLOTS) {
            throw new IllegalArgumentException("slot must be 1 to " + ShooterGame.SLOTS + " (was " + slot + ")");
        }
        return slot - 1;
    }
}
