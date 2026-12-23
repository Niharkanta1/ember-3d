package dev.ember3d.demo.racing;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.vehicle.LapDone;
import dev.ember3d.kit.vehicle.PlayerDriver;
import dev.ember3d.kit.vehicle.RaceFinished;
import dev.ember3d.kit.vehicle.RaceSystem;
import dev.ember3d.kit.vehicle.Racer;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Races with a player, without a window (F3-142). */
class RacePlayTest extends HeadlessDemo {

    private static final float WIDE = 800f;
    private static final float TALL = 400f;

    private Course course;
    private DefaultInput input;
    private int player;
    private final IntArray places = new IntArray();

    RacePlayTest() throws Exception {
    }

    @AfterEach
    void close() {
        if (course != null) {
            world.clear();
        }
    }

    private void open(String map, boolean person, boolean autoGas) {
        input = new DefaultInput(time, events);
        input.setBindings(InputBindings.parse(assets.get("input.racing", JsonValue.class), "input.racing"));
        input.setScreenSize(WIDE, TALL);
        input.setTouchControlsVisible(true);
        course = new Course(world, assets, prefabs, events, input, map);
        for (int i = 0; i < Course.CARS; i++) {
            int car = course.add(prefabs, i % 3, i == 0 ? Course.CARS - 1 : i - 1);
            if (i == 0) {
                player = car;
            }
            if (i == 0 && person) {
                PlayerDriver p = world.add(car, new PlayerDriver());
                p.steerAxis = "steer";
                p.autoGas = autoGas;
            } else {
                course.drive(car, i == 0 ? 0.85f : 0.6f);
            }
        }
        events.on(RaceFinished.class, e -> places.add(e.car()));
        course.physics.makeBodies();
    }

    private void step() {
        input.beginFrame();
        world.runPhase(Phase.INPUT, time);
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {Setup.HARBOUR, Setup.PASS})
    void aScriptDrivesThreeLapsToTheResult(String map) {   // criterion 1; with a window: the runs
        open(map, false, false);
        Records records = new Records(new SaveData());
        events.on(LapDone.class, e -> {
            if (e.car() == player) {
                records.lap(map, e.time());
            }
        });
        course.race.start(3, 3f);
        for (int i = 0; course.race.state() != RaceSystem.State.OVER; i++) {
            step();
            assertThat(i).isLessThan(24_000);
        }
        assertThat(places.size).isEqualTo(Course.CARS);
        assertThat(places.toArray()).as("the list is in the order they came").isEqualTo(course.race.order().toArray());
        Racer r = course.racer(player);
        assertThat(r.lap).isGreaterThanOrEqualTo(3);
        assertThat(records.best(map)).isEqualTo(r.bestLap).isBetween(20f, 40f);
    }

    @Test
    void theBestTimeAndTheChoicesAreKept() {   // criterion 3
        MemorySaveFiles files = new MemorySaveFiles();
        FileSaveStore store = new FileSaveStore(files, 1, 1, () -> 0L);
        Records records = new Records(store.settings());
        assertThat(records.best(Setup.PASS)).isZero();
        assertThat(records.lap(Setup.PASS, 31.5f)).isTrue();
        assertThat(records.lap(Setup.PASS, 32f)).as("slower").isFalse();
        assertThat(records.lap(Setup.PASS, 0f)).as("no lap").isFalse();
        Setup chosen = new Setup(Setup.PASS, 2, 5, 0, true);
        records.choose(chosen);

        store.flush();

        Records again = new Records(new FileSaveStore(files, 1, 1, () -> 0L).settings());   // after a restart
        assertThat(again.best(Setup.PASS)).isEqualTo(31.5f);
        assertThat(again.best(Setup.HARBOUR)).as("each track has its own").isZero();
        assertThat(again.chosen(false)).isEqualTo(chosen);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fingersGetRound(boolean autoGas) {   // criterion 4
        open(Setup.HARBOUR, true, autoGas);
        course.race.start(1, 1f);
        Vector3 gas = new Vector3();
        Vector3 brake = new Vector3();
        assertThat(input.touchControlCircle("gas", gas)).isTrue();
        assertThat(input.touchControlCircle("brake", brake)).isTrue();
        input.source().touchDown(150, 280, 0, Buttons.LEFT);
        boolean gasDown = false;
        boolean brakeDown = false;
        Vector3 aim = new Vector3();
        Vector3 ahead = new Vector3();
        for (int i = 0; !course.racer(player).finished; i++) {
            assertThat(i).as(() -> "at " + course.racer(player).distance).isLessThan(6_000);
            Racer r = course.racer(player);
            Vehicle v = world.get(player, Vehicle.class);
            Transform t = world.get(player, Transform.class);
            course.track.at(r.distance + 7f + v.speed * 0.5f, 0f, aim).sub(t.position);
            t.getForward(ahead);
            float right = aim.z * ahead.x - aim.x * ahead.z;
            float angle = MathUtils.radiansToDegrees * MathUtils.atan2(right, aim.x * ahead.x + aim.z * ahead.z);
            input.source().touchDragged(150 + Math.round(MathUtils.clamp(angle / 14f, -1f, 1f) * 56f), 280, 0);
            float bend = 0f;
            for (float d = 0f; d < 45f; d += 5f) {
                bend = Math.max(bend, Math.abs(course.track.bend(r.distance + d)));
            }
            float wants = (float) Math.sqrt(9f / Math.max(0.004f, bend));
            gasDown = press(gas, 1, gasDown, !autoGas && v.speed < wants);
            brakeDown = press(brake, 2, brakeDown, v.speed > wants + 2f);
            step();
        }
        System.out.printf(Locale.ROOT, "fingers, gas by itself %s: %.1f s, place %d%n", autoGas,
                course.racer(player).time, course.racer(player).place);
    }

    private boolean press(Vector3 circle, int finger, boolean down, boolean wanted) {
        int x = Math.round(circle.x);
        int y = Math.round(TALL - circle.y);
        if (wanted && !down) {
            input.source().touchDown(x, y, finger, Buttons.LEFT);
        } else if (!wanted && down) {
            input.source().touchUp(x, y, finger, Buttons.LEFT);
        }
        return wanted;
    }
}
