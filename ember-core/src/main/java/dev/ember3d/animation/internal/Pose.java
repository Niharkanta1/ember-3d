package dev.ember3d.animation.internal;

import dev.ember3d.assets.internal.ClipSampling;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Channel;
import dev.ember3d.assets.internal.ClipSet.Clip;

/**
 * Where every node of a skeleton is, against its parent (F3-067): sampled from a clip, mixed with another pose. The
 * arrays may be longer than the skeleton, so one pose serves several models. Only the constructor and {@link #size}
 * allocate.
 */
final class Pose {

    float[] t = new float[0];
    float[] r = new float[0];
    float[] s = new float[0];

    /** Makes room for {@code nodes}. */
    Pose size(int nodes) {
        if (t.length < nodes * 3) {
            t = new float[nodes * 3];
            r = new float[nodes * 4];
            s = new float[nodes * 3];
        }
        return this;
    }

    void set(Pose other, int nodes) {
        size(nodes);
        System.arraycopy(other.t, 0, t, 0, nodes * 3);
        System.arraycopy(other.r, 0, r, 0, nodes * 4);
        System.arraycopy(other.s, 0, s, 0, nodes * 3);
    }

    /** The model's rest pose. */
    void rest(ClipSet set) {
        size(set.nodes);
        System.arraycopy(set.restTranslation, 0, t, 0, set.nodes * 3);
        System.arraycopy(set.restRotation, 0, r, 0, set.nodes * 4);
        System.arraycopy(set.restScale, 0, s, 0, set.nodes * 3);
    }

    /** The clip's pose at {@code time} (0 to its duration); what it does not move has the model's rest pose. */
    void sample(ClipSet set, Clip clip, float time) {
        rest(set);
        for (Channel c : clip.translations) {
            channel(c, time, t, c.node * 3);
        }
        for (Channel c : clip.rotations) {
            channel(c, time, r, c.node * 4);
        }
        for (Channel c : clip.scales) {
            channel(c, time, s, c.node * 3);
        }
    }

    /** One channel's value at {@code time}. */
    static void channel(Channel c, float time, float[] out, int o) {
        ClipSampling.channel(c, time, out, o);
    }

    /** Moves this pose towards {@code other}: 0 leaves it, 1 makes it the other. {@code mask} (null: all) per node. */
    void mix(Pose other, float weight, float[] mask, int nodes) {
        for (int n = 0; n < nodes; n++) {
            float f = mask == null ? weight : weight * mask[n];
            if (f <= 0f) {
                continue;
            }
            int v = n * 3;
            int q = n * 4;
            if (f >= 1f) {
                System.arraycopy(other.t, v, t, v, 3);
                System.arraycopy(other.r, q, r, q, 4);
                System.arraycopy(other.s, v, s, v, 3);
                continue;
            }
            for (int i = v; i < v + 3; i++) {
                t[i] += (other.t[i] - t[i]) * f;
                s[i] += (other.s[i] - s[i]) * f;
            }
            ClipSampling.mix(r, q, other.r, q, f, 0f, r, q);
        }
    }
}
