package dev.ember3d.demo.coop;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.DefaultPlayerInputs;
import dev.ember3d.input.internal.GamepadList;
import dev.ember3d.input.internal.InputNames;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The lobby with made up gamepads and the demo's own bindings (F3-182, criterion 3). */
class CoopLobbyTest {

    private final List<float[]> pads = new ArrayList<>();
    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultEventBus bus = new DefaultEventBus(false);
    private final DefaultInput all = new DefaultInput(time, bus);
    private final DefaultPlayerInputs seats = new DefaultPlayerInputs(time, bus, all);
    private Lobby lobby;
    private boolean began;

    @BeforeEach
    void setUp() throws IOException {
        seats.setGamepads(new GamepadList() {
            @Override
            public int refresh() {
                return pads.size();
            }

            @Override
            public String id(int gamepad) {
                return "pad " + System.identityHashCode(pads.get(gamepad));
            }

            @Override
            public String name(int gamepad) {
                return "Pad";
            }

            @Override
            public void read(int gamepad, float[] values) {
                System.arraycopy(pads.get(gamepad), 0, values, 0, values.length);
            }
        });
        for (int i = 0; i < 3; i++) {
            pads.add(new float[InputNames.PAD_COUNT]);
        }
        all.setBindings(InputBindings.parse(new JsonReader().parse(Files.readString(Path.of("assets/input.json"))),
                "input.json"));
        all.pushContext("lobby");
        lobby = new Lobby(seats);
        frame();
    }

    private void frame() {
        all.beginFrame();
        bus.flush();
        began = lobby.update();
    }

    private void tap(float[] pad, String button) {
        pad[InputNames.PAD_NAMES.indexOf(button)] = 1f;
        frame();
        boolean now = began;
        pad[InputNames.PAD_NAMES.indexOf(button)] = 0f;
        frame();
        began |= now;
    }

    @Test
    void itBeginsWhenEverybodyHereIsReady() {
        assertThat(began).as("nobody is here").isFalse();
        tap(pads.get(0), "PAD_START");
        assertThat(seats.isTaken(0)).isTrue();
        assertThat(lobby.isReady(0)).as("joining is not yet being ready").isFalse();
        tap(pads.get(1), "PAD_A");
        assertThat(seats.count()).isEqualTo(2);
        tap(pads.get(0), "PAD_A");
        assertThat(lobby.isReady(0)).isTrue();
        assertThat(began).isFalse();
        tap(pads.get(1), "PAD_A");
        assertThat(began).isTrue();
    }

    @Test
    void oneMayPlayAloneAndTheReadyMayThinkAgain() {
        tap(pads.get(2), "PAD_START");
        tap(pads.get(0), "PAD_START");
        tap(pads.get(2), "PAD_A");
        tap(pads.get(2), "PAD_A");
        assertThat(lobby.isReady(0)).isFalse();
        tap(pads.get(2), "PAD_A");
        tap(pads.get(0), "PAD_BACK");   // the other leaves
        assertThat(seats.count()).isEqualTo(1);
        assertThat(began).isTrue();
    }

    @Test
    void aGamepadThatIsAwayHoldsTheGameBackUntilItReturns() {
        float[] pad = pads.get(0);
        tap(pad, "PAD_START");
        tap(pads.get(1), "PAD_START");
        tap(pad, "PAD_A");
        pads.remove(pad);
        frame();
        assertThat(seats.isLost(0)).isTrue();
        tap(pads.get(0), "PAD_A");
        assertThat(began).isFalse();
        pads.add(pad);
        frame();
        tap(pad, "PAD_START");
        assertThat(seats.isLost(0)).isFalse();
        assertThat(began).isTrue();
    }
}
