package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Measures a {@link NavDemoRun} against F3-101's budgets on the phone: frames, the steps of the crowd and of the grid's
 * hunters, searches, tiles and garbage collections. Records into arrays made before the run, so it makes no garbage of
 * its own while it measures.
 */
final class NavBudgetMeter {

    static final Log LOG = Log.get("budget");

    static final float FRAME_MEDIAN_MS = 16.7f;
    static final float SLOW_FRAME_MS = 20f;
    static final float SLOW_SHARE = 0.01f;
    /** For 50 agents; half of it for 24 and fewer. */
    static final float CROWD_MS = 2f;
    /** What the walkers' own two systems may add for 24 of them (F3-100). */
    static final float WALKERS_MS = 0.3f;
    static final float QUERY_MEDIAN_MS = 1f;
    static final float QUERY_WORST_MS = 3f;
    static final float TILE_MS = 0.5f;
    static final float REBUILD_MS = 500f;
    static final float LOAD_MS = 100f;
    static final float GC_MS = 2f;

    private static final int MOST_FRAMES = 60 * 60 * 10;
    /** The first seconds do not count: shaders compile, and the loading's own frame ends. */
    private static final float SETTLE = 3f;
    /** Frames between two looks at the collector, which cost some garbage themselves on Android. */
    private static final int GC_EVERY = 30;

    /** One thing measured, in milliseconds. */
    static final class Times {
        private final FloatArray values;

        Times(int most) {
            values = new FloatArray(most);
        }

        void add(float millis) {
            if (values.size < values.items.length) {
                values.add(millis);
            }
        }

        int size() {
            return values.size;
        }

        float[] sorted() {
            float[] out = Arrays.copyOf(values.items, values.size);
            Arrays.sort(out);
            return out;
        }

        float at(float share) {
            float[] s = sorted();
            return s.length == 0 ? 0f : s[Math.min(s.length - 1, (int) (share * s.length))];
        }

        float worst() {
            return at(1f);
        }
    }

    /** No entity has it: the marker systems only have a beginning. */
    static final class Unmatched {
    }

    final Times frames = new Times(MOST_FRAMES);
    final Times crowd = new Times(MOST_FRAMES);
    final Times grid = new Times(MOST_FRAMES);
    final Times queries = new Times(4096);
    final Times tiles = new Times(4096);
    final Times rebuilds = new Times(1024);
    private final NavMeshDemo.Collector collector;
    private boolean measuring;
    private float seconds;
    private float left;
    private long crowdStart;
    private long gridStart;
    private int gapFrames;
    private float loadMillis = Float.NaN;
    private int sinceLook;
    private long gcCount;
    private long gcMillis;
    private long firstCount;
    private long firstMillis;
    private float worstPause;
    private long heapLow = Long.MAX_VALUE;
    private long heapLast = -1L;
    private double garbage;

    /** @param collector null where the platform does not tell */
    NavBudgetMeter(NavMeshDemo.Collector collector) {
        this.collector = collector;
    }

    /** Begins; the first seconds are left out. */
    void start() {
        left = SETTLE;
        measuring = false;
    }

    boolean measuring() {
        return measuring;
    }

    // ---- The steps, between two systems each: a world takes one system of a class, so there are four ---------------

    private abstract static class Marker extends EntitySystem {
        Marker(World world) {
            super(Phase.FIXED, world.family(Unmatched.class));
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    EntitySystem beforeCrowd(World world) {
        return new Marker(world) {
            @Override
            protected void begin() {
                crowdStart = System.nanoTime();
            }
        };
    }

    EntitySystem afterCrowd(World world) {
        return new Marker(world) {
            @Override
            protected void begin() {
                step(crowd, crowdStart);
            }
        };
    }

    EntitySystem beforeGrid(World world) {
        return new Marker(world) {
            @Override
            protected void begin() {
                gridStart = System.nanoTime();
            }
        };
    }

    EntitySystem afterGrid(World world) {
        return new Marker(world) {
            @Override
            protected void begin() {
                step(grid, gridStart);
            }
        };
    }

    private void step(Times to, long start) {
        if (measuring) {
            to.add((System.nanoTime() - start) / 1e6f);
        }
    }

    // ---- What the scenes tell --------------------------------------------------------------------------------------

    /** A search that began at {@code start} (nanoseconds) has ended. */
    void query(long start) {
        step(queries, start);
    }

    /** Taking in a tile, begun at {@code start}, has ended. */
    void tile(long start) {
        step(tiles, start);
    }

    /** A moved crate is in the mesh after so many milliseconds. */
    void rebuilt(float millis) {
        if (measuring) {
            rebuilds.add(millis);
        }
    }

    /** What making the level's mesh from its bytes took. */
    void loaded(float millis) {
        loadMillis = millis;
    }

    /** One frame; {@code complete} is false when a tile near the player is missing. */
    void frame(float delta, boolean complete) {
        if (!measuring) {
            left -= delta;
            if (left <= 0f) {
                measuring = true;
                look();
                firstCount = gcCount;
                firstMillis = gcMillis;
                worstPause = 0f;
                heapLast = -1L;
            }
            return;
        }
        seconds += delta;
        frames.add(delta * 1000f);
        gapFrames += complete ? 0 : 1;
        Runtime r = Runtime.getRuntime();
        long heap = r.totalMemory() - r.freeMemory();
        if (heapLast >= 0L && heap > heapLast) {
            garbage += heap - heapLast;
        }
        heapLast = heap;
        heapLow = Math.min(heapLow, heap);
        if (++sinceLook >= GC_EVERY) {
            look();
        }
    }

    private void look() {
        sinceLook = 0;
        if (collector == null) {
            return;
        }
        long count = collector.count();
        long millis = collector.millis();
        if (count > gcCount) {
            worstPause = Math.max(worstPause, (millis - gcMillis) / (float) (count - gcCount));
        }
        gcCount = count;
        gcMillis = millis;
    }

    // ---- The lines -------------------------------------------------------------------------------------------------

    /** A summary, details, and the budgets missed. {@code walkers} is whether the crowd's step has walkers in it. */
    List<String> report(NavDemoRun run, String outcome, int agents, boolean walkers) {
        look();
        float slow = 0f;
        for (float f : frames.sorted()) {
            slow += f > SLOW_FRAME_MS ? 1f : 0f;
        }
        float slowShare = frames.size() == 0 ? 0f : slow / frames.size();
        String title = run.title();
        List<String> lines = new ArrayList<>(3);
        lines.add(String.format(Locale.ROOT, "%s: frames %.1f / %.1f / %.1f ms, %.2f%% over 20 ms; crowd step %.2f / "
                        + "%.2f / %.2f ms (%d agents); searches %s; tiles %s; collections %s", title,
                frames.at(0.5f), frames.at(0.95f), frames.worst(), slowShare * 100f, crowd.at(0.5f), crowd.at(0.99f),
                crowd.worst(), agents, both(queries), both(tiles), collections()));
        lines.add(String.format(Locale.ROOT, "%s details: %s; %.0f s, %d frames, %d crowd steps; grid hunters' "
                        + "step %s; moved crate in the mesh after %s; mesh made in %s; frames with a tile missing %d; about "
                        + "%.1f MB of garbage a second, %.0f MB in use at least", title, outcome, seconds,
                frames.size(), crowd.size(), both(grid), both(rebuilds), Float.isNaN(loadMillis) ? "-"
                        : String.format(Locale.ROOT, "%.1f ms", loadMillis), gapFrames,
                garbage / 1048576.0 / Math.max(1f, seconds), heapLow / 1048576f));
        float most = CROWD_MS * Math.max(25, agents) / 50f + (walkers ? WALKERS_MS : 0f);
        List<String> missed = new ArrayList<>();
        miss(missed, frames.at(0.5f) > FRAME_MEDIAN_MS + 0.05f, "frame median");
        miss(missed, slowShare > SLOW_SHARE, "frames over 20 ms");
        miss(missed, crowd.at(0.5f) > most, "crowd step");
        miss(missed, queries.at(0.5f) > QUERY_MEDIAN_MS, "search median");
        miss(missed, queries.worst() > QUERY_WORST_MS, "worst search");
        miss(missed, tiles.at(0.5f) > TILE_MS, "tile taken in");
        miss(missed, rebuilds.worst() > REBUILD_MS, "moved crate");
        miss(missed, loadMillis > LOAD_MS, "mesh from bytes");
        miss(missed, gapFrames > 0, "tiles within 32 m");
        miss(missed, run.kind() == NavDemoRun.Kind.CROWD && worstPause > GC_MS, "garbage collection");
        lines.add(title + " budgets (the phone's): " + (missed.isEmpty() ? "all met"
                : "missed " + String.join(", ", missed)));
        return lines;
    }

    private String collections() {
        return collector == null ? "not told" : String.format(Locale.ROOT, "%d in %d ms, the longest %.1f ms",
                gcCount - firstCount, gcMillis - firstMillis, worstPause);
    }

    /** Median and worst. */
    private static String both(Times t) {
        return t.size() == 0 ? "-" : String.format(Locale.ROOT, "%.2f / %.2f ms (%d)", t.at(0.5f), t.worst(), t.size());
    }

    private static void miss(List<String> missed, boolean isMissed, String name) {
        if (isMissed) {
            missed.add(name);
        }
    }
}
