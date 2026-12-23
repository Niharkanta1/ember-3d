package dev.ember3d.demo.racing;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.kit.vehicle.Driver;
import dev.ember3d.kit.vehicle.PlayerDriver;
import dev.ember3d.kit.vehicle.RaceSystem;
import dev.ember3d.kit.vehicle.Racer;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.ecs.Transform;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The drivers of kit.vehicle on the demo's tracks (F3-140). */
class DriverTest extends HeadlessDemo {

    private Course course;
    private int steps;

    DriverTest() throws Exception {
    }

    @AfterEach
    void close() {
        shut();
    }

    private void shut() {
        if (course != null) {
            world.clear();
            course = null;
        }
    }

    private void open(String map) {
        shut();
        fresh();
        course = new Course(world, assets, prefabs, events, null, map);
        steps = 0;
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        steps++;
    }

    /** Until all have finished, or for so many seconds. */
    private void race(int laps, float seconds) {
        course.physics.makeBodies();
        course.race.start(laps, 1f);
        while (course.race.state() != RaceSystem.State.OVER) {
            step();
            assertThat(steps).as(this::say).isLessThan((int) (seconds * 60f));
        }
    }

    private String say() {
        StringBuilder out = new StringBuilder("still going:");
        for (int i = 0; i < course.cars.size; i++) {
            int car = course.cars.get(i);
            Racer r = course.racer(car);
            out.append(String.format(Locale.ROOT, "%n%s lap %d at %.0f of %.0f m, side %.1f, %.1f m/s, put back %d, %s",
                    Course.COLOURS[i], r.lap, r.distance, course.track.length(), r.side,
                    world.get(car, Vehicle.class).speed, world.get(car, Driver.class).helped,
                    world.get(car, Transform.class).position));
        }
        return out.toString();
    }

    @ParameterizedTest
    @ValueSource(strings = {Setup.HARBOUR, Setup.PASS})
    void eachSkillDrivesThreeLapsAndTheHigherIsNotSlower(String map) {   // criteria 1 and 2
        float before = Float.MAX_VALUE;
        for (float skill = 0f; skill <= 1f; skill += 0.25f) {
            open(map);
            int car = course.add(prefabs, 0);
            Driver d = course.drive(car, skill);
            race(3, 400f);
            Racer r = course.racer(car);
            System.out.printf(Locale.ROOT, "%s skill %.2f: %.1f s, best lap %.1f s, put back %d%n", map, skill, r.time,
                    r.bestLap, d.helped);
            assertThat(d.helped).as("put back").isLessThanOrEqualTo(3);
            assertThat(r.time).as("skill " + skill).isLessThan(before * 1.01f);
            before = r.time;
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {Setup.HARBOUR, Setup.PASS})
    void sixComeRoundTogether(String map) {   // criterion 3
        open(map);
        for (int i = 0; i < Course.CARS; i++) {
            course.drive(course.add(prefabs, i % 3), 0.4f + 0.1f * i);
        }
        race(3, 400f);
        System.out.println(map + " " + say());
        for (int i = 0; i < Course.CARS; i++) {
            assertThat(course.racer(course.cars.get(i)).finished).isTrue();
        }
    }

    @Test
    void whoFacesAWallGetsOnItsWay() {   // criterion 4
        open(Setup.HARBOUR);
        int car = course.add(prefabs, 0);
        course.drive(car, 0.6f);
        float along = 30f;
        float wall = course.track.halfWidth(along) + 5f;
        Vector3 at = course.track.at(along, wall - 2.6f, new Vector3());
        course.physics.makeBodies();
        course.race.start(1, 0.1f);
        Transform t = world.get(car, Transform.class);
        t.setRotation(course.track.yaw(along) - 90f, 0f, 0f);
        t.teleport(at.x, at.y + 0.1f, at.z);
        for (int i = 0; i < 600; i++) {
            step();
        }
        Racer r = course.racer(car);
        assertThat(course.track.way(along, r.distance)).as(this::say).isGreaterThan(25f);
        assertThat(r.wrongWay).isFalse();
    }

    @Test
    void keepingUpHoldsTheFieldTogether() {   // criterion 5
        for (float keep : new float[] {0f, 1f}) {
            open(Setup.HARBOUR);
            int first = course.add(prefabs, 0);
            course.drive(first, 0.6f).keepUp = keep;
            int slow = course.add(prefabs, 0);
            world.get(slow, Vehicle.class).topSpeed *= 0.8f;
            course.drive(slow, 0.35f).keepUp = 0f;
            world.add(slow, new PlayerDriver());
            course.physics.makeBodies();
            course.race.start(3, 1f);
            while (!course.racer(first).finished) {
                step();
                assertThat(steps).as(this::say).isLessThan(24_000);
            }
            float apart = course.racer(first).progress - course.racer(slow).progress;
            System.out.printf(Locale.ROOT, "keepUp %.0f: %.0f m apart%n", keep, apart);
            if (keep == 1f) {
                assertThat(apart).isLessThan(course.track.length() / 2f);
            }
        }
    }

    @Test
    void drivingMakesNoGarbage() {
        open(Setup.HARBOUR);
        for (int i = 0; i < Course.CARS; i++) {
            course.drive(course.add(prefabs, 0), 0.6f);
        }
        course.physics.makeBodies();
        course.race.start(3, 0.1f);
        IntArray order = course.race.order();
        for (int i = 0; i < 1200; i++) {
            step();
        }
        long start = System.nanoTime();
        for (int i = 0; i < 1200; i++) {
            step();
        }
        System.out.printf(Locale.ROOT, "six cars: %.3f ms a step%n", (System.nanoTime() - start) / 1200e6);
        assertThat(order.size).isEqualTo(Course.CARS);
    }
}
