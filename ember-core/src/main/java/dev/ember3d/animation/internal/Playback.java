package dev.ember3d.animation.internal;

import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Clip;

/**
 * Clips on one character or on its layer (F3-067): a clip or two mixed by a weight, and what fades out below them. It
 * knows no nodes: it moves its clocks, tells which stretch of a clip went by, and says which pose belongs to it, also
 * between the last two steps (F3-068). Allocates only a pose of its own when a fade interrupts a fade for the first
 * time.
 */
final class Playback {

    /** Told of every stretch of a clip that went by. */
    interface Passing {

        /**
         * A clip ran from one share of its length to another, in one go; at the end of a loop there are two stretches.
         * {@code last}: the clip has ended there.
         */
        void passed(Track track, Clip clip, float from, float to, boolean last);

        /** Changes a clip's pose before it is mixed. */
        void adjust(Clip clip, float time, Pose pose);
    }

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
        /** How far the last step went, over the end of a loop if need be. */
        private float movedA;
        private float movedB;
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

        void rest() {
            movedA = 0f;
            movedB = 0f;
        }

        /** Moves the clock; a clip that does not loop may end now. */
        void advance(float delta, Passing passing) {
            rest();
            float d = delta * speed;
            if (a == null || ended || d == 0f) {
                return;
            }
            float by = length() > 0f ? d / length() : Math.signum(d);
            movedA = by;
            ended = !loop && (d > 0f ? placeA + by >= 1f : placeA + by <= 0f);
            float from = placeA;
            placeA = walk(a, from, by, passing);
            if (b == null) {
                placeB = placeA;
            } else if (sync) {
                movedB = by;
                placeB = walk(b, from, by, passing);
            } else {
                movedB = b.duration > 0f ? d / b.duration : Math.signum(d);
                placeB = walk(b, placeB, movedB, passing);
            }
        }

        /**
         * Goes on by a share of the clip and tells the stretches. A place is never both ends of a loop: going forward
         * the end counts as the start of the next pass, going backward the start as its end. So every moment belongs to
         * exactly one stretch.
         */
        private float walk(Clip clip, float from, float by, Passing passing) {
            float to = from + by;
            if (!loop) {
                float end = Math.max(0f, Math.min(1f, to));
                if (end != from || ended) {
                    passing.passed(this, clip, from, end, ended);
                }
                return end;
            }
            if (clip.duration <= 0f) {
                return 0f;
            }
            if (by > 0f) {
                float at = from >= 1f ? 0f : from;
                to = from >= 1f ? by : to;
                while (to >= 1f) {
                    passing.passed(this, clip, at, 1f, false);
                    at = 0f;
                    to -= 1f;
                }
                if (to > at) {
                    passing.passed(this, clip, at, to, false);
                }
                return to;
            }
            float at = from <= 0f ? 1f : from;
            to = from <= 0f ? 1f + by : to;
            while (to <= 0f) {
                passing.passed(this, clip, at, 0f, false);
                at = 1f;
                to += 1f;
            }
            if (to < at) {
                passing.passed(this, clip, at, to, false);
            }
            return to;
        }

        private float shown(float place, float moved, float alpha) {
            if (alpha >= 1f) {
                return place;
            }
            float p = place - moved * (1f - alpha);
            return loop ? p - (float) Math.floor(p) : Math.max(0f, Math.min(1f, p));
        }

        void pose(ClipSet set, float alpha, Passing passing, Pose out, Pose work) {
            if (b == null || weight < 1f) {
                sample(set, a, shown(placeA, movedA, alpha), passing, out);
                if (b == null || weight <= 0f) {
                    return;
                }
                sample(set, b, shown(placeB, movedB, alpha), passing, work);
                out.mix(work, weight, null, set.nodes);
            } else {
                sample(set, b, shown(placeB, movedB, alpha), passing, out);
            }
        }

        private static void sample(ClipSet set, Clip clip, float place, Passing passing, Pose out) {
            float time = place * clip.duration;
            out.sample(set, clip, time);
            passing.adjust(clip, time, out);
        }
    }

    final ClipSet set;
    private final Passing passing;
    Track now = new Track();
    private Track old = new Track();
    /** A pose that stands still: what was shown when a fade was interrupted or the clip taken away. */
    private Pose still;
    private boolean fromStill;
    private float fade;
    private float fadeLeft;
    private float faded;
    /** Whether something has changed since the last {@link #advance}. */
    private boolean touched;

    Playback(ClipSet set, Passing passing) {
        this.set = set;
        this.passing = passing;
    }

    /** Whether there is a pose to show: something played already. */
    boolean started() {
        return now.a != null || fromStill;
    }

    boolean owns(Track track) {
        return track == now || track == old;
    }

    /** The share the fade still keeps from what plays now, in the middle of the last step. */
    float fadeShare() {
        return fadeLeft + faded > 0f ? (fadeLeft + faded * 0.5f) / fade : 0f;
    }

    void touch() {
        touched = true;
    }

    /** Plays a pair from the given places, fading from what is shown over {@code seconds}. */
    void play(Clip a, Clip b, float weight, float placeA, float placeB, float seconds, Scratch scratch) {
        if (seconds <= 0f || !started()) {
            fadeLeft = 0f;
            fromStill = false;
            old.clear();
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
        faded = 0f;
        now.a = a;
        now.ended = false;
        now.placeA = placeA;
        now.rest();
        pair(b, weight, placeB);
    }

    /** Puts another clip beside the one that plays, without a fade. */
    void pair(Clip b, float weight, float placeB) {
        now.b = b;
        now.weight = b == null ? 0f : weight;
        now.placeB = placeB;
        touched = true;
    }

    /** Stops the clock at the pose shown. */
    void hold(Scratch scratch) {
        if (now.a == null) {
            return;
        }
        freeze(scratch);
        now.clear();
        fadeLeft = 0f;
        faded = 0f;
        touched = true;
    }

    /** Forgets what it played. */
    void stop() {
        now.clear();
        old.clear();
        fadeLeft = 0f;
        faded = 0f;
        fromStill = false;
    }

    private void freeze(Scratch scratch) {
        if (now.a != null) {
            pose(1f, scratch);
            if (still == null) {
                still = new Pose();
            }
            still.set(scratch.shown, set.nodes);
        }
        old.clear();
        fromStill = true;
    }

    /** Moves the clocks; true when something has changed since the last time. */
    boolean advance(float delta) {
        boolean changed = touched;
        touched = false;
        pause();
        if (now.a == null) {
            return changed;
        }
        changed |= delta * now.speed != 0f && !now.ended;
        if (fadeLeft > 0f && delta > 0f) {
            faded = Math.min(delta, fadeLeft);
            fadeLeft -= faded;
            old.advance(delta, passing);
            changed = true;
        }
        now.advance(delta, passing);
        return changed;
    }

    /** The clocks stand still: there is nothing between the last two steps. */
    void pause() {
        faded = 0f;
        now.rest();
        old.rest();
    }

    /** The pose in {@code scratch.shown}: now at {@code alpha} 1, at 0 before the last step. */
    void pose(float alpha, Scratch scratch) {
        Pose out = scratch.shown;
        if (now.a == null) {
            out.set(still, set.nodes);
            return;
        }
        now.pose(set, alpha, passing, out, scratch.second);
        float left = fadeLeft + faded * (1f - alpha);
        if (left > 0f) {
            Pose from = still;
            if (!fromStill) {
                from = scratch.second;
                old.pose(set, alpha, passing, from, scratch.third);
            }
            out.mix(from, left / fade, null, set.nodes);
        }
    }

    /** The same playback with the clips of a model that was loaded again; null when it lacks the clip. */
    Playback with(ClipSet newSet) {
        Clip a = now.a == null ? null : newSet.clip(now.a.name);
        if (a == null) {
            return null;
        }
        Playback p = new Playback(newSet, passing);
        p.now = now;
        p.now.a = a;
        p.now.b = now.b == null ? null : newSet.clip(now.b.name);
        p.now.weight = p.now.b == null ? 0f : now.weight;
        p.touched = true;
        return p;
    }
}
