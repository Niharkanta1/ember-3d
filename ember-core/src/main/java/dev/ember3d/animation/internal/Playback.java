package dev.ember3d.animation.internal;

import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Clip;

/**
 * What one character plays (F3-067): a clip or two mixed by a weight, and what fades out below them. It knows no nodes:
 * it moves its clock and says which pose belongs to it. Allocates only a pose of its own when a fade interrupts a
 * fade for the first time.
 */
final class Playback {

    /** Poses to work with, shared by all characters. */
    static final class Scratch {
        final Pose shown = new Pose();
        private final Pose second = new Pose();
        private final Pose third = new Pose();
    }

    /** One clip, or a pair of them. Places in a clip are shares of its length, 0 to 1. */
    static final class Track {
        Clip a;
        Clip b;
        /** The share of b. */
        float weight;
        float placeA;
        float placeB;
        float speed;
        boolean loop;
        boolean sync;
        boolean ended;

        void clear() {
            a = null;
            b = null;
        }

        /** Seconds for one pass: those of a, or between the two when they run in step. */
        float length() {
            return b == null || !sync ? a.duration : a.duration + (b.duration - a.duration) * weight;
        }

        boolean has(Clip clip) {
            return clip != null && (clip == a || clip == b);
        }

        /** The weight this clip has in the track. */
        float weightOf(Clip clip) {
            if (clip == null) {
                return 0f;
            }
            return clip == a ? 1f - weight : clip == b ? weight : 0f;
        }

        /** Moves the clock; true when a clip that does not loop has ended now. */
        boolean advance(float delta) {
            float d = delta * speed;
            if (a == null || ended || d == 0f) {
                return false;
            }
            placeA = step(placeA, d, length());
            placeB = b == null || sync ? placeA : step(placeB, d, b.duration);
            ended = !loop && (d > 0f ? placeA >= 1f : placeA <= 0f);
            return ended;
        }

        private float step(float place, float d, float length) {
            if (length <= 0f) {   // a clip of one key
                return loop || d < 0f ? 0f : 1f;
            }
            float to = place + d / length;
            if (loop) {
                to -= (float) Math.floor(to);
                return to < 1f ? to : 0f;
            }
            return Math.max(0f, Math.min(1f, to));
        }

        void pose(ClipSet set, Pose out, Pose work) {
            if (b != null && weight >= 1f) {
                out.sample(set, b, placeB * b.duration);
                return;
            }
            out.sample(set, a, placeA * a.duration);
            if (b != null && weight > 0f) {
                work.sample(set, b, placeB * b.duration);
                out.mix(work, weight, null, set.nodes);
            }
        }
    }

    final ClipSet set;
    Track now = new Track();
    private Track old = new Track();
    /** A pose that stands still: what was shown when a fade was interrupted or the clip taken away. */
    private Pose still;
    private boolean fromStill;
    private float fade;
    private float fadeLeft;
    /** Whether the pose has changed since {@link #pose} was last asked for. */
    boolean changed;

    Playback(ClipSet set) {
        this.set = set;
    }

    /** Whether there is a pose to show: something played already. */
    boolean started() {
        return now.a != null || fromStill;
    }

    float fadeLeft() {
        return fadeLeft;
    }

    /** Plays a pair from the given places, fading from what is shown over {@code seconds}. */
    void play(Clip a, Clip b, float weight, float placeA, float placeB, float seconds, Scratch scratch) {
        if (seconds <= 0f || !started()) {
            fadeLeft = 0f;
            fromStill = false;
        } else {
            if (now.a == null || fadeLeft > 0f) {
                freeze(scratch);
            } else {
                Track t = old;
                old = now;
                now = t;
                fromStill = false;
            }
            fade = seconds;
            fadeLeft = seconds;
        }
        now.a = a;
        now.ended = false;
        now.placeA = placeA;
        pair(b, weight, placeB);
        changed = true;
    }

    /** Puts another clip beside the one that plays, without a fade. */
    void pair(Clip b, float weight, float placeB) {
        changed |= now.b != b || now.weight != weight;
        now.b = b;
        now.weight = b == null ? 0f : weight;
        now.placeB = placeB;
    }

    /** Stops the clock at the pose shown. */
    void hold(Scratch scratch) {
        if (now.a == null) {
            return;
        }
        freeze(scratch);
        now.clear();
        fadeLeft = 0f;
    }

    private void freeze(Scratch scratch) {
        if (now.a != null) {
            Pose p = pose(scratch);
            if (still == null) {
                still = new Pose();
            }
            still.set(p, set.nodes);
        }
        fromStill = true;
    }

    /** Moves the clocks; true when the clip has ended now. */
    boolean advance(float delta) {
        if (now.a == null) {
            return false;
        }
        boolean moves = delta * now.speed != 0f && !now.ended;
        if (fadeLeft > 0f && delta > 0f) {
            fadeLeft = Math.max(0f, fadeLeft - delta);
            if (!fromStill) {
                old.advance(delta);
            }
            moves = true;
        }
        changed |= moves;
        return now.advance(delta);
    }

    /** The pose now, in {@code scratch.shown}. */
    Pose pose(Scratch scratch) {
        Pose out = scratch.shown;
        changed = false;
        if (now.a == null) {
            out.set(still, set.nodes);
            return out;
        }
        now.pose(set, out, scratch.second);
        if (fadeLeft > 0f) {
            Pose from = still;
            if (!fromStill) {
                from = scratch.second;
                old.pose(set, from, scratch.third);
            }
            out.mix(from, fadeLeft / fade, null, set.nodes);
        }
        return out;
    }

    /** The same playback with the clips of a model that was loaded again; null when it lacks the clip. */
    Playback with(ClipSet newSet) {
        Playback p = new Playback(newSet);
        Clip a = now.a == null ? null : newSet.clip(now.a.name);
        if (a == null) {
            return null;
        }
        p.now = now;
        p.now.a = a;
        p.now.b = now.b == null ? null : newSet.clip(now.b.name);
        p.now.weight = p.now.b == null ? 0f : now.weight;
        p.changed = true;
        return p;
    }
}
