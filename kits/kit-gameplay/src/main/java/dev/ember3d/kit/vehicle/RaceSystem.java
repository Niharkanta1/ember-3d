package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/**
 * A race on a {@link Track} (F3-139): counts down, counts laps and times, and knows who is in which place. The track is
 * divided into parts of 40 to 80 m; a lap counts when all of them were entered in order, so nothing is won by turning
 * round at the line or by cutting off more than a part.
 *
 * <pre>{@code
 * RaceSystem race = new RaceSystem(world(), Track.read(world(), "track"), context.events());
 * world().addSystem(race);
 * race.start(3, 3f);          // three laps, after three seconds
 * context.events().on(RaceFinished.class, e -> show(e.car(), e.place(), e.time()));
 * }</pre>
 *
 * Whoever has a {@link Racer} and a {@link VehicleControl} takes part. Before the start and in the countdown their cars
 * are {@link VehicleControl#held}. Put them behind the line. Add it before the systems that drive.
 */
@PublicApi
public final class RaceSystem extends EntitySystem {

    /** What the race is doing. */
    public enum State { WAITING, COUNTDOWN, RUNNING, OVER }

    private static final float PART = 80f;
    private static final int LEAST_PARTS = 6;
    /** Metres a second against the track's way that count as the wrong way. */
    private static final float BACKWARDS = 3f;
    private static final float APART = 5f;

    private final Track track;
    private final EventBus events;
    private final int parts;
    private final float part;
    private final IntArray order = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 other = new Vector3();
    private State state = State.WAITING;
    private int laps = 1;
    private int finished;
    private float countdown;
    private float step;

    public RaceSystem(World world, Track track, EventBus events) {
        super(Phase.FIXED, world.family(Racer.class, VehicleControl.class, Transform.class));
        this.track = Objects.requireNonNull(track, "track");
        this.events = Objects.requireNonNull(events, "events");
        parts = Math.max(LEAST_PARTS, (int) Math.ceil(track.length() / PART));
        part = track.length() / parts;
    }

    public Track track() {
        return track;
    }

    public State state() {
        return state;
    }

    public int laps() {
        return laps;
    }

    /** Seconds until the start, while it counts down. */
    public float countdown() {
        return state == State.COUNTDOWN ? countdown : 0f;
    }

    /** Whoever takes part, the first one first. Do not change it. */
    public IntArray order() {
        return order;
    }

    /** Begins anew, wherever the cars stand. */
    public void start(int laps, float countdown) {
        if (laps < 1 || !(countdown >= 0f)) {
            throw new IllegalArgumentException("A race needs 1 lap or more and 0 or more seconds (was " + laps + " laps, "
                    + countdown + " s)");
        }
        this.laps = laps;
        this.countdown = countdown;
        finished = 0;
        order.clear();
        state = State.COUNTDOWN;
        IntArray cars = family().entities();
        for (int i = 0; i < cars.size; i++) {
            int e = cars.get(i);
            Racer r = world().get(e, Racer.class);
            world().transforms().getWorldPosition(e, at);
            r.distance = track.nearest(at);
            r.next = 0;
            r.lap = 0;
            r.time = 0f;
            r.lapTime = 0f;
            r.lastLap = 0f;
            r.bestLap = 0f;
            r.back = 0f;
            r.finished = false;
            r.wrongWay = false;
            r.cut = false;
            r.progress = track.way(0f, r.distance);
            order.add(e);
            hold(e, true);
        }
        sort();
    }

    @Override
    protected void process(int entity, float delta) {
        step = delta;   // all at once, in end()
    }

    @Override
    protected void end() {
        race(step);
        step = 0f;
    }

    private void race(float delta) {
        if (state == State.WAITING) {
            return;
        }
        boolean goes = state != State.COUNTDOWN;
        if (state == State.COUNTDOWN) {
            countdown -= delta;
            if (countdown <= 0f) {
                state = State.RUNNING;
                for (int i = 0; i < order.size; i++) {
                    hold(order.get(i), false);
                }
                events.queue(new RaceStarted(laps));
            }
        }
        for (int i = order.size - 1; i >= 0; i--) {
            int car = order.get(i);
            if (!world().isAlive(car) || !world().has(car, Racer.class)) {
                order.removeIndex(i);
            } else {
                follow(car, goes ? delta : 0f);
            }
        }
        sort();
        if (order.size > 0 && finished >= order.size) {
            state = State.OVER;
        }
    }

    private void hold(int car, boolean held) {
        if (world().isAlive(car) && world().has(car, VehicleControl.class)) {
            world().get(car, VehicleControl.class).held = held;
        }
    }

    private void follow(int car, float delta) {
        Racer r = world().get(car, Racer.class);
        world().transforms().getWorldPosition(car, at);
        float before = r.distance;
        r.distance = track.nearest(at, before);
        r.side = track.side(at, r.distance);
        r.off = Math.abs(r.side) > track.halfWidth(r.distance);
        if (delta == 0f) {
            return;
        }
        float went = track.way(before, r.distance) / delta;
        r.back = went < -BACKWARDS ? r.back + delta : went > 0f ? 0f : r.back;
        if (r.wrongWay != r.back > 1f) {
            r.wrongWay = !r.wrongWay;
            events.queue(new WrongWay(car, r.wrongWay));
        }
        if (r.finished) {
            return;
        }
        r.time += delta;
        r.lapTime += delta;
        int in = Math.min(parts - 1, (int) (r.distance / part));
        if (in == r.next % parts) {
            enter(car, r);
        }
        if (r.finished) {
            return;
        }
        int last = r.next - 1;
        int ahead = Math.floorMod(in - last, parts);
        r.cut = r.next > 0 && ahead > 1 && ahead < parts / 2;
        r.progress = r.next == 0 ? track.way(0f, r.distance)
                : last * part + (ahead == 0 ? r.distance - in * part : 0f);
    }

    private void enter(int car, Racer r) {
        boolean line = r.next % parts == 0;
        r.next++;
        if (!line) {
            return;
        }
        if (r.lap > 0) {
            r.lastLap = r.lapTime;
            r.bestLap = r.bestLap == 0f ? r.lapTime : Math.min(r.bestLap, r.lapTime);
            events.queue(new LapDone(car, r.lap, r.lapTime));
        }
        r.lapTime = r.lap == 0 ? r.lapTime : 0f;
        if (r.lap == laps) {
            r.finished = true;
            r.place = ++finished;
            r.progress = laps * track.length();
            events.queue(new RaceFinished(car, r.place, r.time));
        } else {
            r.lap++;
        }
    }

    /** By place; few change theirs from step to step. */
    private void sort() {
        for (int i = 1; i < order.size; i++) {
            int car = order.get(i);
            int k = i - 1;
            while (k >= 0 && before(car, order.get(k))) {
                order.set(k + 1, order.get(k));
                k--;
            }
            order.set(k + 1, car);
        }
        for (int i = 0; i < order.size; i++) {
            world().get(order.get(i), Racer.class).place = i + 1;
        }
    }

    private boolean before(int a, int b) {
        Racer one = world().get(a, Racer.class);
        Racer two = world().get(b, Racer.class);
        if (one.finished != two.finished) {
            return one.finished;
        }
        return one.finished ? one.place < two.place : one.progress > two.progress;
    }

    /** The distance where something counts again for someone who has {@link Racer#cut} a part off. */
    public float owed(int car) {
        return world().get(car, Racer.class).next % parts * part;
    }

    /**
     * Puts a car back onto the track where it left it, along its way and standing still. Nearby cars are avoided. After
     * a short cut it goes to where the cut began.
     */
    public void putBack(int car) {
        Racer r = world().get(car, Racer.class);
        float from = r.cut ? owed(car) - part * 0.1f : r.distance;
        float half = track.halfWidth(from) * 0.5f;
        for (int tries = 0; tries < 30; tries++) {
            float distance = from - tries / 3 * APART * 1.5f;
            float side = tries % 3 == 0 ? 0f : tries % 3 == 1 ? half : -half;
            track.at(distance, side, at);
            if (free(car) || tries == 29) {
                Transform t = world().get(car, Transform.class);
                t.setRotation(track.yaw(distance), 0f, 0f);
                t.teleport(at.x, at.y + 0.2f, at.z);
                r.distance = track.wrap(distance);
                r.back = 0f;
                if (world().has(car, Vehicle.class)) {
                    world().get(car, Vehicle.class).stop = true;
                }
                return;
            }
        }
    }

    /** Whether no other car is at {@link #at}. */
    private boolean free(int car) {
        for (int i = 0; i < order.size; i++) {
            int each = order.get(i);
            if (each != car && world().isAlive(each)
                    && world().transforms().getWorldPosition(each, other).dst2(at) < APART * APART) {
                return false;
            }
        }
        return true;
    }
}
