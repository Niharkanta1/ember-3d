package dev.ember3d.games.tumble.save;

import dev.ember3d.core.Log;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.save.SlotState;
import java.util.Locale;
import java.util.Objects;

/**
 * The game's one save (F3-093) in a slot of the save store ({@code ember.save}, Android-safe). Writing takes a few
 * kilobytes. Reading checks the generators' versions: a save of another version throws {@link SaveVersionException}.
 * A damaged save is reported and set aside: the game moves on to another slot and leaves the damaged one as it was.
 *
 * <pre>{@code
 * ValleySave save = new ValleySave(context.saves());
 * if (save.check().status() == ValleySave.Status.OK) { ValleyState state = save.read(); ... }
 * save.write(state);
 * }</pre>
 */
public final class ValleySave {

    private static final Log LOG = Log.get("save");

    /** The save store's global key of the slot in use. */
    public static final String ACTIVE_SLOT = "valley.slot";
    /** The format of the game's data in the slot. */
    public static final int FORMAT = 1;
    static final String SCENE = "valley";

    private static final String FORMAT_KEY = "valley.format";
    private static final String SEED = "valley.seed";
    private static final String GENERATOR = "valley.generator";
    private static final String GROUND = "valley.ground";
    private static final String ATTEMPT = "valley.attempt";
    private static final String HEALTH = "player.health";
    private static final String LAST_AREA = "player.lastArea";
    private static final String VICTORY = "valley.victory";
    private static final String FLAGS = "flags";
    private static final String ARSENAL = "arsenal";
    private static final String INVENTORY = "inventory";
    private static final String STATS = "stats";

    /** What the slot holds. */
    public enum Status {
        EMPTY,
        OK,
        /** Made by another version of the generators: refused. */
        OLD_VERSION,
        /** The file cannot be read, or its data is incomplete. */
        DAMAGED,
        /** Written by a newer game. */
        TOO_NEW
    }

    /** The slot's status, a line for the title, and the play time and summary of a good save. */
    public record Check(Status status, String message, String summary, float playSeconds) {

        public boolean canContinue() {
            return status == Status.OK;
        }
    }

    private final SaveStore store;
    private final int generator;
    private final int ground;

    /** A save of this build's generators. */
    public ValleySave(SaveStore store, int generator, int ground) {
        this.store = Objects.requireNonNull(store, "store");
        this.generator = generator;
        this.ground = ground;
    }

    /** The slot in use. */
    public int slot() {
        int s = store.global().getInt(ACTIVE_SLOT, 0);
        return s >= 0 && s < store.slotCount() ? s : 0;
    }

    /** Looks at the slot without throwing. */
    public Check check() {
        LoadResult r = store.load(slot());
        float play = r.info() != null ? r.info().playTimeSeconds() : 0f;
        String summary = r.info() != null && r.info().summary() != null ? r.info().summary() : "";
        if (r.state() == SlotState.EMPTY) {
            return new Check(Status.EMPTY, null, "", 0f);
        }
        if (r.state() == SlotState.TOO_NEW) {
            return new Check(Status.TOO_NEW, "This save was made by a newer version of the game.", summary, play);
        }
        if (!r.ok() || r.data() == null) {
            String problem = r.info() != null ? r.info().problem() : "no data";
            LOG.warn("The save in slot " + slot() + " is damaged: " + problem);
            return new Check(Status.DAMAGED, "The save could not be read. It is kept aside; a new game starts in "
                    + "another slot.", "", 0f);
        }
        try {
            decode(r.data(), play);
        } catch (SaveVersionException e) {
            return new Check(Status.OLD_VERSION, e.getMessage(), summary, play);
        } catch (IllegalStateException e) {
            LOG.warn("The save in slot " + slot() + " is damaged: " + e.getMessage());
            return new Check(Status.DAMAGED, "The save could not be read. It is kept aside; a new game starts in "
                    + "another slot.", "", 0f);
        }
        return new Check(Status.OK, null, summary, play);
    }

    /**
     * Reads the save.
     *
     * @throws SaveVersionException for a save of other generators
     * @throws IllegalStateException when the slot is empty or damaged
     */
    public ValleyState read() throws SaveVersionException {
        LoadResult r = store.load(slot());
        if (!r.ok() || r.data() == null) {
            throw new IllegalStateException("No save to read in slot " + slot() + " (" + r.state() + ")");
        }
        return decode(r.data(), r.info() != null ? r.info().playTimeSeconds() : 0f);
    }

    /**
     * Writes the game. Returns its size in bytes, or -1 if writing failed (logged by the store).
     */
    public int write(ValleyState state) {
        SaveData data = encode(state);
        String summary = String.format(Locale.ROOT, "Valley %d%s", state.seed(),
                state.victory() ? ", the Foreman beaten" : "");
        SaveResult r = store.save(slot(), new SlotMeta(SCENE, state.playSeconds(), summary), data);
        return r.ok() ? data.toJson().length() : -1;
    }

    /** The data {@link #write} gives the store (F3-094 times it without a store). */
    public static SaveData encode(ValleyState state) {
        SaveData data = new SaveData();
        data.set(FORMAT_KEY, FORMAT);
        data.set(SEED, Long.toString(state.seed()));
        data.set(GENERATOR, state.generator());
        data.set(GROUND, state.ground());
        data.set(ATTEMPT, state.attempt());
        data.set(HEALTH, state.health());
        data.set(LAST_AREA, state.lastArea());
        data.set(VICTORY, state.victory());
        data.set(FLAGS, state.flags());
        data.set(ARSENAL, state.arsenal());
        data.set(INVENTORY, state.inventory());
        data.set(STATS, state.stats());
        return data;
    }

    /**
     * Reads {@link #encode}'s data back, as {@link #read} does.
     *
     * @throws SaveVersionException for a save of other generators
     * @throws IllegalStateException when the data is not a valley's
     */
    public ValleyState decode(SaveData data) throws SaveVersionException {
        return decode(data, 0f);
    }

    /**
     * Leaves a damaged or refused save where it is and moves the game to the next slot, emptying that one: the next
     * {@link #write} starts there.
     */
    public void setAside() {
        int next = (slot() + 1) % store.slotCount();
        if (next != slot()) {
            store.delete(next);
            store.global().set(ACTIVE_SLOT, next);
            store.flush();
            LOG.info("The save is set aside; the game goes on in slot " + next);
        }
    }

    /** Deletes the save in use (a new game over a good one). */
    public void clear() {
        store.delete(slot());
    }

    private ValleyState decode(SaveData data, float play) throws SaveVersionException {
        if (data.getInt(FORMAT_KEY, -1) != FORMAT || !data.has(SEED) || !data.has(FLAGS)) {
            throw new IllegalStateException("the save's valley data is missing or of format "
                    + data.getInt(FORMAT_KEY, -1));
        }
        int g = data.getInt(GENERATOR, -1);
        int r = data.getInt(GROUND, -1);
        if (g != generator || r != ground) {
            throw new SaveVersionException(String.format(Locale.ROOT, "This save is from another version of the "
                    + "valley (generator %d, ground %d; this game has %d and %d) and cannot be continued.", g, r,
                    generator, ground));
        }
        long seed;
        try {
            seed = Long.parseLong(data.getString(SEED, ""));
        } catch (NumberFormatException e) {
            throw new IllegalStateException("the save's seed is \"" + data.getString(SEED, "") + "\"");
        }
        return new ValleyState(seed, g, r, data.getInt(ATTEMPT, 0), data.child(FLAGS), data.getInt(HEALTH, 0),
                data.child(ARSENAL), data.child(INVENTORY), data.child(STATS), data.getInt(LAST_AREA, -1), play,
                data.getBool(VICTORY, false));
    }
}
