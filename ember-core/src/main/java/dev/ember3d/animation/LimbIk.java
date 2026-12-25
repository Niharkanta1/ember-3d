package dev.ember3d.animation;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * An arm or a leg that reaches for a place (F3-161): turns two bones so that the end of the second one is at
 * {@link #target}. Put it into the entity's {@link Limbs}, or call {@link #reach} from a {@link PoseSource}. What is too
 * far is reached for with a straight limb. Metres and directions of the world; allocates nothing after its first use.
 */
@PublicApi
public final class LimbIk {

    /** The part of its whole length that a limb is stretched to at most: a straight knee would jump from side to side. */
    private static final float STRETCH = 0.9995f;

    /** Bones: the upper one starts at the shoulder or hip, the lower one at the elbow or knee. */
    public String upper;
    public String lower;
    /** The hand or foot; there may be other bones between it and {@link #lower}, which keep their angles. */
    public String end;
    /** A bone in whose space {@link #target} and {@link #turn} are, such as the hand that holds a weapon; null: the world. */
    public String of;
    /** Where {@link #end} goes. */
    public final Vector3 target = new Vector3();
    /** How the end is turned, as far as {@link #turnWeight} says. */
    public final Quaternion turn = new Quaternion();
    /** Where elbow or knee point to, of any length; zero: where the clip has them. */
    public final Vector3 bend = new Vector3();
    /** From 0, as the clip has it, to 1, at the target. */
    public float weight = 1f;
    /** From 0, the end keeps the way that it was turned in the world, to 1, turned as {@link #turn}. */
    public float turnWeight;

    /** Written: how far the end stayed from where it should be, in metres. */
    public float missedBy;

    private Bones known;
    private String knownUpper;
    private String knownLower;
    private String knownEnd;
    private String knownOf;
    private int upperBone = -1;
    private int lowerBone = -1;
    private int endBone = -1;
    private int ofBone = -1;
    private final Matrix4 pose = new Matrix4();
    private final Matrix4 turning = new Matrix4();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private final Vector3 c = new Vector3();
    private final Vector3 goal = new Vector3();
    private final Vector3 along = new Vector3();
    private final Vector3 side = new Vector3();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();
    private final Quaternion before = new Quaternion();
    private final Quaternion wanted = new Quaternion();
    private final Quaternion change = new Quaternion();

    public LimbIk() {
    }

    public LimbIk(String upper, String lower, String end) {
        this.upper = upper;
        this.lower = lower;
        this.end = end;
    }

    /**
     * Bends the limb now. {@code bones} must work out its poses at once, as those given to {@link PoseOverride#after} do.
     *
     * @return false if the model lacks one of the bones; nothing is changed then
     */
    public boolean reach(Bones bones) {
        find(bones);
        if (upperBone < 0 || lowerBone < 0 || endBone < 0 || of != null && ofBone < 0) {
            return false;
        }
        float share = MathUtils.clamp(weight, 0f, 1f);
        float turned = MathUtils.clamp(turnWeight, 0f, 1f);
        if (share == 0f && turned == 0f) {
            missedBy = 0f;
            return true;
        }
        bones.world(upperBone, pose).getTranslation(a);
        bones.world(lowerBone, pose).getTranslation(b);
        bones.world(endBone, pose).getTranslation(c);
        pose.getRotation(before, true);
        goal.set(target);
        wanted.set(turn);
        if (of != null) {
            bones.world(ofBone, pose);
            goal.mul(pose);
            wanted.mulLeft(pose.getRotation(change, true));
        }
        goal.lerp(c, 1f - share);
        float first = a.dst(b);
        float second = b.dst(c);
        along.set(goal).sub(a);
        float far = along.len();
        if (share > 0f && first > 1e-5f && second > 1e-5f && far > 1e-5f) {
            along.scl(1f / far);
            float reached = MathUtils.clamp(far, Math.abs(first - second) * 1.001f + 1e-5f, (first + second) * STRETCH);
            side.set(bend);
            if (side.isZero(1e-6f)) {
                side.set(b).sub(a);
            } else {   // as far as the limb is not the clip's own
                side.nor().scl(share);
                to.set(b).sub(a);
                to.mulAdd(along, -to.dot(along)).nor();
                side.mulAdd(to, 1f - share);
            }
            side.mulAdd(along, -side.dot(along));
            if (side.len2() < 1e-8f) {   // it is straight already: any side is as good
                side.set(Math.abs(along.y) < 0.9f ? Vector3.Y : Vector3.X).mulAdd(along,
                        -(Math.abs(along.y) < 0.9f ? along.y : along.x));
            }
            side.nor();
            float cos = MathUtils.clamp((first * first + reached * reached - second * second)
                    / (2f * first * reached), -1f, 1f);
            float sin = (float) Math.sqrt(1f - cos * cos);
            from.set(b).sub(a);
            to.set(along).scl(first * cos).mulAdd(side, first * sin);
            turn(bones, upperBone, a, from, to);
            goal.set(a).mulAdd(along, reached);
            bones.world(lowerBone, pose).getTranslation(b);
            bones.world(endBone, pose).getTranslation(c);
            from.set(c).sub(b);
            to.set(goal).sub(b);
            turn(bones, lowerBone, b, from, to);
            missedBy = Math.abs(far - reached);
        }
        bones.world(endBone, pose).getTranslation(c);
        pose.getRotation(change, true);
        wanted.set(before.slerp(wanted, turned));
        change.conjugate().mulLeft(wanted);
        around(bones, endBone, c, change);
        return true;
    }

    /** Turns a bone around the place it starts at, so that {@code from} comes to lie along {@code to}. */
    private void turn(Bones bones, int bone, Vector3 at, Vector3 from, Vector3 to) {
        change.setFromCross(from.nor(), to.nor());
        around(bones, bone, at, change);
    }

    private void around(Bones bones, int bone, Vector3 at, Quaternion by) {
        bones.world(bone, pose);
        turning.setToTranslation(at).rotate(by.nor()).translate(-at.x, -at.y, -at.z).mul(pose);
        bones.setWorld(bone, turning);
    }

    private void find(Bones bones) {
        if (bones == known && Objects.equals(upper, knownUpper) && Objects.equals(lower, knownLower)
                && Objects.equals(end, knownEnd) && Objects.equals(of, knownOf)) {
            return;
        }
        known = bones;
        knownUpper = upper;
        knownLower = lower;
        knownEnd = end;
        knownOf = of;
        upperBone = upper == null ? -1 : bones.find(upper);
        lowerBone = lower == null ? -1 : bones.find(lower);
        endBone = end == null ? -1 : bones.find(end);
        ofBone = of == null ? -1 : bones.find(of);
    }
}
