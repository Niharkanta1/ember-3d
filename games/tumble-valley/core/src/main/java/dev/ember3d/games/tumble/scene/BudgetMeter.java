package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.ObjectFloatMap;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GraphicsLevel;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Measures a {@link DevRun} against F3-094's budgets at {@code MEDIUM} on the phone: each counted frame's time (from
 * the backend, not the game's clock), each physics step (between two marker systems around the physics step), the
 * moving bodies, ragdolls and enemies at once, render calls and culled objects, the worst step of each kind of area
 * making, memory at the start and the end, and a save and its loading. The time between two frames varies with the
 * display, so it also counts the 60 Hz frames missed and takes each frame's own work, and keeps what the
 * {@link SlowFrames slowest frames} were made of. {@link #report} logs the spec's summary line, the details and the
 * slowest frames under {@code budget}. Records into arrays made up front: nothing is allocated while measuring.
 */
final class BudgetMeter {

    static final Log LOG = Log.get("budget");

    // F3-094's budgets at MEDIUM on the phone
    static final float FRAME_MEDIAN_MS = 16.7f;
    static final float SLOW_FRAME_MS = 20f;
    static final float SLOW_SHARE = 0.01f;
    static final float WORST_FRAME_MS = 50f;
    static final float PHYSICS_MEDIAN_MS = 3.5f;
    static final float AREA_STEP_MS = 2.5f;
    static final int MOVING_BODIES = 150;
    static final int RAGDOLLS = 3;
    static final int ENEMIES = 24;
    static final int RENDER_CALLS = 250;
    static final float MEMORY_GROWTH_MB = 5f;
    static final float SAVE_MS = 5f;
    static final float LOAD_MS = 50f;

    /** Frames kept: a quarter of an hour at 60 fps, enough for the 10-minute soak. */
    private static final int MOST_FRAMES = 60 * 60 * 15;
    private static final float MB = 1024f * 1024f;
    private static final float FRAMES_PER_SECOND = 60f;

    private final FloatArray frames = new FloatArray(MOST_FRAMES);
    private final FloatArray steps = new FloatArray(MOST_FRAMES * 2);
    private final FloatArray work = new FloatArray(MOST_FRAMES);
    private final SlowFrames slowest = new SlowFrames();
    /** The work of the frame before the current one, milliseconds. */
    private final Work lastWork;
    private final BeforeFrame beforeFrame;
    private final BeforeDrawing beforeDrawing;
    private final BeforePhysics beforePhysics;
    private final AfterPhysics afterPhysics;
    private long stepStart;
    private long frameStart;
    private int missed;
    private float seconds;
    private boolean measuring;
    /** The first measured frame's time is the loading's before it (675 ms in the boss run on desktop), not a frame's. */
    private boolean afterLoading;
    private int movingMost;
    private int ragdollsMost;
    private int enemiesMost;
    private int callsMost;
    private int culledMost;
    private float heapStart;
    private float nativeStart;
    private float residentStart;
    private float saveMs = Float.NaN;
    private float loadMs = Float.NaN;
    private int saveBytes;

    /** Gives the work of the frame before the current one, in milliseconds. */
    @FunctionalInterface
    interface Work {
        float millis();
    }

    /** @param lastWork {@code EngineContext::lastFrameWorkMillis} */
    BudgetMeter(World world, Work lastWork) {
        this.lastWork = lastWork;
        beforeFrame = new BeforeFrame(world);
        beforeDrawing = new BeforeDrawing(world);
        beforePhysics = new BeforePhysics(world);
        afterPhysics = new AfterPhysics(world);
    }

    /** Notes when a frame begins. */
    EntitySystem beforeFrame() {
        return beforeFrame;
    }

    /** Notes when a frame's game logic is done and its drawing begins; add it after every other system. */
    EntitySystem beforeDrawing() {
        return beforeDrawing;
    }

    /** Add right before the {@code PhysicsSystem}. */
    EntitySystem beforePhysics() {
        return beforePhysics;
    }

    /** Add right after the {@code PhysicsSystem}. */
    EntitySystem afterPhysics() {
        return afterPhysics;
    }

    /** The memory at the start of the run. */
    void start() {
        heapStart = heapMb();
        nativeStart = Gdx.app != null ? Gdx.app.getNativeHeap() / MB : 0f;
        residentStart = residentMb();
        afterLoading = true;
    }

    /** Whether this frame and the physics steps in it count. */
    void setMeasuring(boolean measuring) {
        this.measuring = measuring;
    }

    /** The longest area step of this frame's update; call it before {@link #frame}. */
    void areaStep(float millis, String name) {
        slowest.current().areaMillis = millis;
        slowest.current().areaStep = name;
    }

    /** One frame's counts, after its update. The backend's delta and the work are those of the frame before it. */
    void frame(int moving, int ragdolls, int enemies, int calls, int culled) {
        SlowFrames.Frame now = slowest.current();
        now.moving = moving;
        now.ragdolls = ragdolls;
        now.enemies = enemies;
        now.heapMb = heapMb();
        if (!measuring || frames.size >= MOST_FRAMES) {
            slowest.skip();
            return;
        }
        float millis = Gdx.graphics.getDeltaTime() * 1000f;
        seconds += millis / 1000f;
        now.at = seconds;
        if (afterLoading) {
            afterLoading = false;
            slowest.skip();
        } else {
            float worked = lastWork.millis();
            frames.add(millis);
            work.add(worked);
            missed += Math.max(0, Math.round(millis * FRAMES_PER_SECOND / 1000f) - 1);
            slowest.ended(millis, worked);
        }
        movingMost = Math.max(movingMost, moving);
        ragdollsMost = Math.max(ragdollsMost, ragdolls);
        enemiesMost = Math.max(enemiesMost, enemies);
        callsMost = Math.max(callsMost, calls);
        culledMost = Math.max(culledMost, culled);
    }

    /** A save's size and time and its loading's time, measured once at the end. */
    void saving(int bytes, float saveMillis, float loadMillis) {
        saveBytes = bytes;
        saveMs = saveMillis;
        loadMs = loadMillis;
    }

    int frames() {
        return frames.size;
    }

    /**
     * The summary as F3-094's worked example has it, then the details and the budgets missed.
     *
     * @param areaSteps the worst time of each kind of area making during the run, milliseconds
     */
    List<String> report(DevRun run, GraphicsLevel level, String outcome, ObjectFloatMap<String> areaSteps) {
        float[] f = sorted(frames);
        float[] s = sorted(steps);
        int slow = 0;
        for (float v : f) {
            if (v > SLOW_FRAME_MS) {
                slow++;
            }
        }
        float slowShare = f.length == 0 ? 0f : slow / (float) f.length;
        float worstArea = 0f;
        StringBuilder kinds = new StringBuilder();
        for (ObjectFloatMap.Entry<String> e : areaSteps) {
            worstArea = Math.max(worstArea, e.value);
            kinds.append(kinds.length() == 0 ? "" : ", ").append(e.key).append(' ')
                    .append(String.format(Locale.ROOT, "%.2f", e.value));
        }
        float heapEnd = heapMb();
        float nativeEnd = Gdx.app != null ? Gdx.app.getNativeHeap() / MB : 0f;
        float residentEnd = residentMb();
        // resident memory where it can be read (the phone); else the Java heap (the desktop backend's native heap is
        // the Java heap again)
        float growth = Float.isNaN(residentStart) ? heapEnd - heapStart : residentEnd - residentStart;
        List<String> lines = new ArrayList<>(4);
        lines.add(String.format(Locale.ROOT, "%s, %s: frames %.1f / %.1f / %.1f%% / %.0f ms; physics %.2f / %.2f ms; "
                        + "area steps <= %.2f ms; calls <= %d; memory %+.1f MB",
                run.kind().id(), level, percentile(f, 0.5f), percentile(f, 0.95f), slowShare * 100f, last(f),
                percentile(s, 0.5f), last(s), worstArea, callsMost, growth));
        float[] w = sorted(work);
        lines.add(String.format(Locale.ROOT, "%s, %s frames: %d of %d missed at 60 Hz (%.2f%%); work %.1f / %.1f / "
                        + "%.1f ms (median, 99th percentile, worst); slowest: %s", run.kind().id(), level, missed,
                f.length + missed, 100f * missed / Math.max(1, f.length + missed), percentile(w, 0.5f),
                percentile(w, 0.99f), last(w), slowest.describe()));
        lines.add(String.format(Locale.ROOT, "%s, %s details: %s; %d frames, %d physics steps; moving bodies <= %d, "
                        + "ragdolls <= %d, enemies <= %d, culled <= %d; area steps: %s; heap %.1f -> %.1f MB, native "
                        + "%.1f -> %.1f MB, resident %s; save %d bytes in %.2f ms, loaded in %.2f ms",
                run.kind().id(), level, outcome, f.length, s.length, movingMost, ragdollsMost, enemiesMost,
                culledMost, kinds.length() == 0 ? "none" : kinds, heapStart, heapEnd, nativeStart, nativeEnd,
                Float.isNaN(residentStart) ? "not readable here"
                        : String.format(Locale.ROOT, "%.1f -> %.1f MB", residentStart, residentEnd),
                saveBytes, saveMs, loadMs));
        List<String> over = new ArrayList<>();
        miss(over, percentile(f, 0.5f) > FRAME_MEDIAN_MS, "frame median");
        miss(over, slowShare > SLOW_SHARE, "frames over 20 ms");
        miss(over, last(f) > WORST_FRAME_MS, "worst frame");
        miss(over, percentile(s, 0.5f) > PHYSICS_MEDIAN_MS, "physics median");
        miss(over, worstArea > AREA_STEP_MS, "area step");
        miss(over, movingMost > MOVING_BODIES, "moving bodies");
        miss(over, ragdollsMost > RAGDOLLS, "ragdolls");
        miss(over, enemiesMost > ENEMIES, "enemies");
        miss(over, callsMost > RENDER_CALLS, "render calls");
        miss(over, run.minutes() >= 10f && growth > MEMORY_GROWTH_MB, "memory growth");
        miss(over, saveMs > SAVE_MS, "save");
        miss(over, loadMs > LOAD_MS, "load");
        lines.add(run.kind().id() + ", " + level + " budgets (MEDIUM on the phone): "
                + (over.isEmpty() ? "all met" : "missed " + String.join(", ", over)));
        return lines;
    }

    private static void miss(List<String> missed, boolean isMissed, String name) {
        if (isMissed) {
            missed.add(name);
        }
    }

    private static float[] sorted(FloatArray values) {
        float[] out = Arrays.copyOf(values.items, values.size);
        Arrays.sort(out);
        return out;
    }

    private static float percentile(float[] sorted, float share) {
        return sorted.length == 0 ? 0f : sorted[Math.min(sorted.length - 1, (int) (share * sorted.length))];
    }

    private static float last(float[] sorted) {
        return sorted.length == 0 ? 0f : sorted[sorted.length - 1];
    }

    private static float heapMb() {
        Runtime r = Runtime.getRuntime();
        return (r.totalMemory() - r.freeMemory()) / MB;
    }

    /** The process's resident memory where Linux (and Android) show it, or NaN. */
    private static float residentMb() {
        File statm = new File("/proc/self/statm");
        if (!statm.canRead()) {
            return Float.NaN;
        }
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(statm),
                StandardCharsets.US_ASCII))) {
            String line = in.readLine();
            return line == null ? Float.NaN : Long.parseLong(line.trim().split(" ")[1]) * 4096L / MB;
        } catch (IOException | RuntimeException e) {
            return Float.NaN;
        }
    }

    /** No entity has it: the marker systems' empty family. */
    static final class Unmatched {
    }

    /** Notes the time at a frame's start. */
    private final class BeforeFrame extends EntitySystem {

        BeforeFrame(World world) {
            super(Phase.INPUT, world.family(Unmatched.class));
        }

        @Override
        protected void begin() {
            frameStart = System.nanoTime();
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    /** Notes how long a frame's game logic took. */
    private final class BeforeDrawing extends EntitySystem {

        BeforeDrawing(World world) {
            super(Phase.LATE, world.family(Unmatched.class));
        }

        @Override
        public boolean runsWhenPaused() {
            return true;
        }

        @Override
        protected void begin() {
            // written after this frame's counts and before the next frame's, which end it
            slowest.logicOfLast((System.nanoTime() - frameStart) / 1e6f);
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    /** Notes the time before the physics step (the world takes one system of each class: two classes). */
    private final class BeforePhysics extends EntitySystem {

        BeforePhysics(World world) {
            super(Phase.FIXED, world.family(Unmatched.class));
        }

        @Override
        protected void begin() {
            stepStart = System.nanoTime();
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    /** Records the physics step's time. */
    private final class AfterPhysics extends EntitySystem {

        AfterPhysics(World world) {
            super(Phase.FIXED, world.family(Unmatched.class));
        }

        @Override
        protected void begin() {
            float millis = (System.nanoTime() - stepStart) / 1e6f;
            slowest.current().physicsMillis += millis;
            if (measuring && steps.size < steps.items.length) {
                steps.add(millis);
            }
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }
}
