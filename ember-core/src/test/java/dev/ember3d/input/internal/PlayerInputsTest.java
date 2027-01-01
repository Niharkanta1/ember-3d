package dev.ember3d.input.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.PlayerDeviceFound;
import dev.ember3d.input.PlayerDeviceLost;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.input.PlayerJoined;
import dev.ember3d.testing.Garbage;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Seats with made up gamepads (F3-180). */
class PlayerInputsTest {

    private static final String BINDINGS = """
            { "version": 1, "contexts": {
                "gameplay": {
                  "actions": { "jump": ["SPACE", "ENTER", "PAD_A"], "fire": ["MOUSE_LEFT", "PAD_R2"] %s },
                  "axes": { "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
                                      "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] } } },
                "ui": { "actions": { "ui_confirm": ["ENTER", "PAD_A"] } } } }
            """;

    private static final class Pad {
        final String id;
        final float[] values = new float[InputNames.PAD_COUNT];

        Pad(String id) {
            this.id = id;
        }

        void set(String input, float value) {
            values[InputNames.PAD_NAMES.indexOf(input)] = value;
        }
    }

    private static final class Pads implements GamepadList {
        final List<Pad> list = new ArrayList<>();

        @Override
        public int refresh() {
            return list.size();
        }

        @Override
        public String id(int gamepad) {
            return list.get(gamepad).id;
        }

        @Override
        public String name(int gamepad) {
            return "Pad";
        }

        @Override
        public void read(int gamepad, float[] values) {
            System.arraycopy(list.get(gamepad).values, 0, values, 0, values.length);
        }
    }

    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultEventBus bus = new DefaultEventBus(false);
    private final DefaultInput all = new DefaultInput(time, bus);
    private final GdxInputSource keys = all.source();
    private final DefaultPlayerInputs seats = new DefaultPlayerInputs(time, bus, all);
    private final Pads pads = new Pads();
    private final Pad one = new Pad("one");
    private final Pad two = new Pad("two");
    private final List<Object> events = new ArrayList<>();

    PlayerInputsTest() {
        seats.setGamepads(pads);
        all.setGamepadSource(new GamepadInputTest.FakePad());
        all.setBindings(bindings(""));
        pads.list.add(one);
        pads.list.add(two);
        bus.onGlobal(PlayerJoined.class, events::add);
        bus.onGlobal(PlayerDeviceLost.class, events::add);
        bus.onGlobal(PlayerDeviceFound.class, events::add);
    }

    private static InputBindings bindings(String more) {
        return InputBindings.parse(new JsonReader().parse(BINDINGS.formatted(more)), "test.json");
    }

    private void frame() {
        all.beginFrame();
        bus.flush();
    }

    /** Presses for one frame and lets go in the next. */
    private void tap(Pad pad, String button) {
        pad.set(button, 1f);
        frame();
        pad.set(button, 0f);
        frame();
    }

    private void tap(int key) {
        keys.keyDown(key);
        frame();
        keys.keyUp(key);
        frame();
    }

    private Vector2 move(int seat) {
        return seats.input(seat).axis2("move", new Vector2());
    }

    private void three() {
        seats.setJoining(true);
        frame();
        tap(one, "PAD_START");
        tap(Keys.ENTER);
        tap(two, "PAD_A");
    }

    @Test
    void twoGamepadsAndTheKeyboardAreHeardByTheirOwnSeats() {
        three();
        assertThat(events).containsExactly(new PlayerJoined(0), new PlayerJoined(1), new PlayerJoined(2));
        assertThat(seats.count()).isEqualTo(3);
        assertThat(seats.device(0)).isEqualTo(InputDevice.GAMEPAD);
        assertThat(seats.device(1)).isEqualTo(InputDevice.KEYBOARD);
        assertThat(seats.device(3)).isNull();

        one.set("PAD_LSTICK_RIGHT", 1f);
        two.set("PAD_LSTICK_UP", 1f);
        keys.keyDown(Keys.A);
        frame();
        assertThat(move(0)).isEqualTo(new Vector2(1f, 0f));
        assertThat(move(1)).isEqualTo(new Vector2(-1f, 0f));
        assertThat(move(2)).isEqualTo(new Vector2(0f, 1f));
        assertThat(move(3)).isEqualTo(new Vector2());

        two.set("PAD_R2", 1f);
        frame();
        assertThat(seats.input(2).justPressed("fire")).isTrue();
        assertThat(seats.input(0).pressed("fire")).isFalse();
        assertThat(seats.input(1).pressed("fire")).isFalse();
        keys.touchDown(5, 5, 0, Buttons.LEFT);
        frame();
        assertThat(seats.input(1).justPressed("fire")).isTrue();
        assertThat(seats.input(0).pressed("fire")).isFalse();
        frame();
        assertThat(seats.input(1).justPressed("fire")).isFalse();
        assertThat(seats.input(1).pressed("fire")).isTrue();
        assertThat(all.pressed("fire")).as("everybody's input").isTrue();
    }

    @Test
    void onePressSeatsOnePersonAndDoesNothingElse() {
        seats.setJoining(true);
        frame();
        one.set("PAD_A", 1f);
        keys.keyDown(Keys.ENTER);
        for (int i = 0; i < 5; i++) {
            frame();
            assertThat(seats.count()).isEqualTo(2);
            assertThat(seats.input(0).pressed("jump")).as("the gamepad's join").isFalse();
            assertThat(seats.input(1).pressed("jump")).as("the keyboard's join").isFalse();
        }
        one.set("PAD_A", 0f);
        keys.keyUp(Keys.ENTER);
        frame();
        assertThat(seats.input(0).justReleased("jump")).isFalse();
        one.set("PAD_A", 1f);
        keys.keyDown(Keys.ENTER);
        frame();
        assertThat(seats.input(0).justPressed("jump")).isTrue();
        assertThat(seats.input(1).justPressed("jump")).isTrue();
    }

    @Test
    void nobodySitsDownWithoutJoiningOrWithAButtonHeldWhilePluggedIn() {
        frame();
        tap(one, "PAD_START");
        tap(Keys.ENTER);
        assertThat(seats.count()).isZero();
        seats.setJoining(true);
        frame();
        Pad late = new Pad("late");
        late.set("PAD_A", 1f);
        pads.list.add(late);
        frame();
        frame();
        assertThat(seats.count()).isZero();
        late.set("PAD_A", 0f);
        frame();
        tap(late, "PAD_A");
        assertThat(seats.count()).isEqualTo(1);
        tap(late, "PAD_START");
        assertThat(seats.count()).as("sits already").isEqualTo(1);
    }

    @Test
    void theBindingsFileSaysWhatJoins() {
        all.setBindings(bindings(", \"join\": [\"J\", \"PAD_Y\"]"));
        seats.setJoining(true);
        frame();
        tap(one, "PAD_A");
        tap(Keys.ENTER);
        assertThat(seats.count()).isZero();
        tap(one, "PAD_Y");
        tap(Keys.J);
        assertThat(seats.count()).isEqualTo(2);
        assertThat(seats.input(0).pressed("join")).isFalse();
    }

    @Test
    void aLostGamepadsSeatWaitsForAnyFreeOne() {
        three();
        seats.setJoining(false);
        events.clear();
        one.set("PAD_LSTICK_RIGHT", 1f);
        one.set("PAD_A", 1f);
        frame();
        pads.list.remove(one);   // the other one is now the first
        frame();
        assertThat(events).containsExactly(new PlayerDeviceLost(0));
        assertThat(seats.isTaken(0)).isTrue();
        assertThat(seats.isLost(0)).isTrue();
        assertThat(seats.count()).isEqualTo(3);
        assertThat(move(0)).as("let go").isEqualTo(new Vector2());
        assertThat(seats.input(0).pressed("jump")).isFalse();
        two.set("PAD_LSTICK_UP", 1f);
        frame();
        assertThat(move(2)).as("the other's is still its own").isEqualTo(new Vector2(0f, 1f));

        one.set("PAD_A", 0f);
        pads.list.add(one);
        frame();
        assertThat(move(0)).as("not before join").isEqualTo(new Vector2());
        one.set("PAD_START", 1f);
        frame();
        assertThat(events).containsExactly(new PlayerDeviceLost(0), new PlayerDeviceFound(0));
        assertThat(move(0)).isEqualTo(new Vector2(1f, 0f));

        pads.list.remove(two);
        frame();
        Pad other = new Pad("other");
        pads.list.add(other);
        frame();
        tap(other, "PAD_A");
        assertThat(seats.isLost(2)).isFalse();
        assertThat(seats.count()).isEqualTo(3);
        pads.list.add(two);
        frame();
        tap(two, "PAD_A");
        assertThat(seats.count()).as("its seat has gone to the other").isEqualTo(3);
    }

    @Test
    void aSeatThatIsLeftLetsGoAndCanBeTakenAgain() {
        three();
        two.set("PAD_LSTICK_UP", 1f);
        two.set("PAD_A", 1f);
        frame();
        seats.leave(2);
        frame();
        assertThat(move(2)).isEqualTo(new Vector2());
        assertThat(seats.input(2).justReleased("jump")).isTrue();
        assertThat(seats.count()).as("still held, so it does not join by that").isEqualTo(2);
        two.set("PAD_A", 0f);
        frame();
        tap(two, "PAD_A");
        assertThat(seats.count()).isEqualTo(3);
        seats.leaveAll();
        assertThat(seats.count()).isZero();
        frame();
        assertThat(move(0)).isEqualTo(new Vector2());
    }

    @Test
    void aGameMaySeatPeopleItself() {
        seats.seat(0, InputDevice.TOUCH, 0);
        seats.seat(3, InputDevice.GAMEPAD, 1);
        two.set("PAD_LSTICK_RIGHT", 1f);
        frame();
        assertThat(events).isEmpty();
        assertThat(move(3)).isEqualTo(new Vector2(1f, 0f));
        assertThat(seats.gamepads()).isEqualTo(2);
        assertThatThrownBy(() -> seats.seat(1, InputDevice.KEYBOARD, 0)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seat 0");
        assertThatThrownBy(() -> seats.seat(1, InputDevice.GAMEPAD, 1)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seat 3");
        assertThatThrownBy(() -> seats.seat(1, InputDevice.GAMEPAD, 2)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2 connected");
        assertThatThrownBy(() -> seats.input(4)).hasMessage("Seats are 0 to 3, not 4");
        seats.seat(3, InputDevice.GAMEPAD, 0);
        frame();
        assertThat(move(3)).as("another gamepad for the same seat").isEqualTo(new Vector2());
    }

    @Test
    void onlyTheSeatWithTheMousePointsAndLooks() {
        three();
        all.setPointerRays((x, y, out) -> out.set(new Vector3(x, 10f, y), new Vector3(0f, -1f, 0f)));
        keys.mouseMoved(30, 40);
        keys.scrolled(0f, 2f);
        frame();
        Vector3 at = new Vector3();
        assertThat(seats.input(1).pointerOnPlane(0f, at)).isTrue();
        assertThat(at).isEqualTo(new Vector3(30f, 0f, 40f));
        assertThat(seats.input(1).pointerScreen(new Vector2())).isEqualTo(new Vector2(30f, 40f));
        assertThat(seats.input(1).scrolled()).isEqualTo(2f);
        assertThat(seats.input(0).pointerOnPlane(0f, at)).isFalse();
        assertThat(seats.input(0).pointerScreen(new Vector2())).isEqualTo(new Vector2());
        assertThat(seats.input(0).scrolled()).isZero();
        assertThatThrownBy(() -> seats.input(0).pointerRay(new Ray())).isInstanceOf(IllegalStateException.class);
        assertThat(seats.input(0).gamepadConnected()).isTrue();
        assertThat(seats.input(1).gamepadConnected()).as("for its prompts").isFalse();
    }

    @Test
    void bindingsAndContextsAreEverybodys() {
        three();
        all.pushContext("ui");
        one.set("PAD_A", 1f);
        frame();
        assertThat(seats.input(0).pressed("jump")).isFalse();
        assertThat(seats.input(0).justPressed("ui_confirm")).isTrue();
        assertThat(seats.input(0).topContext()).isEqualTo("ui");
        all.popContext();
        frame();
        assertThat(seats.input(0).pressed("jump")).as("held across the change").isFalse();
        one.set("PAD_A", 0f);
        frame();
        all.rebindAction("jump", List.of("PAD_X"));
        one.set("PAD_X", 1f);
        frame();
        assertThat(seats.input(0).pressed("jump")).isTrue();
        assertThatThrownBy(() -> seats.input(0).rebindAction("jump", List.of("PAD_B")))
                .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("context.input()");
        assertThatThrownBy(() -> seats.input(0).pushContext("ui")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aPressIsSeenOnceInTheFixedStepsToo() {
        three();
        all.beginFixedStep();
        all.endFixedStep();
        one.set("PAD_A", 1f);
        frame();
        int seen = 0;
        for (int step = 0; step < 3; step++) {
            all.beginFixedStep();
            seen += seats.input(0).justPressed("jump") ? 1 : 0;
            all.endFixedStep();
        }
        assertThat(seen).isEqualTo(1);
        all.releaseAll();   // the window loses its focus
        one.set("PAD_A", 0f);
        frame();
        assertThat(seats.input(0).pressed("jump")).isFalse();
    }

    @Test
    void fourSeatsMakeNoGarbage() {
        three();
        pads.list.add(new Pad("three"));
        frame();
        tap(pads.list.get(2), "PAD_A");
        assertThat(seats.count()).isEqualTo(PlayerInputs.MOST);
        Vector2 out = new Vector2();
        long[] n = {0};
        Runnable work = () -> {
            n[0]++;
            two.set("PAD_A", n[0] % 2);
            keys.keyDown(Keys.D);
            keys.keyUp(Keys.D);
            all.beginFrame();
            all.beginFixedStep();
            for (int i = 0; i < PlayerInputs.MOST; i++) {
                seats.input(i).axis2("move", out);
                seats.input(i).justPressed("jump");
            }
            all.endFixedStep();
        };
        Garbage.fewest(1, 20_000, work);
        assertThat(Garbage.fewest(4, 1_000, work)).as("bytes in 1,000 frames").isZero();
        long start = System.nanoTime();
        for (int i = 0; i < 20_000; i++) {
            work.run();
        }
        System.out.printf("F3-180: a frame with four seats: %.4f ms%n", (System.nanoTime() - start) / 20_000 / 1e6);
    }
}
