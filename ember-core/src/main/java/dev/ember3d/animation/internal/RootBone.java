package dev.ember3d.animation.internal;

import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Channel;
import dev.ember3d.assets.internal.ClipSet.Clip;

/**
 * The bone that carries a model's movement (F3-068): where a clip has it, in the model's space, and the same pose with
 * the movement taken out. Shared by the characters of a model; allocates only in the constructor.
 */
final class RootBone {

    private final ClipSet set;
    final int node;
    /** From the space of the bone's parent, at rest, to the model's. */
    private final Matrix3 toModel;
    private final Matrix3 fromModel;
    private final Quaternion parentTurn = new Quaternion();
    private final float[] value = new float[4];
    private final Quaternion q = new Quaternion();
    private final Quaternion first = new Quaternion();
    private final Vector3 at = new Vector3();
    private final Vector3 start = new Vector3();

    RootBone(ClipSet set, int node) {
        this.set = set;
        this.node = node;
        Matrix4 m = new Matrix4();
        for (int n = set.parent[node]; n >= 0; n = set.parent[n]) {
            Quaternion r = new Quaternion(set.restRotation[n * 4], set.restRotation[n * 4 + 1],
                    set.restRotation[n * 4 + 2], set.restRotation[n * 4 + 3]);
            m.mulLeft(new Matrix4(new Vector3(), r, new Vector3(set.restScale[n * 3], set.restScale[n * 3 + 1],
                    set.restScale[n * 3 + 2])));
            parentTurn.mulLeft(r);
        }
        toModel = new Matrix3().set(m);
        fromModel = new Matrix3(toModel).inv();
    }

    private Channel find(Channel[] channels) {
        for (Channel c : channels) {
            if (c.node == node) {
                return c;
            }
        }
        return null;
    }

    /** Where the clip has the bone at {@code time}, in the model's space, but for its parent's place. */
    void place(Clip clip, float time, Vector3 out) {
        local(clip, time, out).mul(toModel);
    }

    private Vector3 local(Clip clip, float time, Vector3 out) {
        Channel c = find(clip.translations);
        if (c == null) {
            return out.set(set.restTranslation[node * 3], set.restTranslation[node * 3 + 1],
                    set.restTranslation[node * 3 + 2]);
        }
        Pose.channel(c, time, value, 0);
        return out.set(value[0], value[1], value[2]);
    }

    /** How far the clip has turned it around Y at {@code time} since the clip's start, in degrees. */
    float yaw(Clip clip, float time) {
        Channel c = find(clip.rotations);
        if (c == null || c.times.length < 2) {
            return 0f;
        }
        Pose.channel(c, 0f, value, 0);
        first.set(value[0], value[1], value[2], value[3]).mulLeft(parentTurn).conjugate();
        Pose.channel(c, time, value, 0);
        q.set(value[0], value[1], value[2], value[3]).mulLeft(parentTurn).mul(first);
        return wrap(2f * (float) Math.toDegrees(Math.atan2(q.y, q.w)));
    }

    /** Puts the bone where the clip starts, across the ground and in its turn, and with {@code vertical} in height. */
    void keepInPlace(Clip clip, float time, boolean vertical, Pose pose) {
        int t = node * 3;
        local(clip, 0f, start);
        at.set(pose.t[t], pose.t[t + 1], pose.t[t + 2]).sub(start).mul(toModel);
        at.x = 0f;
        at.z = 0f;
        if (vertical) {
            at.y = 0f;
        }
        at.mul(fromModel).add(start);
        pose.t[t] = at.x;
        pose.t[t + 1] = at.y;
        pose.t[t + 2] = at.z;
        float yaw = yaw(clip, time);
        if (yaw != 0f) {
            int r = node * 4;
            first.set(parentTurn).conjugate();
            q.set(pose.r[r], pose.r[r + 1], pose.r[r + 2], pose.r[r + 3]).mulLeft(parentTurn);
            double half = Math.toRadians(-yaw / 2f);   // not MathUtils' table: the rest of the turn would be seen
            q.mulLeft(0f, (float) Math.sin(half), 0f, (float) Math.cos(half)).mulLeft(first).nor();
            pose.r[r] = q.x;
            pose.r[r + 1] = q.y;
            pose.r[r + 2] = q.z;
            pose.r[r + 3] = q.w;
        }
    }

    static float wrap(float degrees) {
        float d = degrees % 360f;
        return d >= 180f ? d - 360f : d < -180f ? d + 360f : d;
    }
}
