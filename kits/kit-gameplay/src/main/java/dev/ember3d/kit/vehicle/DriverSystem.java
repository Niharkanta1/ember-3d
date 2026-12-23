package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Drives every car with a {@link Driver} along the track of a race (F3-140). Each looks as far ahead as it needs to
 * stop, slows down for the bends there, cuts them, goes round slower cars, and gets itself free. Add it after the
 * {@link RaceSystem} and before {@code VehicleSystem}.
 */
@PublicApi
public final class DriverSystem extends EntitySystem {

    private static final float GRAVITY = 9.81f;
    /** Metres between the places ahead at which it looks for bends. */
    private static final float LOOK = 5f;
    /** Metres from axle to axle, for how far to steer. */
    private static final float AXLES = 2.5f;
    /** Metres that two cars side by side need from middle to middle. */
    private static final float BESIDE = 2.6f;
    /** From this bend on it counts as one; 1 over metres. */
    private static final float BENDS = 0.004f;
    /** Metres a second across the track. */
    private static final float ACROSS = 4f;
    private static final float STUCK = 2f;
    private static final float FREEING = 1.6f;
    private static final float GIVES_UP = 6f;
    /** Metres that count as going on. */
    private static final float ON = 4f;
    /** Metres of lead at which {@link Driver#keepUp} does all it can. */
    private static final float LEAD = 120f;

    private final RaceSystem race;
    private final Track track;
    private final Family people;
    private final IntArray children = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 aim = new Vector3();
    private final Vector3 ahead = new Vector3();
    private float around;
    private int starts;
    private RaceSystem.State before = RaceSystem.State.WAITING;

    public DriverSystem(World world, RaceSystem race) {
        super(Phase.FIXED, world.family(Driver.class, Racer.class, Vehicle.class, VehicleControl.class,
                Transform.class));
        this.race = Objects.requireNonNull(race, "race");
        this.track = race.track();
        this.people = world.family(PlayerDriver.class, Racer.class);
    }

    @Override
    protected void begin() {
        if (race.state() == RaceSystem.State.COUNTDOWN && before != RaceSystem.State.COUNTDOWN) {
            starts++;
        }
        before = race.state();
    }

    @Override
    protected void process(int car, float delta) {
        Driver d = world().get(car, Driver.class);
        if (!d.enabled || race.state() == RaceSystem.State.WAITING) {
            return;
        }
        Racer r = world().get(car, Racer.class);
        Vehicle v = world().get(car, Vehicle.class);
        VehicleControl c = world().get(car, VehicleControl.class);
        c.clear();
        if (d.race != starts) {
            begin(car, d, r);
        }
        if (race.state() == RaceSystem.State.COUNTDOWN) {
            return;
        }
        d.waited += delta;
        if (d.waited < MathUtils.lerp(0.6f, 0.08f, d.skill)) {
            return;
        }
        if (free(car, d, r, v, c, delta)) {
            return;
        }
        float speed = Math.max(0f, v.speed);
        float grip = d.tyres * GRAVITY * MathUtils.lerp(0.5f, 0.82f, d.skill) * (1f + keep(r, d) * 0.15f);
        float wants = Math.min(bends(r, v, grip, speed), v.topSpeed * MathUtils.lerp(0.8f, 1f, d.skill))
                * (1f + Math.min(0f, keep(r, d)) * 0.3f);
        if (r.finished) {
            wants = Math.min(wants, v.topSpeed * 0.4f);
        }
        float side = line(d, r, speed);
        wants = others(car, r, speed, side, wants);
        side = around;
        d.line += MathUtils.clamp(side - d.line, -ACROSS * delta, ACROSS * delta);
        d.wants = wants;
        steer(car, d, r, v, c, speed);
        float more = wants - v.speed;
        if (more >= 0f) {
            c.throttle = MathUtils.clamp(more * 0.6f, 0f, 1f);
            if (Math.abs(v.drift) > 14f) {
                c.throttle *= 0.4f;
            }
        } else if (more < -0.7f && v.speed > 1f) {
            c.brake = MathUtils.clamp(-more * 0.3f, 0f, 1f);
        }
    }

    private void begin(int car, Driver d, Racer r) {
        d.race = starts;
        d.waited = 0f;
        d.helped = 0;
        d.stuck = 0f;
        d.free = 0f;
        d.freeing = false;
        d.line = r.side;
        d.best = -Float.MAX_VALUE;
        children.clear();
        world().transforms().getChildren(car, children);
        float grip = 0f;
        int wheels = 0;
        for (int i = 0; i < children.size; i++) {
            Wheel w = world().get(children.get(i), Wheel.class);
            if (w != null) {
                grip += w.grip;
                wheels++;
            }
        }
        d.tyres = wheels == 0 ? 1f : grip / wheels;
    }

    /** Below 0: is ahead of the person and lets them come; above 0: has to hurry. */
    private float keep(Racer r, Driver d) {
        IntArray who = people.entities();
        if (d.keepUp <= 0f || who.isEmpty()) {
            return 0f;
        }
        float lead = r.progress - world().get(who.get(0), Racer.class).progress;
        return -MathUtils.clamp(lead / LEAD, -1f, 1f) * d.keepUp;
    }

    /** The speed that all bends within the way to stop allow. */
    private float bends(Racer r, Vehicle v, float grip, float speed) {
        float slower = Math.min(v.brakes, grip) * 0.7f;
        float stop = speed * speed / (2f * slower) + 2f * LOOK;
        float wants = v.topSpeed * 1.1f;
        for (float d = 0f; d <= stop; d += LOOK) {
            float bend = Math.abs(track.bend(r.distance + d));
            if (bend < BENDS) {
                continue;
            }
            float there = (float) Math.sqrt(grip / bend);
            wants = Math.min(wants, (float) Math.sqrt(there * there + 2f * slower * Math.max(0f, d - LOOK)));
        }
        return wants;
    }

    /** Metres from the middle where it wants to be: inside in a bend, outside before one. */
    private float line(Driver d, Racer r, float speed) {
        float half = Math.max(0f, track.halfWidth(r.distance) - 1.6f);
        float near = track.bend(r.distance + 4f + speed * 0.35f);
        float side = d.side * 0.5f;
        if (Math.abs(near) > BENDS) {
            side += Math.signum(near) * 0.75f;
        } else {
            float far = track.bend(r.distance + 10f + speed * 1.3f);
            side -= Math.abs(far) > 2f * BENDS ? Math.signum(far) * 0.6f : 0f;
        }
        return MathUtils.clamp(side, -1f, 1f) * half;
    }

    /** Looks for cars ahead: {@link #around} says where to pass, and the speed is that of the car where one cannot. */
    private float others(int car, Racer r, float speed, float side, float wants) {
        around = side;
        float half = Math.max(0f, track.halfWidth(r.distance) - 1.2f);
        IntArray all = race.order();
        for (int i = 0; i < all.size; i++) {
            int each = all.get(i);
            if (each == car || !world().isAlive(each)) {
                continue;
            }
            Racer o = world().get(each, Racer.class);
            Vehicle ov = world().get(each, Vehicle.class);
            float gap = track.way(r.distance, o.distance);
            float theirs = ov == null ? 0f : ov.speed;
            if (gap < -3f || gap > 7f + Math.max(0f, speed - theirs) * 1.6f) {
                continue;
            }
            if (gap < 4.5f) {          // beside: keep off, and do not cut in
                if (Math.abs(o.side - around) < BESIDE && Math.abs(o.side - r.side) > 0.3f) {
                    around = o.side + Math.signum(r.side - o.side) * BESIDE;
                }
                if (Math.abs(o.side - r.side) > 1.8f) {
                    around = MathUtils.clamp(around, -half, half);
                    continue;
                }
            }
            if (Math.abs(o.side - r.side) >= BESIDE && Math.abs(o.side - around) >= BESIDE) {
                continue;
            }
            float left = o.side - BESIDE;
            float right = o.side + BESIDE;
            boolean leftFree = left >= -half;
            boolean rightFree = right <= half;
            if (leftFree || rightFree) {
                boolean goLeft = leftFree && (!rightFree || Math.abs(left - r.side) <= Math.abs(right - r.side));
                around = goLeft ? left : right;
            }
            if (gap > 0f && Math.abs(o.side - r.side) < 2f && gap < 6.5f + (speed - theirs) * 0.5f) {
                wants = Math.min(wants, Math.max(3f, theirs + (gap - 6f) * 0.8f));
            }
        }
        around = MathUtils.clamp(around, -half, half);
        return wants;
    }

    private void steer(int car, Driver d, Racer r, Vehicle v, VehicleControl c, float speed) {
        float far = 6f + speed * 0.42f;
        track.at(r.distance + far, d.line, aim);
        turn(car, v, c, 1f);
    }

    /** Steers so that a circle through the car ends at {@link #aim}. */
    private void turn(int car, Vehicle v, VehicleControl c, float way) {
        Transform t = world().get(car, Transform.class);
        aim.sub(t.position);
        t.getForward(ahead);
        float along = aim.x * ahead.x + aim.z * ahead.z;
        float right = aim.z * ahead.x - aim.x * ahead.z;
        float far = Math.max(1f, along * along + right * right);
        float angle = along < 0f ? Math.signum(right) * 90f
                : (float) Math.toDegrees(Math.atan(2f * AXLES * right / far));
        float most = MathUtils.lerp(v.steer, v.steerFast, Math.min(1f, Math.abs(v.speed) / v.topSpeed));
        c.steer = MathUtils.clamp(angle / most, -1f, 1f) * way;
    }

    /** Drives back when it does not go on, and asks for help when that does not do; true while it is busy with that. */
    private boolean free(int car, Driver d, Racer r, Vehicle v, VehicleControl c, float delta) {
        if (r.progress > d.best + ON || r.finished) {
            d.best = r.progress;
            d.stuck = 0f;
            if (r.finished) {
                d.freeing = false;
                return false;
            }
        }
        d.stuck += delta;
        if (d.stuck > GIVES_UP) {
            race.putBack(car);
            d.helped++;
            d.stuck = 0f;
            d.free = 0f;
            d.freeing = false;
            d.best = -Float.MAX_VALUE;
            d.line = 0f;
            return true;
        }
        if (d.freeing) {
            d.free += delta;
            if (d.free < FREEING) {
                track.at(r.distance + 8f, 0f, aim);
                turn(car, v, c, -1f);
                c.brake = 1f;
                return true;
            }
            d.freeing = false;
            d.free = -STUCK;
        } else if (Math.abs(v.speed) < 1f && d.waited > 2f) {
            d.free += delta;
            if (d.free > STUCK / 2f) {
                d.freeing = true;
                d.free = 0f;
            }
        } else if (d.free > 0f) {
            d.free = 0f;
        }
        return false;
    }
}
