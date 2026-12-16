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
import dev.ember3d.event.EventBus;
import dev.ember3d.scene3d.Level;

/**
 * The {@link PathMover}s of a {@link Physics} (F3-063). Each has a timetable: the place follows from the time alone, so
 * nothing adds up, and stopping is only a matter of how fast the time goes.
 */
final class Movers {

    private static final Log LOG = Log.get("physics");

    /** A stop of a way. */
    static final class Stop {
        final Vector3 position = new Vector3();
        final Quaternion rotation = new Quaternion();
        float wait;
        /** The order it was given, and the entity; for messages. */
        int order;
        int entity = World.NONE;
    }

    /** The way from one stop to the next: waiting at the first, starting, going, stopping. */
    private static final class Leg {
        Stop from;
        Stop to;
        /** The number of the stop it ends at. */
        int arrives;
        /** When the waiting and the moving begin, and when it arrives. */
        double begins;
        double leaves;
        double ends;
        float length;
        /** Seconds to reach the top speed, and that speed. */
        float rise;
        float top;

        /** How far along it is, in metres. */
        float way(double time, float acceleration) {
            float t = (float) Math.max(0.0, time - leaves);
            float left = (float) (ends - time);
            if (left <= 0f) {
                return length;
            }
            if (t < rise) {
                return 0.5f * acceleration * t * t;
            }
            if (left < rise) {
                return length - 0.5f * acceleration * left * left;
            }
            return 0.5f * acceleration * rise * rise + top * (t - rise);
        }

    }

    /** One component's way. */
    static final class Route {
        final int entity;
        final PathMover component;
        int stamp;
        /** Why it does not move. */
        String problem;
        /** The start first. */
        final Array<Stop> stops = new Array<>();
        private final Array<Leg> legs = new Array<>();
        /** Seconds for the way and back; 0 for a wheel. */
        private double total;
        private boolean once;
        private boolean onCall;
        private boolean turn;
        private float speed;
        private float acceleration;
        /** Radians a second around {@link #spinAxis}; 0 without. */
        private float spin;
        private final Vector3 spinAxis = new Vector3();
        /** The exact time, and what the component was given of it. */
        private double time;
        /** When the round it is in began; stays 0 without a spin, as whole rounds are taken off the time then. */
        private double round;
        private float told;
        /** How fast the time goes: 1 as it should, 0 stands. */
        private float rate;
        /** Metres per second in the last step. */
        private float going;
        private int leg;
        private boolean placed;

        Route(int entity, PathMover component) {
            this.entity = entity;
            this.component = component;
        }
    }

    private final World world;
    private final Physics physics;
    /** Null: nothing is reported. */
    private final EventBus events;
    private final Family family;
    private final Family points;
    private final IntMap<Route> byEntity = new IntMap<>();
    private final Array<Route> all = new Array<>(false, 16);
    private int stamp;
    private final Vector3 position = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Quaternion turned = new Quaternion();

    Movers(World world, Physics physics, EventBus events) {
        this.world = world;
        this.physics = physics;
        this.events = events;
        family = world.family(PathMover.class);
        points = world.family(PathPoint.class, Transform.class);
    }

    /** Makes and removes ways to match the components. */
    void sync() {
        stamp++;
        IntArray members = family.entities();
        for (int i = 0; i < members.size; i++) {
            int entity = members.get(i);
            PathMover component = world.get(entity, PathMover.class);
            Route route = byEntity.get(entity);
            if (route != null && route.component != component) {
                end(route);
                route = null;
            }
            if (route == null) {
                route = make(entity, component, null);
            }
            route.stamp = stamp;
        }
        if (all.size > members.size) {
            for (int i = all.size - 1; i >= 0; i--) {
                if (all.get(i).stamp != stamp) {
                    end(all.get(i));
                }
            }
        }
    }

    private void end(Route route) {
        if (route.component.route == route) {
            route.component.route = null;
        }
        byEntity.remove(route.entity);
        all.removeValue(route, true);
    }

    /** The way from its component again, from the same start and at the same time. */
    void refresh(int entity) {
        PathMover component = world.isAlive(entity) ? world.get(entity, PathMover.class) : null;
        if (component == null) {
            return;
        }
        Route old = byEntity.get(entity);
        if (old != null) {
            end(old);
        }
        make(entity, component, old != null && old.component == component && old.stops.size > 0 ? old : null)
                .stamp = stamp;
    }

    private Route make(int entity, PathMover c, Route old) {
        Route route = new Route(entity, c);
        c.route = route;
        byEntity.put(entity, route);
        all.add(route);
        route.problem = fixedBody(entity);
        if (route.problem == null) {
            Stop start = new Stop();
            if (old != null) {
                start.position.set(old.stops.first().position);
                start.rotation.set(old.stops.first().rotation);
            } else {
                start(world, entity, start);
            }
            route.stops.add(start);
            route.problem = read(world, points, physics, entity, c, route.stops);
        }
        if (route.problem != null) {
            LOG.error(physics.name(entity) + " does not move: " + route.problem);
            return route;
        }
        route.once = c.mode == PathMover.Mode.ONCE;
        route.onCall = c.onCall;
        route.turn = c.turn;
        route.speed = c.speed;
        route.acceleration = c.acceleration;
        route.spin = c.spin.len() * MathUtils.degreesToRadians;
        route.spinAxis.set(c.spin).nor();
        if (route.stops.size > 1) {
            plan(route, c.mode);
        }
        route.time = c.time;
        route.told = c.time;
        route.placed = c.time == 0f;
        if (old != null) {
            route.rate = old.rate;
            route.going = old.going;
            if (old.told == c.time) {
                route.time = old.time;
                route.round = old.round;
            }
            route.placed = false;
        }
        return route;
    }

    private String fixedBody(int entity) {
        RigidBody body = world.get(entity, RigidBody.class);
        if (body == null || world.get(entity, Transform.class) == null) {
            return "PathMover needs a RigidBody of type KINEMATIC and a Transform, and it has no "
                    + (body == null ? "RigidBody" : "Transform");
        }
        return body.type == RigidBody.Type.KINEMATIC ? null
                : "PathMover needs RigidBody.type KINEMATIC, not " + body.type;
    }

    // ---- the way, also for drawing --------------------------------------------------------------------------------

    static void start(World world, int entity, Stop out) {
        world.transforms().getWorldPosition(entity, out.position);
        world.transforms().getWorldRotation(entity, out.rotation).nor();
    }

    /**
     * Adds the stops after the start, which is in the list already; returns what is wrong with the component, or null.
     */
    static String read(World world, Family points, Physics physics, int entity, PathMover c, Array<Stop> stops) {
        if (c.mode == null) {
            return "PathMover.mode is null";
        }
        Stop start = stops.first();
        if (!Physics.finite(start.position) || !Float.isFinite(start.rotation.len2())) {
            return "its Transform has a number that is not finite";
        }
        if (!Physics.finite(c.by) || !Physics.finite(c.spin) || !Float.isFinite(c.wait) || !Float.isFinite(c.time)) {
            return "PathMover has a number that is not finite";
        }
        if (!(c.speed > 0f) || !(c.acceleration > 0f) || !Float.isFinite(c.speed)
                || !Float.isFinite(c.acceleration)) {
            return "PathMover.speed is " + c.speed + " and acceleration " + c.acceleration + "; both must be above 0";
        }
        if (c.wait < 0f || c.time < 0f) {
            return "PathMover.wait is " + c.wait + " and time " + c.time + "; both must be 0 or more";
        }
        start.wait = c.wait;
        if (c.path == null) {
            if (c.by.isZero() && c.spin.isZero()) {
                return "PathMover has no by, no path and no spin";
            }
            if (!c.by.isZero()) {
                Stop end = new Stop();
                start.rotation.transform(end.position.set(c.by)).add(start.position);
                end.rotation.set(start.rotation);
                end.wait = c.wait;
                stops.add(end);
            }
            return null;
        }
        Level level = Level.of(world, entity);
        IntArray members = points.entities();
        for (int i = 0; i < members.size; i++) {
            int at = members.get(i);
            PathPoint point = world.get(at, PathPoint.class);
            if (!c.path.equals(point.path) || physics != null && Level.of(world, at) != level) {
                continue;   // the editor loads the objects of a map one at a time, so there the whole world counts
            }
            Stop stop = new Stop();
            start(world, at, stop);
            if (!Physics.finite(stop.position) || !Float.isFinite(stop.rotation.len2())) {
                return Physics.name(world, at) + " has a Transform with a number that is not finite";
            }
            stop.wait = point.wait >= 0f ? point.wait : c.wait;
            stop.order = point.order;
            stop.entity = at;
            int where = stops.size;
            while (where > 1 && stops.get(where - 1).order > stop.order) {
                where--;
            }
            if (where > 1 && stops.get(where - 1).order == stop.order) {
                return "two points of the path \"" + c.path + "\" have PathPoint.order " + stop.order + ": "
                        + Physics.name(world, stops.get(where - 1).entity) + " and " + Physics.name(world, at);
            }
            stops.insert(where, stop);
        }
        if (stops.size == 1) {
            return "no PathPoint with path \"" + c.path + "\" is in "
                    + (level == null || physics == null ? "the world" : level.asset());
        }
        return null;
    }

    private static void plan(Route route, PathMover.Mode mode) {
        int last = route.stops.size - 1;
        for (int i = 0; i < last; i++) {
            leg(route, i, i + 1);
        }
        if (mode == PathMover.Mode.LOOP) {
            leg(route, last, 0);
        } else if (mode == PathMover.Mode.BACK_AND_FORTH) {
            for (int i = last; i > 0; i--) {
                leg(route, i, i - 1);
            }
        }
    }

    private static void leg(Route route, int from, int to) {
        Leg leg = new Leg();
        leg.from = route.stops.get(from);
        leg.to = route.stops.get(to);
        leg.arrives = to;
        leg.length = leg.from.position.dst(leg.to.position);
        if (route.turn) {
            float dot = Math.min(1f, Math.abs(leg.from.rotation.dot(leg.to.rotation)));
            leg.length = Math.max(leg.length, 2f * (float) Math.acos(dot));
        }
        float a = route.acceleration;
        leg.top = Math.min(route.speed, (float) Math.sqrt(leg.length * a));
        leg.rise = leg.top / a;
        double takes = leg.top > 0f ? 2.0 * leg.rise + Math.max(0.0, leg.length - leg.top * leg.rise) / leg.top : 0.0;
        leg.begins = route.total;
        leg.leaves = leg.begins + (route.onCall ? 0f : leg.from.wait);
        leg.ends = leg.leaves + takes;
        route.total = leg.ends;
        route.legs.add(leg);
    }

    // ---- moving -------------------------------------------------------------------------------------------------

    /** Writes the place each has after {@code delta} seconds into its Transform. */
    void move(float delta) {
        for (int i = 0; i < all.size; i++) {
            Route route = all.get(i);
            if (route.problem == null) {
                move(route, delta);
            }
        }
    }

    private void move(Route route, float delta) {
        PathMover c = route.component;
        if (c.time != route.told) {
            route.told = c.time;
            if (Float.isFinite(c.time) && c.time >= 0f) {
                route.time = c.time;
                route.placed = false;
            }
        }
        if (!route.placed) {
            route.placed = true;
            wrap(route);
            place(route, true);
        }
        float before = route.rate;
        Leg leg = legAt(route);
        double at = route.time - route.round;
        // What the timetable wants in this step; the way to it and from it must be as gentle as the timetable itself.
        float way = leg == null ? 0f : leg.way(at, route.acceleration);
        float speed = leg == null ? 0f : (leg.way(at + delta, route.acceleration) - way) / delta;
        float most = route.acceleration * delta;
        if (speed > 0f) {
            float now = Math.max(0f, route.going + (c.running ? most : -most));
            route.rate = Math.min(1f, now / speed);
        } else {
            route.rate = c.running ? 1f : 0f;
        }
        if (route.spin > 0f) {   // the turning must not start or stop at once either
            float change = most / route.speed;
            route.rate = MathUtils.clamp(route.rate, before - change, before + change);
        }
        if (route.rate <= 0f) {
            route.going = 0f;
            return;
        }
        double old = route.time;
        route.time += (double) route.rate * delta;
        arrive(route, old);
        place(route, false);
        Leg now = legAt(route);
        if (now != null) {
            route.going = (now.way(route.time - route.round, route.acceleration) - (now == leg ? way : 0f)) / delta;
        }
        route.told = (float) route.time;
        c.time = route.told;
    }

    /** Reports the stops passed since {@code old}, ends the round, and holds at a stop when on call. */
    private void arrive(Route route, double old) {
        if (route.legs.isEmpty()) {
            wrap(route);
            return;
        }
        double from = old - route.round;
        for (int round = 0; round < 1000; round++) {   // a way of no length would go on for ever
            for (int i = 0; i < route.legs.size; i++) {
                Leg leg = route.legs.get(i);
                if (leg.ends <= from || leg.ends > route.time - route.round) {
                    continue;
                }
                if (events != null) {
                    events.queue(new PathMoverArrived(route.entity, leg.arrives));
                }
                if (route.onCall) {
                    route.component.running = false;
                    route.time = route.round + leg.ends;
                    if (i == route.legs.size - 1 && !route.once) {
                        nextRound(route);
                    }
                    return;
                }
            }
            if (route.once) {
                if (route.spin == 0f) {
                    route.time = Math.min(route.time, route.total);
                }
                return;
            }
            if (route.time - route.round < route.total || !(route.total > 0.0)) {
                return;
            }
            nextRound(route);
            from = 0.0;
        }
    }

    private static void nextRound(Route route) {
        if (route.spin > 0f) {
            route.round += route.total;   // the time gives the turning too, so it must go on
        } else {
            route.time -= route.total;
        }
    }

    /** Takes whole rounds off a time that was set, or of a wheel's. */
    private static void wrap(Route route) {
        route.round = 0.0;
        if (!route.legs.isEmpty()) {
            if (route.once || !(route.total > 0.0)) {
                return;
            }
            if (route.spin > 0f) {
                route.round = Math.floor(route.time / route.total) * route.total;
            } else {
                route.time %= route.total;
            }
        } else if (route.spin > 0f) {
            route.time %= MathUtils.PI2 / route.spin;
        }
    }

    private static Leg legAt(Route route) {
        int size = route.legs.size;
        if (size == 0) {
            return null;
        }
        double time = route.time - route.round;
        if (route.leg >= size || route.legs.get(route.leg).begins > time) {
            route.leg = 0;
        }
        while (route.leg < size - 1 && route.legs.get(route.leg).ends <= time) {
            route.leg++;
        }
        return route.legs.get(route.leg);
    }

    private void place(Route route, boolean jump) {
        Stop start = route.stops.first();
        Leg leg = legAt(route);
        if (leg == null) {
            position.set(start.position);
            rotation.set(start.rotation);
        } else {
            float share = leg.length > 0f ? leg.way(route.time - route.round, route.acceleration) / leg.length : 1f;
            position.set(leg.from.position).lerp(leg.to.position, share);
            rotation.set(route.turn ? leg.from.rotation : start.rotation);
            if (route.turn) {
                rotation.slerp(leg.to.rotation, share).nor();
            }
        }
        if (route.spin > 0f) {
            double angle = route.time * route.spin % MathUtils.PI2;
            rotation.mul(turned.setFromAxisRad(route.spinAxis, (float) angle)).nor();
        }
        Transform t = world.get(route.entity, Transform.class);
        if (t == null) {
            return;
        }
        if (t.getParent() == World.NONE) {
            t.position.set(position);
            t.rotation.set(rotation);
        } else {
            world.transforms().setWorldPosition(route.entity, position.x, position.y, position.z);
            world.transforms().setWorldRotation(route.entity, rotation);
        }
        if (jump) {
            t.skipInterpolation();
        }
    }
}
