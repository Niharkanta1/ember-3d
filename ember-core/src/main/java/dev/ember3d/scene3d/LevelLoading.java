package dev.ember3d.scene3d;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A level being loaded over several frames (F3-094), from {@link LevelLoader#begin}: each {@link #step} makes entities
 * until its deadline, at least one, so that a level can be set into a world that is being played.
 *
 * <pre>{@code
 * LevelLoading loading = loader.begin(world, "map.camp", placement);
 * // every frame, until it returns true:
 * if (loading.step(System.nanoTime() + 1_000_000L, entities)) {
 *     Level level = loading.level();
 * }
 * }</pre>
 *
 * <p>The world goes on between the steps, so the order differs from {@link LevelLoader#load}'s: first what is neither a
 * prefab nor has {@code Component.field} values of its own (floors, walls, markers), then prefabs in the file's order,
 * then, in one last step whatever its deadline, everything with such values. Joints and movers, which name others of
 * their level, are among those and find a finished level. The finished level lists its entities in the file's order
 * all the same (F3-176). List a stack of loose props from the bottom up, and give a
 * loose prop that stands on a mover a value of its own, so it is not there before the mover.
 */
@PublicApi
public final class LevelLoading {

    /** Makes one node or object. */
    record Part(Order order, Runnable make) {
    }

    /** When a part is made. */
    enum Order {
        PLAIN,
        PREFAB,
        /** It has component values of its own: with the others like it, in the last step. */
        SET;

        static Order of(boolean prefab, boolean set) {
            return set ? SET : prefab ? PREFAB : PLAIN;
        }
    }

    /** Reads the file and lists its parts. */
    interface Reader {
        List<Part> read();
    }

    /** Ends the load: the level, or the problems thrown after the entities are destroyed. */
    interface End {
        /** @param order for each place in the file's order, the place in the order they were made in */
        Level finish(int[] order);

        /** Takes away what was made so far. */
        void cancel();
    }

    private final Reader reader;
    private final IntArray made;
    private final End end;
    private List<Part> parts;
    /** The parts in the file's order. */
    private List<Part> listed;
    /** By part, as in {@link #parts}: how many entities there were before it. */
    private int[] before;
    private int next;
    /** How many of the {@link #made} the caller has. */
    private int given;
    private Level level;
    private boolean failed;

    LevelLoading(Reader reader, IntArray made, End end) {
        this.reader = reader;
        this.made = made;
        this.end = end;
    }

    /**
     * Makes the next entities and adds them to {@code out}; the first step reads the file as well,
     * unless {@link LevelLoader#prepare} has read it. To give a load up,
     * call {@link #cancel}.
     *
     * @param deadline the {@link System#nanoTime()} after which nothing more is begun, except what the last step makes
     * @return whether the level is loaded
     * @throws LevelException as {@link LevelLoader#load} throws it, with every entity made so far destroyed
     * @throws IllegalStateException if the level is loaded already or has failed
     */
    public boolean step(long deadline, IntArray out) {
        Objects.requireNonNull(out, "out");
        if (level != null || failed) {
            throw new IllegalStateException(failed ? "This level could not be loaded" : "The level is loaded");
        }
        failed = true;   // until the step is through
        if (parts == null) {
            listed = reader.read();
            parts = inOrder(listed);
            before = new int[parts.size() + 1];
            if (System.nanoTime() - deadline >= 0L && !parts.isEmpty()) {
                failed = false;
                return false;
            }
        }
        while (next < parts.size()) {
            Part part = parts.get(next++);
            part.make().run();
            before[next] = made.size;
            boolean last = part.order() == Order.SET;
            if (!last && next < parts.size() && System.nanoTime() - deadline >= 0L) {
                give(out);
                failed = false;
                return false;
            }
        }
        give(out);
        Level loaded = end.finish(fileOrder());
        level = loaded;
        failed = false;
        return true;
    }

    /**
     * Gives the load up: destroys the entities made so far and releases what they needed. Nothing happens once the
     * level is loaded or has failed; unload it then.
     */
    public void cancel() {
        if (level == null && !failed) {
            failed = true;
            end.cancel();
        }
    }

    /** The loaded level, or null before the last step. */
    public Level level() {
        return level;
    }

    private void give(IntArray out) {
        while (given < made.size) {
            out.add(made.get(given++));
        }
    }

    private int[] fileOrder() {
        Map<Part, Integer> at = new IdentityHashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            at.put(parts.get(i), i);
        }
        int[] order = new int[made.size];
        int n = 0;
        for (Part part : listed) {
            int i = at.get(part);
            for (int k = before[i]; k < before[i + 1]; k++) {
                order[n++] = k;
            }
        }
        return order;
    }

    private static List<Part> inOrder(List<Part> read) {
        List<Part> out = new ArrayList<>(read.size());
        for (Order order : Order.values()) {
            for (Part part : read) {
                if (part.order() == order) {
                    out.add(part);
                }
            }
        }
        return out;
    }
}
