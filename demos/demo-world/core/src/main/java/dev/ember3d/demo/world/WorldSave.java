package dev.ember3d.demo.world;

import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.save.WorldFlags;
import java.util.Locale;

/**
 * demo-world's one save slot (F3-043): the world flags (F3-040: seed, generator version, rooms, exits, keys) and the
 * sector the player was last in, where Continue and a death put them back in the safe room.
 */
final class WorldSave {

    static final int SLOT = 0;
    static final String SECTOR_X = "demo.sx";
    static final String SECTOR_Z = "demo.sz";
    static final String VISITED = "demo.visited";

    /** What the title shows about a slot. */
    record Slot(SaveData data, String summary) {
    }

    private WorldSave() {
    }

    /** The slot, if there is one that loads. */
    static Slot read(SaveStore saves) {
        LoadResult r = saves.load(SLOT);
        if (!r.ok() || r.data() == null) {
            return null;
        }
        String summary = r.info() != null && r.info().summary() != null ? r.info().summary() : "";
        return new Slot(r.data(), summary);
    }

    /**
     * Captures removed props (F3-040) and writes the slot. Returns the size of the saved data in bytes (its JSON), or
     * -1 if writing failed.
     */
    static int write(SaveStore saves, WorldState state, WorldFlags flags, int sx, int sz, int visited,
            float playSeconds) {
        SaveData data = data(state, flags, sx, sz, visited);
        SaveResult r = saves.save(SLOT, meta(state, visited, playSeconds), data);
        return r.ok() ? data.toJson().length() : -1;
    }

    /** As {@link #write}, over the next frames (F3-176): for saving while playing. The log tells a failure. */
    static void writeLater(SaveStore saves, WorldState state, WorldFlags flags, int sx, int sz, int visited,
            float playSeconds) {
        saves.saveLater(SLOT, meta(state, visited, playSeconds), data(state, flags, sx, sz, visited), null);
    }

    private static SaveData data(WorldState state, WorldFlags flags, int sx, int sz, int visited) {
        state.capture();
        SaveData data = new SaveData();
        flags.save(data);
        data.set(SECTOR_X, sx);
        data.set(SECTOR_Z, sz);
        data.set(VISITED, visited);
        return data;
    }

    private static SlotMeta meta(WorldState state, int visited, float playSeconds) {
        String summary = String.format(Locale.ROOT, "Seed %d, %d rooms visited", state.seed(), visited);
        return new SlotMeta("world", playSeconds, summary);
    }
}
