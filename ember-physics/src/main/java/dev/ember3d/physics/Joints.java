package dev.ember3d.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.internal.JointData;
import dev.ember3d.physics.internal.PhysicsScene;
import dev.ember3d.physics.internal.SceneJoints;
import dev.ember3d.scene3d.Level;

/**
 * The joints of a {@link Physics} (F3-063): follows the {@link Joint} components as the physics follows the bodies, and
 * makes a joint anew when one of its bodies was. The frames are kept from the start, so limits and spring count from
 * the same pose for good.
 */
final class Joints {

    private static final Log LOG = Log.get("physics");

    /** One component's joint. */
    static final class Held {
        final int entity;
        final Joint component;
        int stamp;
        /** Null when it could not be made, or has ended. */
        SceneJoints.Made made;
        /** Why there is no joint. */
        String problem;
        int body = World.NONE;
        /** {@link World#NONE}: the world. */
        int to = World.NONE;
        JointData data;
        /** The poses at the start: this entity's, the held body's and the other one's. */
        final Pose own = new Pose();
        final Pose held = new Pose();
        final Pose other = new Pose();

        Held(int entity, Joint component) {
            this.entity = entity;
            this.component = component;
        }
    }

    /** A place in the world. */
    static final class Pose {
        final Vector3 position = new Vector3();
        final Quaternion rotation = new Quaternion();
        final Vector3 scale = new Vector3(1f, 1f, 1f);

        void read(World world, int entity) {
            world.transforms().getWorldPosition(entity, position);
            world.transforms().getWorldRotation(entity, rotation).nor();
            Physics.worldScale(world, world.get(entity, Transform.class), scale);
        }

        void set(Pose pose) {
            position.set(pose.position);
            rotation.set(pose.rotation);
            scale.set(pose.scale);
        }

        /** A point of this space, with the scale, in the world. */
        Vector3 toWorld(Vector3 point) {
            return rotation.transform(point.scl(scale)).add(position);
        }

        /** A point of the world seen from here, without the scale. */
        Vector3 toLocal(Vector3 point) {
            return turnBack(point.sub(position));
        }

        Vector3 turnBack(Vector3 direction) {
            rotation.conjugate();
            rotation.transform(direction);
            rotation.conjugate();
            return direction;
        }

        boolean finite() {
            return Physics.finite(position) && Float.isFinite(rotation.len2()) && Physics.finite(scale);
        }
    }

    private final World world;
    private final Physics physics;
    private final Family family;
    private final IntMap<Held> byEntity = new IntMap<>();
    private final Array<Held> all = new Array<>(false, 16);
    private int stamp;
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private final Vector3 axis = new Vector3();
    private final Vector3 normal = new Vector3();

    Joints(World world, Physics physics) {
        this.world = world;
        this.physics = physics;
        family = world.family(Joint.class);
    }

    /** Makes and removes joints to match the components and bodies; the bodies must have been looked at before. */
    void sync(PhysicsScene scene) {
        stamp++;
        IntArray members = family.entities();
        for (int i = 0; i < members.size; i++) {
            int entity = members.get(i);
            look(entity, world.get(entity, Joint.class), scene).stamp = stamp;
        }
        if (all.size > members.size) {
            for (int i = all.size - 1; i >= 0; i--) {
                if (all.get(i).stamp != stamp) {
                    end(all.get(i), scene);
                }
            }
        }
    }

    private Held look(int entity, Joint component, PhysicsScene scene) {
        Held held = byEntity.get(entity);
        if (held != null && held.component != component) {
            end(held, scene);
            held = null;
        }
        if (held == null) {
            held = new Held(entity, component);
            byEntity.put(entity, held);
            all.add(held);
            make(held, null, scene);
        } else if (held.made != null && held.made.gone()) {
            held.made = null;
            remake(held, scene);
        }
        return held;
    }

    private void end(Held held, PhysicsScene scene) {
        if (held.made != null) {
            scene.joints.remove(held.made);
            held.made = null;
        }
        if (held.component.held == held) {
            held.component.held = null;
        }
        byEntity.remove(held.entity);
        all.removeValue(held, true);
    }

    /** The joint from its component again; its start pose stays if it still holds the same two. */
    void refresh(int entity, PhysicsScene scene) {
        Held old = byEntity.get(entity);
        Joint component = world.isAlive(entity) ? world.get(entity, Joint.class) : null;
        if (component == null) {
            return;
        }
        if (old == null || old.component != component) {
            look(entity, component, scene);
            return;
        }
        end(old, scene);
        Held held = new Held(entity, component);
        held.stamp = stamp;
        byEntity.put(entity, held);
        all.add(held);
        make(held, old, scene);
    }

    /** One of the bodies was made anew, or is gone. */
    private void remake(Held held, PhysicsScene scene) {
        PhysicsScene.Body body = physics.bodyOf(held.body);
        PhysicsScene.Body to = held.to == World.NONE ? null : physics.bodyOf(held.to);
        if (body == null || held.to != World.NONE && to == null) {
            held.problem = "its body" + (body == null ? "" : " to hold to") + " is gone";
            return;
        }
        held.problem = neither(body, to);
        if (held.problem != null) {
            report(held);
            return;
        }
        held.made = scene.joints.add(body, to, held.data);
    }

    private void make(Held held, Held old, PhysicsScene scene) {
        held.component.held = held;
        held.problem = prepare(held);
        if (held.problem != null) {
            report(held);
            return;
        }
        boolean known = old != null && old.data != null && old.body == held.body && old.to == held.to;
        if (known) {
            held.own.set(old.own);
            held.held.set(old.held);
            held.other.set(old.other);
        } else {
            held.own.read(world, held.entity);
            held.held.read(world, held.body);
            if (held.to != World.NONE) {
                held.other.read(world, held.to);
            }
        }
        if (!held.own.finite() || !held.held.finite() || !held.other.finite()) {
            held.problem = "a Transform has a number that is not finite";
        } else {
            held.problem = frames(held);
        }
        if (held.problem != null) {
            held.data = null;
            report(held);
            return;
        }
        held.made = scene.joints.add(physics.bodyOf(held.body),
                held.to == World.NONE ? null : physics.bodyOf(held.to), held.data);
    }

    private void report(Held held) {
        LOG.error(physics.name(held.entity) + " gets no joint: " + held.problem);
    }

    /** Finds the bodies and checks the fields; returns what is wrong, or null. */
    private String prepare(Held held) {
        Joint c = held.component;
        String problem = problem(c);
        if (problem != null) {
            return problem;
        }
        if (world.get(held.entity, Transform.class) == null) {
            return "it has no Transform";
        }
        boolean own = world.get(held.entity, RigidBody.class) != null;
        if (c.body != null && own) {
            return "it has a RigidBody itself, and Joint.body names another one to hold; use only one of them";
        }
        if (c.body == null && !own) {
            return "it has no RigidBody, and Joint.body names none to hold";
        }
        held.body = own ? held.entity : named(world, held.entity, c.body);
        if (held.body == World.NONE) {
            return nothing("body", c.body, held.entity);
        }
        if (physics.bodyOf(held.body) == null) {
            return (own ? "its own body: " : "Joint.body \"" + c.body + "\" has no physics body: ")
                    + physics.why(held.body);
        }
        if (c.other != null) {
            held.to = c.other.entity(world);
            if (held.to == World.NONE) {
                return "Joint.other does not exist (any more)";
            }
        } else if (c.to != null) {
            held.to = named(world, held.entity, c.to);
            if (held.to == World.NONE) {
                return nothing("to", c.to, held.entity);
            }
        }
        PhysicsScene.Body to = null;
        if (held.to != World.NONE) {
            to = physics.bodyOf(held.to);
            if (to == null) {
                return (c.other != null ? "Joint.other, " + physics.name(held.to) + ","
                        : "Joint.to \"" + c.to + "\"") + " has no physics body: " + physics.why(held.to);
            }
            if (held.to == held.body) {
                return "it holds " + physics.name(held.to) + " to itself";
            }
        }
        return neither(physics.bodyOf(held.body), to);
    }

    private static String neither(PhysicsScene.Body body, PhysicsScene.Body to) {
        if (body.mass > 0f || to != null && to.mass > 0f) {
            return null;
        }
        return to == null ? "what it holds is not DYNAMIC, so it would not move"
                : "neither of the two bodies is DYNAMIC, so nothing would move";
    }

    private String nothing(String field, String name, int entity) {
        Level level = Level.of(world, entity);
        return "Joint." + field + " \"" + name + "\" is not in " + (level == null ? "the world" : level.asset());
    }

    /** An entity by its name in the level of another one, or in the world if that is from no level. */
    static int named(World world, int entity, String name) {
        Level level = Level.of(world, entity);
        return level == null ? world.findByName(name) : level.find(name);
    }

    /** What is wrong with the fields alone, or null. */
    static String problem(Joint c) {
        if (c.type == null) {
            return "Joint.type is null";
        }
        if (!Physics.finite(c.anchor) || !Physics.finite(c.toAnchor) || !Physics.finite(c.axis)
                || !Float.isFinite(c.min) || !Float.isFinite(c.max) || !Float.isFinite(c.friction)
                || !Float.isFinite(c.spring) || !Float.isFinite(c.damping)) {
            return "Joint has a number that is not finite";
        }
        if (c.type == Joint.Type.FIXED) {
            return null;
        }
        String limits = "Joint.min is " + c.min + " and max " + c.max;
        if (c.type == Joint.Type.DISTANCE) {
            return c.min < 0f || c.max < c.min ? limits + "; DISTANCE takes 0 or more, and max not below min" : null;
        }
        if (c.axis.len2() < 1e-12f) {
            return "Joint.axis has no length";
        }
        if (c.min > 0f || c.max < 0f) {
            return limits + "; min must be 0 or less and max 0 or more, as the start is 0";
        }
        if ((c.type == Joint.Type.HINGE || c.type == Joint.Type.SWING_TWIST) && (c.min < -180f || c.max > 180f)) {
            return limits + "; " + c.type + " takes -180 to 180 degrees";
        }
        if (c.type == Joint.Type.SWING_TWIST && !(c.swing >= 0f && c.swing <= 180f)) {
            return "Joint.swing is " + c.swing + " and must be 0 to 180 degrees";
        }
        if (c.friction < 0f) {
            return "Joint.friction is " + c.friction + " and must be 0 or more";
        }
        if (c.spring < 0f || c.damping < 0f) {
            return "Joint.spring is " + c.spring + " and damping " + c.damping + "; both must be 0 or more";
        }
        return null;
    }

    /** Works out where the joint sits on both sides from the poses at the start. */
    private String frames(Held held) {
        Joint c = held.component;
        JointData d = new JointData();
        d.kind = c.type.ordinal();
        held.own.toWorld(a.set(c.anchor));
        b.set(a);
        if (c.type == Joint.Type.DISTANCE) {
            (held.to == World.NONE ? held.own : held.other).toWorld(b.set(c.toAnchor));
        }
        direction(c, held.own, axis);
        across(axis, normal);
        d.point2.set(held.held.toLocal(a));
        d.axis2.set(held.held.turnBack(new Vector3(axis)));
        d.normal2.set(held.held.turnBack(new Vector3(normal)));
        d.point1.set(b);
        d.axis1.set(axis);
        d.normal1.set(normal);
        if (held.to != World.NONE) {
            held.other.toLocal(d.point1);
            held.other.turnBack(d.axis1);
            held.other.turnBack(d.normal1);
        }
        d.limited = c.min != 0f || c.max != 0f;
        float unit = c.type == Joint.Type.HINGE || c.type == Joint.Type.SWING_TWIST ? MathUtils.degreesToRadians : 1f;
        d.swing = c.swing * MathUtils.degreesToRadians;
        d.min = c.min * unit;
        d.max = c.max * unit;
        if (c.type == Joint.Type.DISTANCE && !d.limited) {
            d.min = held.own.toWorld(new Vector3(c.anchor)).dst(b);
            d.max = d.min;
            if (d.min < 0.001f) {
                return "Joint.anchor and toAnchor are at the same place, so DISTANCE has none to keep; set max";
            }
        }
        d.friction = c.friction;
        d.spring = c.type == Joint.Type.HINGE || c.type == Joint.Type.SLIDER ? c.spring : 0f;
        d.damping = c.damping;
        d.collide = c.collide;
        held.data = d;
        return null;
    }

    /** The axis in the world; any for the types without one. */
    static void direction(Joint c, Pose own, Vector3 out) {
        out.set(c.type == Joint.Type.HINGE || c.type == Joint.Type.SLIDER || c.type == Joint.Type.SWING_TWIST ? c.axis
                : Vector3.Y);
        own.rotation.transform(out).nor();
    }

    /** A direction at a right angle to this one. */
    static void across(Vector3 axis, Vector3 out) {
        out.set(Math.abs(axis.y) < 0.9f ? Vector3.Y : Vector3.X);
        out.crs(axis).nor();
    }

    /** For {@link Physics#getJointPosition}. */
    float position(int entity, PhysicsScene scene) {
        Joint component = world.isAlive(entity) ? world.get(entity, Joint.class) : null;
        if (component == null) {
            throw new IllegalArgumentException("getJointPosition(): " + physics.name(entity) + " has no Joint");
        }
        Held held = look(entity, component, scene);
        if (held.made == null) {
            throw new IllegalArgumentException("getJointPosition(): " + physics.name(entity) + " has no joint: "
                    + held.problem);
        }
        held.stamp = stamp;
        float position = scene.joints.position(held.made);
        return held.data.kind == JointData.HINGE ? position * MathUtils.radiansToDegrees : position;
    }

}
