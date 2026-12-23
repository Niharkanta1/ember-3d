package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Environments;
import dev.ember3d.save.SaveData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The clock of the world (F3-136). */
class WorldClockTest {

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time = new TimeState(1f / 60f);
    private final WorldClock clock = new WorldClock(world, time, events);
    private final List<String> began = new ArrayList<>();
    private final List<String> shown = new ArrayList<>();
    private final Environments environments = (Environments) Proxy.newProxyInstance(Environments.class.getClassLoader(),
            new Class<?>[] {Environments.class}, (proxy, method, args) -> {
                shown.add(args[0] + " " + args[1]);
                return null;
            });

    WorldClockTest() {
        world.addSystem(clock);
        events.onGlobal(HourBegan.class, h -> began.add(h.day() + "/" + h.hour()));
    }

    private void run(float seconds) {
        for (int i = 0; i < Math.round(seconds * 60); i++) {
            world.runPhase(Phase.FIXED, time);
            events.beginFrame();
            events.flush();
        }
    }

    @Test
    void aMinuteIsASecondAndHoursAndDaysBegin() {
        assertThat(clock.day()).isEqualTo(1);
        assertThat(clock.hour()).isEqualTo(8f);
        run(90.1f);
        assertThat(clock.hour()).isCloseTo(9.5f, within(0.01f));
        assertThat(clock.minute()).isEqualTo(570);
        assertThat(began).containsExactly("1/9");
        clock.set(1, 22.99f);
        run(62f);
        assertThat(began).containsExactly("1/9", "1/23", "2/0");
        assertThat(clock.day()).isEqualTo(2);
        run(24 * 60f);
        assertThat(clock.day()).as("no drift in a day").isEqualTo(3);
        assertThat(began).hasSize(3 + 24);
    }

    @Test
    void stoppedAndFast() {
        clock.running = false;
        run(10f);
        assertThat(clock.hour()).isEqualTo(8f);
        clock.running = true;
        clock.minutesPerSecond = 0f;
        run(1f);
        assertThat(clock.hour()).isEqualTo(8f);
        clock.minutesPerSecond = 60f * 150f * 60f;   // 150 hours a step
        run(1f / 60f);
        assertThat(clock.day()).isEqualTo(1 + 158 / 24);
        assertThat(clock.hour()).isCloseTo(158 % 24, within(0.1f));
        assertThat(began).hasSizeBetween(149, 150);
    }

    @Test
    void theLightFollows() {
        clock.light(environments, 19f, "env.night", 30f).light(environments, 6f, "env.day", 20f);
        clock.set(1, 3f);
        run(1f);
        assertThat(shown).as("night began yesterday").containsExactly("env.night 0.0");
        clock.set(1, 5.99f);
        run(0.1f);
        run(2f);
        assertThat(shown).containsExactly("env.night 0.0", "env.night 0.0", "env.day 20.0");
    }

    @Test
    void savedAndSetAndWrongUse() {
        clock.set(3, 25.5f);
        assertThat(clock.day()).isEqualTo(4);
        clock.minutesPerSecond = 2f;
        SaveData data = new SaveData();
        clock.save(data);
        WorldClock other = new WorldClock(new World(false), time, events);
        other.load(SaveData.parse(data.toJson()));
        assertThat(other.day()).isEqualTo(4);
        assertThat(other.hour()).isCloseTo(1.5f, within(0.001f));
        assertThat(other.minutesPerSecond).isEqualTo(2f);
        other.load(new SaveData());
        assertThat(other.day()).isEqualTo(4);
        assertThatThrownBy(() -> clock.set(0, 1f)).hasMessageContaining("day 0");
        assertThatThrownBy(() -> clock.light(environments, 24f, "x", 1f)).hasMessageContaining("24.0");
    }
}
