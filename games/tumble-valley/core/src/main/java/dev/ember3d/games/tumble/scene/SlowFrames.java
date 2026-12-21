package dev.ember3d.games.tumble.scene;

import java.util.Locale;

/**
 * The slowest frames of a {@link DevRun} and what each was made of (F3-094). A frame's length is known only when the
 * next one starts, so two frames are kept: the {@link #current} one, filled in while it runs, and the one before it,
 * which {@link #ended} files. Nothing is allocated while measuring.
 */
final class SlowFrames {

    /** Frames kept. */
    static final int KEPT = 5;
    /** A heap that shrank by more than this in a frame was collected, in megabytes. */
    private static final float COLLECTED_MB = 1f;

    /** What is known of one frame; times in milliseconds. */
    static final class Frame {
        /** Seconds measured before it. */
        float at;
        float millis;
        float work;
        /** From its start to the start of its drawing. */
        float logic;
        /** All its physics steps. */
        float physicsMillis;
        float areaMillis;
        String areaStep = "";
        int moving;
        int ragdolls;
        int enemies;
        float heapMb;
        /** The enemies and the heap of the frame before it. */
        int enemiesBefore;
        float heapBefore;

        private void clear() {
            at = 0f;
            millis = 0f;
            work = 0f;
            logic = 0f;
            physicsMillis = 0f;
            areaMillis = 0f;
            areaStep = "";
            moving = 0;
            ragdolls = 0;
            enemies = 0;
            heapMb = 0f;
            enemiesBefore = 0;
            heapBefore = 0f;
        }

        private void append(StringBuilder out) {
            out.append(String.format(Locale.ROOT, "at %.1f s %.0f ms (work %.1f: logic %.1f with physics %.1f", at,
                    millis, work, logic, physicsMillis));
            if (areaMillis > 0f) {
                out.append(String.format(Locale.ROOT, " and %s %.1f", areaStep, areaMillis));
            }
            out.append(String.format(Locale.ROOT, ", drawing %.1f; %d moving, %d ragdolls, enemies %d", work - logic,
                    moving, ragdolls, enemies));
            if (enemies != enemiesBefore) {
                out.append(" from ").append(enemiesBefore);
            }
            if (heapBefore - heapMb > COLLECTED_MB) {
                out.append(String.format(Locale.ROOT, "; heap %.0f -> %.0f MB", heapBefore, heapMb));
            }
            out.append(')');
        }
    }

    /** The slowest so far, slowest first; {@link #count} of them are used. */
    private final Frame[] kept = new Frame[KEPT];
    private int count;
    private Frame current = new Frame();
    private Frame before = new Frame();

    SlowFrames() {
        for (int i = 0; i < KEPT; i++) {
            kept[i] = new Frame();
        }
    }

    /** The frame under way. */
    Frame current() {
        return current;
    }

    /** The logic time of the frame whose counts were taken last. */
    void logicOfLast(float millis) {
        before.logic = millis;
    }

    /** The current frame's counts are taken and the frame before it does not count. */
    void skip() {
        advance();
    }

    /** The current frame's counts are taken; the frame before it took {@code millis}, {@code work} of them working. */
    void ended(float millis, float work) {
        before.millis = millis;
        before.work = work;
        if (count < KEPT || millis > kept[count - 1].millis) {
            int at = count < KEPT ? count++ : KEPT - 1;
            Frame spare = kept[at];
            while (at > 0 && kept[at - 1].millis < millis) {
                kept[at] = kept[at - 1];
                at--;
            }
            kept[at] = before;
            before = spare;
        }
        advance();
    }

    /** The current frame becomes the one before. */
    private void advance() {
        Frame next = before;
        current.enemiesBefore = lastEnemies;
        current.heapBefore = lastHeap;
        lastEnemies = current.enemies;
        lastHeap = current.heapMb;
        before = current;
        next.clear();
        current = next;
    }

    private int lastEnemies;
    private float lastHeap;

    /** The slowest frames in words, the slowest first. */
    String describe() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count; i++) {
            out.append(i == 0 ? "" : "; ");
            kept[i].append(out);
        }
        return out.length() == 0 ? "none" : out.toString();
    }
}
