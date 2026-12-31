package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.TwinStick;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.DefaultPlayerInputs;
import dev.ember3d.input.internal.GamepadList;
import dev.ember3d.input.internal.InputNames;
import dev.ember3d.kit.interaction.Interactable;
import dev.ember3d.kit.interaction.Interacted;
import dev.ember3d.kit.interaction.InteractionSystem;
import dev.ember3d.kit.interaction.Interactor;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The kit's controls with two people (F3-180): seat 0 has the keyboard and mouse, seat 1 a gamepad. */
class SeatControlsTest {

    private static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": {
                "actions": { "fire": ["MOUSE_LEFT", "PAD_R2"], "dodge": ["SPACE", "PAD_A"],
                             "jump": ["SPACE", "PAD_A"], "interact": ["E", "PAD_X"] },
                "axes": {
                  "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
                            "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] },
                  "aim": { "left": ["PAD_RSTICK_LEFT"], "right": ["PAD_RSTICK_RIGHT"],
                           "up": ["PAD_RSTICK_UP"], "down": ["PAD_RSTICK_DOWN"] } } } } }
            """;

    private final float[] pad = new float[InputNames.PAD_COUNT];
    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultInput input = new DefaultInput(time, events);
    private final DefaultPlayerInputs seats = new DefaultPlayerInputs(time, events, input);

    SeatControlsTest() {
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        input.setPointerRays((x, y, out) -> out.set(x, 10f, y, 0f, -1f, 0f));
        seats.setGamepads(new GamepadList() {
            @Override
            public int refresh() {
                return 1;
            }

            @Override
            public String id(int gamepad) {
                return "pad";
            }

            @Override
            public String name(int gamepad) {
                return "Pad";
            }

            @Override
            public void read(int gamepad, float[] values) {
                System.arraycopy(pad, 0, values, 0, values.length);
            }
        });
        seats.seat(0, InputDevice.KEYBOARD, 0);
        seats.seat(1, InputDevice.GAMEPAD, 0);
    }

    private void press(String name, float value) {
        pad[InputNames.PAD_NAMES.indexOf(name)] = value;
    }

    private int hero(float x) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, 0f);
        return e;
    }

    private void frame() {
        input.beginFrame();
        world.runPhase(Phase.INPUT, time);
        world.runPhase(Phase.UPDATE, time);
        events.flush();
    }

    @Test
    void twinSticksHearTheirOwnSeat() {
        int[] heroes = {hero(0f), hero(5f)};
        for (int i = 0; i < 2; i++) {
            world.add(heroes[i], new CharacterMotor());
            world.add(heroes[i], new TwinStickControl()).seat = i;
        }
        world.addSystem(new TwinStickControlSystem(world, seats));
        frame();
        press("PAD_LSTICK_UP", 1f);
        press("PAD_RSTICK_RIGHT", 1f);
        input.source().keyDown(Keys.A);
        input.source().mouseMoved(9, 9);
        input.source().touchDown(9, 9, 0, Buttons.LEFT);
        frame();
        CharacterMotor first = world.get(heroes[0], CharacterMotor.class);
        CharacterMotor second = world.get(heroes[1], CharacterMotor.class);
        assertThat(Math.abs(first.moveX)).isEqualTo(1f);
        assertThat(first.moveZ).isZero();
        assertThat(second.moveX).isZero();
        assertThat(Math.abs(second.moveZ)).isEqualTo(1f);
        TwinStickControl one = world.get(heroes[0], TwinStickControl.class);
        TwinStickControl two = world.get(heroes[1], TwinStickControl.class);
        assertThat(one.aimSource).isEqualTo(TwinStick.AimSource.MOUSE);
        assertThat(two.aimSource).isEqualTo(TwinStick.AimSource.STICK);
        assertThat(one.firing).isTrue();
        assertThat(two.firing).isFalse();

        two.seat = 0;   // both hear the keyboard now
        frame();
        assertThat(Math.abs(second.moveX)).isEqualTo(1f);
        assertThat(two.firing).isTrue();
    }

    @Test
    void charactersAndInteractorsHearTheirOwnSeat() {
        int[] heroes = {hero(0f), hero(20f)};
        List<Interacted> used = new ArrayList<>();
        events.onGlobal(Interacted.class, used::add);
        for (int i = 0; i < 2; i++) {
            world.add(heroes[i], new CharacterController());
            CharacterControls c = world.add(heroes[i], new CharacterControls());
            c.seat = i;
            c.sideAxis.set(1f, 0f, 0f);
            world.add(heroes[i], new Jump());
            world.add(heroes[i], new Interactor()).seat = i;
            int lever = hero(20f * i + 0.5f);
            Interactable it = world.add(lever, new Interactable());
            it.range = 2f;
            it.cone = 0f;
        }
        world.addSystem(new CharacterControlsSystem(world, seats, null));
        world.addSystem(new InteractionSystem(world, events, seats));
        frame();
        press("PAD_LSTICK_RIGHT", 1f);
        press("PAD_A", 1f);
        press("PAD_X", 1f);
        frame();
        CharacterController first = world.get(heroes[0], CharacterController.class);
        CharacterController second = world.get(heroes[1], CharacterController.class);
        assertThat(first.moveX).isZero();
        assertThat(first.jumpAsked).isFalse();
        assertThat(second.moveX).isEqualTo(1f);
        assertThat(second.jumpAsked).isTrue();
        assertThat(used).extracting(Interacted::actor).containsExactly(heroes[1]);
        input.source().keyDown(Keys.E);
        frame();
        assertThat(used).extracting(Interacted::actor).containsExactly(heroes[1], heroes[0]);
    }
}
