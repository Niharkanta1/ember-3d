package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;

/**
 * How things are moved, turned and scaled together (F3-107): first scaled, then turned round {@link #pivot}, then
 * moved. What does not change keeps its exact numbers.
 *
 * @param turn in the world
 * @param factor along {@code axes}
 * @param axes the turn of the axes to scale along
 * @param each every thing turns and scales round its own place, and {@code pivot} is not used
 */
record PoseChange(Vector3 move, Quaternion turn, Vector3 factor, Quaternion axes, Vector3 pivot, boolean each) {

    /** What a handle did to the thing at {@code from}. */
    static PoseChange between(Pose from, Transform now, boolean each) {
        Vector3 pivot = new Vector3(from.x(), from.y(), from.z());
        Quaternion turn = now.rotation.equals(from.rotation()) ? new Quaternion()
                : new Quaternion(now.rotation).mul(from.rotation().conjugate()).nor();
        return new PoseChange(new Vector3(now.position).sub(pivot), turn,
                new Vector3(now.scale.x / from.sx(), now.scale.y / from.sy(), now.scale.z / from.sz()),
                from.rotation(), pivot, each);
    }

    boolean turns() {
        return !turn.isIdentity();
    }

    boolean scales() {
        return factor.x != 1f || factor.y != 1f || factor.z != 1f;
    }

    boolean moves() {
        return !move.isZero();
    }

    /** Whether something at {@code place} ends up elsewhere. */
    boolean places(Vector3 place) {
        return moves() || !each && (turns() || scales()) && !place.equals(pivot);
    }

    /** Changes a pose in the world. */
    void applyTo(Transform pose) {
        if (places(pose.position)) {
            if (!each && (turns() || scales())) {
                pose.position.sub(pivot);
                if (scales()) {
                    scale(pose.position);
                }
                if (turns()) {
                    turn.transform(pose.position);
                }
                pose.position.add(pivot);
            }
            pose.position.add(move);
        }
        if (scales()) {
            pose.scale.scl(own(pose.rotation));
        }
        if (turns()) {
            pose.rotation.mulLeft(turn).nor();
        }
    }

    /** What the scaling does along the own axes of a thing with this rotation; nothing can be sheared. */
    Vector3 own(Quaternion rotation) {
        if (!scales() || rotation.equals(axes) || factor.x == factor.y && factor.y == factor.z) {
            return factor;
        }
        return new Vector3(along(rotation, new Vector3(1f, 0f, 0f)), along(rotation, new Vector3(0f, 1f, 0f)),
                along(rotation, new Vector3(0f, 0f, 1f)));
    }

    private float along(Quaternion rotation, Vector3 axis) {
        rotation.transform(axis);
        Vector3 scaled = scale(new Vector3(axis));
        return Math.copySign(scaled.len(), scaled.dot(axis));
    }

    private Vector3 scale(Vector3 v) {
        new Quaternion(axes).conjugate().transform(v);
        return axes.transform(v.scl(factor));
    }
}
