package dev.ember3d.kit.interaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.Input;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.GamepadSource;
import dev.ember3d.input.internal.InputNames;
import dev.ember3d.kit.common.Busy;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The interaction kit (F3-047): focus rules, press and hold, losing the target, the touch button, allocation. */
class InteractionTest {

    static final float DT = 1f / 60f;

    static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": {
                "actions": { "interact": ["E", "PAD_X"] } } },
              "touchControls": { "buttons": [ { "action": "interact", "label": "Use", "x": 72, "y": 120,
                                                "radius": 30 } ] } }
            """;

    static final class FakePad implements GamepadSource {
        final float[] values = new float[InputNames.PAD_COUNT];

        void press(boolean down) {
            values[InputNames.PAD_NAMES.indexOf("PAD_X")] = down ? 1f : 0f;
        }

        @Override
        public String poll(float[] out) {
            System.arraycopy(values, 0, out, 0, values.length);
            return "Test Pad";
        }
    }

    @BeforeAll
    static void loadNatives() {
        GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final DefaultInput input = new DefaultInput(time, events);
    final FakePad pad = new FakePad();
    final List<String> buttonCalls = new ArrayList<>();
    final Input spied = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> {
                if (method.getName().equals("setTouchButtonVisible")) {
                    buttonCalls.add(args[0] + "=" + args[1]);
                }
                return method.invoke(input, args);
            });
    final InteractionSystem system = new InteractionSystem(world, events, input).touchButton(true);
    final List<Object> seen = new ArrayList<>();
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        if (phase == Phase.INPUT) {
            input.beginFrame();
        }
        world.runPhase(phase, time);
        if (phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);
    final int player;

    InteractionTest() {
        input.setGamepadSource(pad);
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "controls.json"));
        input.setScreenSize(800f, 600f);
        world.addSystem(system);
        events.onGlobal(InteractionFocus.class, seen::add);
        events.onGlobal(Interacted.class, seen::add);
        player = world.create();
        world.add(player, new Transform()).setRotation(0f, 0f, 0f);
        world.add(player, new Interactor());
    }

    int thing(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Interactable());
        return e;
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    int focus() {
        return world.get(player, Interactor.class).focus;
    }

    long count(Class<?> type) {
        return seen.stream().filter(type::isInstance).count();
    }

    @Test
    void theNearestInRangeIsFocusedAndPriorityWins() {
        int far = thing(1.5f, 0f);
        int near = thing(0.8f, 0f);
        thing(5f, 0f);   // out of range
        frames(1);
        assertThat(focus()).isEqualTo(near);
        frames(5);
        assertThat(count(InteractionFocus.class)).as("published once").isEqualTo(1);
        world.get(far, Interactable.class).priority = 1;
        frames(1);
        assertThat(focus()).isEqualTo(far);
        world.get(far, Interactable.class).enabled = false;
        frames(1);
        assertThat(focus()).isEqualTo(near);
        world.destroy(near);
        frames(1);
        assertThat(focus()).isEqualTo(World.NONE);
        assertThat(seen.get(seen.size() - 1)).isEqualTo(new InteractionFocus(player, World.NONE));
    }

    @Test
    void theConeLimitsByFacing() {
        int ahead = thing(0f, 1.2f);
        int behind = thing(0f, -1f);
        world.get(ahead, Interactable.class).cone = 90f;
        world.get(behind, Interactable.class).cone = 90f;
        float fz = world.get(player, Transform.class).getForward(new com.badlogic.gdx.math.Vector3()).z;
        frames(1);
        assertThat(focus()).isEqualTo(fz > 0f ? ahead : behind);
    }

    @Test
    void aPressInteractsOnce() {
        int bench = thing(1f, 0f);
        frames(2);
        pad.press(true);
        frames(10);
        pad.press(false);
        frames(2);
        assertThat(seen).contains(new Interacted(player, bench));
        assertThat(count(Interacted.class)).isEqualTo(1);
    }

    @Test
    void whoIsBusyIsOfferedNothing() {
        int bench = thing(1f, 0f);
        frames(2);
        world.add(player, new Busy());
        pad.press(true);
        frames(2);
        assertThat(focus()).isEqualTo(World.NONE);
        assertThat(count(Interacted.class)).isZero();
        pad.press(false);
        world.remove(player, Busy.class);
        frames(2);
        assertThat(focus()).isEqualTo(bench);
    }

    @Test
    void aHoldInteractsAfterItsTimeAndOnlyOnce() {
        int rack = thing(1f, 0f);
        world.get(rack, Interactable.class).holdSeconds = 0.5f;
        frames(2);
        pad.press(true);
        frames(15);
        assertThat(world.get(player, Interactor.class).hold).isBetween(0.4f, 0.6f);
        assertThat(count(Interacted.class)).isZero();
        frames(30);
        assertThat(count(Interacted.class)).isEqualTo(1);
        pad.press(false);
        frames(2);
        assertThat(world.get(player, Interactor.class).hold).isZero();
        pad.press(true);
        frames(40);
        assertThat(count(Interacted.class)).as("a new hold").isEqualTo(2);
    }

    @Test
    void theTouchButtonShowsOnlyWithAFocus() {
        World w = new World(false);   // its own world: the spying proxy allocates, so the others use the input
        w.addSystem(new InteractionSystem(w, events, spied).touchButton(true));
        int actor = w.create();
        w.add(actor, new Transform());
        w.add(actor, new Interactor());
        w.runPhase(Phase.UPDATE, time);
        assertThat(buttonCalls).containsExactly("interact=false");
        int e = w.create();
        w.add(e, new Transform()).teleport(1f, 0f, 0f);
        w.add(e, new Interactable());
        w.runPhase(Phase.UPDATE, time);
        w.destroy(e);
        w.runPhase(Phase.UPDATE, time);
        assertThat(buttonCalls).containsExactly("interact=false", "interact=true", "interact=false");
    }

    @Test
    void theKeyLabelFollowsTheDevice() {
        assertThat(InteractionPrompt.keyLabel(List.of("E", "PAD_X"), false)).isEqualTo("E");
        assertThat(InteractionPrompt.keyLabel(List.of("E", "PAD_X"), true)).isEqualTo("X");
        assertThat(InteractionPrompt.keyLabel(List.of("PAD_X"), false)).isEmpty();
    }

    @Test
    void theSystemDoesNotAllocateOnceWarm() {
        for (int i = 0; i < 30; i++) {
            thing(i * 0.5f, 3f);
        }
        thing(1f, 0f);
        frames(60);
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
        assertThat(allocated).as("bytes over 1000 updates with 31 interactables").isLessThan(1_000L);
    }
}
