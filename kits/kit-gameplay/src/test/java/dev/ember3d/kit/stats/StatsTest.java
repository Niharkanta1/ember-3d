package dev.ember3d.kit.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Lifetime;
import dev.ember3d.save.SaveData;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The stats kit (F3-045): formulas, stacking, bindings, timed modifiers, events, saves and allocation. */
class StatsTest {

    static final float DT = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final StatsSystem system = new StatsSystem(world, events);
    final List<StatChanged> changed = new ArrayList<>();
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    StatsTest() {
        world.addSystem(system);
        events.on(StatChanged.class, changed::add);
        // a float field and an int field the kit does not know about
        system.bind("life", new StatBinding() {
            @Override
            public float read(World w, int e) {
                Lifetime l = w.get(e, Lifetime.class);
                return l == null ? Float.NaN : l.seconds;
            }

            @Override
            public void write(World w, int e, float value) {
                w.get(e, Lifetime.class).seconds = value;
            }
        }).bind("health.max", new StatBinding() {
            @Override
            public float read(World w, int e) {
                Health h = w.get(e, Health.class);
                return h == null ? Float.NaN : h.max;
            }

            @Override
            public void write(World w, int e, float value) {
                w.get(e, Health.class).max = Math.round(value);
            }
        });
    }

    int entity(float seconds, int max) {
        int e = world.create();
        world.add(e, new Lifetime()).seconds = seconds;
        world.add(e, new Health()).max = max;
        world.add(e, new Stats());
        return e;
    }

    void frame() {
        loop.frame();
    }

    @Test
    void addMultiplyAndOverrideCombine() {
        int e = entity(10f, 6);
        Stats s = world.get(e, Stats.class);
        frame();
        assertThat(s.base("life")).isEqualTo(10f);
        s.add(Modifier.add("life", 2f, "a"));
        s.add(Modifier.multiply("life", 0.2f, "b"));
        s.add(Modifier.multiply("life", 0.2f, "b"));
        frame();
        assertThat(world.get(e, Lifetime.class).seconds).as("(10 + 2) x 1.4").isCloseTo(16.8f, within(1e-4f));
        assertThat(s.count("b")).isEqualTo(2);
        s.add(Modifier.override("life", 3f, "c"));
        s.add(Modifier.override("life", 4f, "d"));
        frame();
        assertThat(s.value("life")).as("the latest override wins").isEqualTo(4f);
        assertThat(s.remove("d")).isEqualTo(1);
        assertThat(s.remove("c")).isEqualTo(1);
        assertThat(s.remove("b")).isEqualTo(2);
        frame();
        assertThat(world.get(e, Lifetime.class).seconds).isEqualTo(12f);
        assertThat(s.remove("nothing")).isZero();
    }

    @Test
    void intFieldsRoundAndEventsComeOncePerChange() {
        int e = entity(1f, 6);
        frame();
        assertThat(changed).as("no event for the first value").isEmpty();
        world.get(e, Stats.class).add(Modifier.multiply("health.max", 0.25f, "vitality"));
        frame();
        frame();
        assertThat(world.get(e, Health.class).max).as("6 x 1.25 = 7.5 rounds to 8").isEqualTo(8);
        assertThat(changed).containsExactly(new StatChanged(e, "health.max", 6f, 7.5f));
    }

    @Test
    void rebaseReadsTheFieldAgain() {
        int e = entity(10f, 6);
        Stats s = world.get(e, Stats.class);
        s.add(Modifier.multiply("life", 0.5f, "x"));
        frame();
        assertThat(world.get(e, Lifetime.class).seconds).isEqualTo(15f);
        world.get(e, Lifetime.class).seconds = 4f;   // a new weapon's base value, say
        s.rebase("life");
        frame();
        assertThat(s.base("life")).isEqualTo(4f);
        assertThat(world.get(e, Lifetime.class).seconds).isEqualTo(6f);

        s.add(Modifier.override("life", 6f, "fixed"));   // value stays 6 across the next rebase
        frame();
        world.get(e, Lifetime.class).seconds = 2f;
        s.rebase("life");
        int events = changed.size();
        frame();
        assertThat(world.get(e, Lifetime.class).seconds).as("written although the value did not change").isEqualTo(6f);
        assertThat(changed).as("no event: the value did not change").hasSize(events);
    }

    @Test
    void aBoundAttributeWaitsForItsComponent() {
        int e = world.create();
        world.add(e, new Stats()).add(Modifier.add("life", 1f, "x"));
        frame();
        assertThat(world.get(e, Stats.class).value("life")).isNaN();
        world.add(e, new Lifetime()).seconds = 2f;
        frame();
        assertThat(world.get(e, Lifetime.class).seconds).isEqualTo(3f);
    }

    @Test
    void unboundAttributesUseTheirSetBase() {
        int e = entity(1f, 1);
        Stats s = world.get(e, Stats.class);
        s.add(Modifier.add("luck", 2f, "charm"));
        frame();
        assertThat(s.value("luck")).as("no base yet").isNaN();
        s.setBase("luck", 1f);
        frame();
        assertThat(s.value("luck")).isEqualTo(3f);
    }

    @Test
    void timedModifiersRunOutOnGameTimeAndPauseWithIt() {
        int e = entity(10f, 6);
        Stats s = world.get(e, Stats.class);
        s.add(Modifier.add("life", 5f, "buff").timed(0.5f));
        frame();
        assertThat(world.get(e, Lifetime.class).seconds).isEqualTo(15f);
        time.setTimeScale(0f);
        for (int i = 0; i < 60; i++) {
            frame();
        }
        assertThat(s.modifierCount()).as("paused: still there").isEqualTo(1);
        time.setTimeScale(1f);
        for (int i = 0; i < 31; i++) {
            frame();
        }
        assertThat(s.modifierCount()).isZero();
        assertThat(world.get(e, Lifetime.class).seconds).isEqualTo(10f);
    }

    @Test
    void savedModifiersComeBackWithTheirTimeLeft() {
        int e = entity(10f, 6);
        Stats s = world.get(e, Stats.class);
        s.add(Modifier.multiply("life", 0.2f, "upgrade.a"));
        s.add(Modifier.add("health.max", 2f, "upgrade.b"));
        s.add(Modifier.add("life", 1f, "buff").timed(3f));
        for (int i = 0; i < 60; i++) {
            frame();
        }
        SaveData data = new SaveData();
        s.save(data.child("stats"));
        SaveData read = SaveData.parse(data.toJson());

        int other = entity(10f, 6);
        Stats t = world.get(other, Stats.class);
        t.load(read.child("stats"));
        frame();
        assertThat(t.modifierCount()).isEqualTo(3);
        assertThat(t.secondsLeft(2)).isCloseTo(s.secondsLeft(2), within(0.05f));
        assertThat(t.value("life")).isEqualTo(s.value("life"));
        assertThat(world.get(other, Health.class).max).isEqualTo(8);

        SaveData bad = SaveData.parse("{\"modifiers\":[{\"a\":\"life\",\"k\":\"POWER\",\"v\":1,\"s\":\"x\"}]}");
        t.load(bad);
        assertThat(t.modifierCount()).as("an unknown kind is skipped").isZero();
    }

    @Test
    void misuseIsRefused() {
        assertThatThrownBy(() -> Modifier.add(" ", 1f, "s")).hasMessageContaining("needs an attribute");
        assertThatThrownBy(() -> Modifier.add("a", 1f, "")).hasMessageContaining("needs a source");
        assertThatThrownBy(() -> Modifier.add("a", Float.NaN, "s")).hasMessageContaining("finite");
        assertThatThrownBy(() -> Modifier.add("a", 1f, "s").timed(-1f)).hasMessageContaining("0 or more");
        assertThatThrownBy(() -> system.bind("", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theSystemDoesNotAllocateOnceWarm() {
        Array<Integer> all = new Array<>();
        for (int i = 0; i < 50; i++) {
            int e = entity(10f, 6);
            Stats s = world.get(e, Stats.class);
            s.add(Modifier.multiply("life", 0.1f, "u"));
            s.add(Modifier.add("health.max", 1f, "u").timed(1_000f));
            all.add(e);
        }
        for (int i = 0; i < 300; i++) {
            frame();
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 2_000; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            world.runPhase(Phase.UPDATE, time);
            if (i >= 1_000) {
                allocated += threads.getThreadAllocatedBytes(id) - before;
            }
        }
        // under a byte per update: no per-frame allocation (a one-off 64 bytes from the JVM is measurement noise,
        // as in the other allocation tests)
        assertThat(allocated).as("bytes over 1000 updates of 50 entities with timed modifiers").isLessThan(1_000L);
    }
}
