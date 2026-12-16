package dev.ember3d.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/**
 * Draws joints in the dev tools and the editor (F3-063): a cross at the anchor, the axis, what the limits allow, and a
 * line to the body at the other end. In the editor the pose shown is the start; in a running game the limits stay where
 * the joint was made, and move with the body it is held to.
 */
final class JointDrawing implements ComponentDrawing<Joint> {

    static final Color COLOR = new Color(1f, 0.45f, 0.9f, 1f);
    private static final float CROSS = 0.08f;
    /** Half the length of an axis without limits. */
    private static final float AXIS = 0.5f;
    private static final float ARC = 0.6f;
    private static final float ARC_STEP = 15f;

    private final Joints.Pose own = new Joints.Pose();
    private final Joints.Pose other = new Joints.Pose();
    private final Vector3 anchor = new Vector3();
    private final Vector3 end = new Vector3();
    private final Vector3 axis = new Vector3();
    private final Vector3 arm = new Vector3();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private final Quaternion turn = new Quaternion();

    @Override
    public String draw(World world, int entity, Joint joint, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "Joint needs a Transform";
        }
        String problem = Joints.problem(joint);
        if (problem != null) {
            return problem;
        }
        Joints.Held held = joint.held;
        if (held != null && held.problem != null) {
            return held.problem;
        }
        int body = held != null ? held.body : World.NONE;
        int to = held != null ? held.to : World.NONE;
        if (held == null) {
            body = world.get(entity, RigidBody.class) != null ? entity : find(world, entity, joint.body);
            if (body == World.NONE) {
                return joint.body == null ? "it has no RigidBody, and Joint.body names none to hold"
                        : "Joint.body \"" + joint.body + "\" is not in the level";
            }
            to = joint.other != null ? joint.other.entity(world) : find(world, entity, joint.to);
            if (to == World.NONE && joint.to != null) {
                return "Joint.to \"" + joint.to + "\" is not in the level";
            }
        }
        if (!world.isAlive(body) || to != World.NONE && !world.isAlive(to)) {
            return "one of its bodies is gone";
        }
        own.read(world, entity);
        if (to != World.NONE) {
            other.read(world, to);
        }
        boolean distance = joint.type == Joint.Type.DISTANCE;
        if (held == null) {
            own.toWorld(anchor.set(joint.anchor));
            end.set(to == World.NONE ? anchor : other.position);
            if (distance) {
                (to == World.NONE ? own : other).toWorld(end.set(joint.toAnchor));
            }
            Joints.direction(joint, own, axis);
            world.transforms().getWorldPosition(body, arm).sub(anchor);
        } else {
            own.read(world, body);
            own.rotation.transform(anchor.set(held.data.point2)).add(own.position);
            end.set(held.data.point1);
            axis.set(held.data.axis1);
            arm.set(held.held.position).sub(held.own.toWorld(a.set(joint.anchor)));
            if (to != World.NONE) {
                other.rotation.transform(end).add(other.position);
                other.rotation.transform(axis);
                other.rotation.transform(held.other.turnBack(arm));
            }
        }
        debug.cross(anchor.x, anchor.y, anchor.z, CROSS, COLOR);
        if (distance || to != World.NONE) {
            Vector3 at = distance ? end : other.position;
            line(debug, anchor, at);
            debug.cross(at.x, at.y, at.z, CROSS, COLOR);
        }
        if (joint.type == Joint.Type.HINGE) {
            line(debug, a.set(anchor).mulAdd(axis, -AXIS), b.set(anchor).mulAdd(axis, AXIS));
            if (joint.min != 0f || joint.max != 0f) {
                arc(debug, joint.min, joint.max);
            }
        } else if (joint.type == Joint.Type.SLIDER) {
            boolean limited = joint.min != 0f || joint.max != 0f;
            Vector3 start = held == null ? anchor : end;
            a.set(start).mulAdd(axis, limited ? joint.min : -AXIS);
            b.set(start).mulAdd(axis, limited ? joint.max : AXIS);
            line(debug, a, b);
            if (limited) {
                debug.cross(a.x, a.y, a.z, CROSS, COLOR);
                debug.cross(b.x, b.y, b.z, CROSS, COLOR);
            }
        }
        return null;
    }

    /** From the direction in which the body lies, so it shows where a door will go. */
    private void arc(DebugOverlay debug, float min, float max) {
        arm.mulAdd(axis, -arm.dot(axis));
        if (arm.len2() < 1e-6f) {
            Joints.across(axis, arm);
        }
        arm.nor().scl(ARC);
        int parts = Math.max(1, MathUtils.ceil((max - min) / ARC_STEP));
        for (int i = 0; i <= parts; i++) {
            turn.setFromAxis(axis, min + (max - min) * i / parts).transform(b.set(arm)).add(anchor);
            if (i > 0) {
                line(debug, a, b);
            }
            if (i == 0 || i == parts) {
                line(debug, anchor, b);
            }
            a.set(b);
        }
    }

    private static void line(DebugOverlay debug, Vector3 from, Vector3 to) {
        debug.line(from.x, from.y, from.z, to.x, to.y, to.z, COLOR);
    }

    /** By name in the entity's level, else anywhere: the editor loads the objects of a map one at a time. */
    private static int find(World world, int entity, String name) {
        if (name == null) {
            return World.NONE;
        }
        int found = Joints.named(world, entity, name);
        return found != World.NONE ? found : world.findByName(name);
    }
}
