package dev.ember3d.kit.vehicle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Laps, places and the way back (F3-139, criteria 1 to 3); cars are moved by hand. */
class RaceTest {

    private static final float STEP = 1f / 60f;

    private final World world = TrackTest.ring(12);
    private final Track track = Track.read(world, "track");
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final RaceSystem race = new RaceSystem(world, track, events);
    private final TimeState time = new TimeState(STEP);
    private final List<Object> sent = new ArrayList<>();
    private final Vector3 v = new Vector3();

    RaceTest() {
        world.addSystem(race);
        events.monitor(sent::add);
    }

    private int car(float distance) {
        int e = world.create();
        world.add(e, new Transform());
        world.add(e, new Racer());
        world.add(e, new Vehicle());
        world.add(e, new VehicleControl());
        put(e, distance);
        return e;
    }

    private void put(int car, float distance) {
        world.get(car, Transform.class).position.set(track.at(distance, 1f, v));
    }

    private Racer racer(int car) {
        return world.get(car, Racer.class);
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
    }

    /** From one distance to another, 30 m/s. */
    private void drive(int car, float from, float to) {
        int steps = Math.round(Math.abs(to - from) / 0.5f);
        for (int i = 1; i <= steps; i++) {
            put(car, from + (to - from) * i / steps);
            step();
        }
    }

    private long laps() {
        return sent.stream().filter(LapDone.class::isInstance).count();
    }

    @Test
    void lapsCountOnlyWhenAllWasDriven() {
        int car = car(-10f);
        race.start(3, 0.5f);
        assertThat(world.get(car, VehicleControl.class).held).isTrue();
        for (int i = 0; i < 31; i++) {
            step();
        }
        assertThat(race.state()).isEqualTo(RaceSystem.State.RUNNING);
        assertThat(world.get(car, VehicleControl.class).held).isFalse();
        float l = track.length();
        drive(car, -10f, 20f);
        assertThat(racer(car).lap).isEqualTo(1);
        // Back over the line and on again: nothing.
        drive(car, 20f, -20f);
        assertThat(racer(car).wrongWay).isTrue();
        drive(car, -20f, 20f);
        assertThat(racer(car).wrongWay).isFalse();
        assertThat(laps()).isZero();
        drive(car, 20f, l + 10f);
        assertThat(laps()).isEqualTo(1);
        assertThat(racer(car).lap).isEqualTo(2);
        assertThat(racer(car).lastLap).isEqualTo(racer(car).bestLap).isGreaterThan(l / 30f);
        // Across the middle to the other side: that lap does not count until the part left out is driven.
        drive(car, 10f, 30f);
        put(car, l * 0.6f);
        step();
        assertThat(racer(car).cut || racer(car).progress < l * 1.2f).isTrue();
        drive(car, l * 0.6f, l + 30f);
        assertThat(laps()).as("after a short cut").isEqualTo(1);
        drive(car, 30f, l + 10f);
        assertThat(laps()).as("after driving all of it").isEqualTo(2);
        drive(car, 10f, l + 10f);
        assertThat(racer(car).finished).isTrue();
        assertThat(race.state()).isEqualTo(RaceSystem.State.OVER);
        assertThat(sent).anyMatch(e -> e instanceof RaceFinished f && f.car() == car && f.place() == 1);
    }

    @Test
    void placesFollowTheProgress() {
        int one = car(-5f);
        int two = car(-10f);
        int three = car(-15f);
        race.start(1, 0f);
        float a = -5f;
        float b = -10f;
        float c = -15f;
        float l = track.length();
        for (int i = 0; i < 2000 && race.state() != RaceSystem.State.OVER; i++) {
            put(one, a += a < l + 20f ? 0.40f : 0f);
            put(two, b += b < l + 20f ? 0.45f : 0f);
            put(three, c += c < l + 20f ? 0.35f + 0.3f * (float) Math.sin(i * 0.02f) : 0f);
            step();
            if (i > 5 && a < l - 5f && b < l - 5f && c < l - 5f) {
                float[] at = {a, b, c};
                int[] cars = {one, two, three};
                for (int k = 0; k < 3; k++) {
                    int place = 1;
                    boolean clear = true;
                    for (int m = 0; m < 3; m++) {
                        place += at[m] > at[k] ? 1 : 0;
                        clear &= m == k || Math.abs(at[m] - at[k]) > 1.5f;
                    }
                    if (clear) {
                        assertThat(racer(cars[k]).place).as("car %s at step %s", k, i).isEqualTo(place);
                    }
                }
            }
        }
        List<RaceFinished> done = sent.stream().filter(RaceFinished.class::isInstance).map(RaceFinished.class::cast)
                .toList();
        assertThat(done).hasSize(3).isSortedAccordingTo((x, y) -> Float.compare(x.time(), y.time()));
        assertThat(done.stream().map(RaceFinished::place)).containsExactly(1, 2, 3);
        for (RaceFinished f : done) {
            assertThat(racer(f.car()).place).isEqualTo(f.place());
        }
    }

    @Test
    void putBackIsOnTheTrackAndAlone() {
        int car = car(-5f);
        int other = car(-10f);
        race.start(1, 0f);
        step();
        drive(car, -5f, 50f);
        put(other, 50f);
        world.get(other, Transform.class).position.set(track.at(50f, 0f, v));
        Transform t = world.get(car, Transform.class);
        t.position.set(track.at(50f, 12f, v)).y += 1f;
        t.setRotation(70f, 0f, 180f);
        step();
        assertThat(racer(car).off).isTrue();
        race.putBack(car);
        step();
        assertThat(racer(car).off).isFalse();
        assertThat(world.get(car, Vehicle.class).stop).isTrue();
        assertThat(t.position.dst(world.get(other, Transform.class).position)).isGreaterThan(4.9f);
        assertThat(t.getForward(v).dot(track.direction(racer(car).distance, new Vector3()))).isGreaterThan(0.99f);
        assertThat(t.position.y).isCloseTo(0.2f, within(0.01f));
    }

    @Test
    void sixRacersMakeNoGarbage() {
        int[] cars = new int[6];
        for (int i = 0; i < 6; i++) {
            cars[i] = car(-5f * i - 5f);
        }
        race.start(100, 0f);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        long nanos = Long.MAX_VALUE;
        for (int i = 0; i < 4_000; i++) {
            for (int k = 0; k < 6; k++) {
                put(cars[k], -5f * k - 5f + i * 0.05f);
            }
            long before = threads.getThreadAllocatedBytes(id);
            long begun = System.nanoTime();
            world.runPhase(Phase.FIXED, time);
            long took = System.nanoTime() - begun;
            if (i >= 3_000) {
                allocated += threads.getThreadAllocatedBytes(id) - before;
                nanos = Math.min(nanos, took);
            }
        }
        System.out.println("6 racers: " + nanos / 1e6 + " ms a step at best");
        assertThat(allocated).as("bytes in 1000 steps").isLessThan(16_000L);
    }
}
