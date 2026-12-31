package dev.ember3d.input.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.controllers.AbstractControllerManager;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.ControllerListener;
import com.badlogic.gdx.controllers.ControllerMapping;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.utils.Array;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Each gamepad read by itself (F3-180), through a made up controller backend. */
class GdxGamepadsTest {

    private static final class Mapping extends ControllerMapping {
        Mapping() {
            super(0, 1, 2, 3, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15);
        }
    }

    private static final class State {
        final String id;
        boolean connected = true;
        final Set<Integer> buttons = new HashSet<>();
        final float[] axes = new float[4];
        boolean broken;

        State(String id) {
            this.id = id;
        }

        Controller controller() {
            Mapping mapping = new Mapping();
            return (Controller) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Controller.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getUniqueId" -> id;
                        case "getName" -> "Same model";
                        case "isConnected" -> connected;
                        case "getMapping" -> mapping;
                        case "getButton" -> {
                            if (broken) {
                                throw new IllegalStateException("gone");
                            }
                            yield buttons.contains((Integer) args[0]);
                        }
                        case "getAxis" -> axes[(Integer) args[0]];
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> null;
                    });
        }
    }

    /** Made by {@link Controllers} by its name. */
    public static final class Manager extends AbstractControllerManager {
        static final Array<Controller> PADS = new Array<>();

        public Manager() {
            controllers.addAll(PADS);
        }

        @Override
        public void addListener(ControllerListener listener) {
        }

        @Override
        public void removeListener(ControllerListener listener) {
        }

        @Override
        public Array<ControllerListener> getListeners() {
            return new Array<>();
        }

        @Override
        public void clearListeners() {
        }
    }

    private Application before;
    private String managerBefore;

    @BeforeEach
    void backend() {
        before = Gdx.app;
        managerBefore = Controllers.preferredManager;
        Manager.PADS.clear();
        Controllers.preferredManager = Manager.class.getName();
        Gdx.app = (Application) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Application.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getType" -> Application.ApplicationType.Desktop;
                    case "getLogLevel" -> 0;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    @AfterEach
    void restore() {
        Gdx.app = before;
        Controllers.preferredManager = managerBefore;
    }

    @Test
    void twoOfOneModelAreToldApart() {
        State a = new State("uuid-a");
        State b = new State(null);
        State away = new State("uuid-c");
        away.connected = false;
        Manager.PADS.addAll(a.controller(), away.controller(), b.controller());
        a.buttons.add(0);
        b.axes[0] = -0.7f;
        b.axes[1] = 0.4f;   // down, as gdx-controllers reports it
        GdxGamepads pads = new GdxGamepads();
        assertThat(pads.refresh()).isEqualTo(2);
        assertThat(pads.id(0)).isEqualTo("uuid-a");
        assertThat(pads.id(1)).startsWith("Same model#").isEqualTo(pads.id(1));
        assertThat(pads.name(1)).isEqualTo("Same model");
        float[] values = new float[InputNames.PAD_COUNT];
        pads.read(0, values);
        assertThat(values[InputNames.PAD_NAMES.indexOf("PAD_A")]).isEqualTo(1f);
        assertThat(values[InputNames.PAD_NAMES.indexOf("PAD_LSTICK_LEFT")]).isZero();
        pads.read(1, values);
        assertThat(values[InputNames.PAD_NAMES.indexOf("PAD_A")]).isZero();
        assertThat(values[InputNames.PAD_NAMES.indexOf("PAD_LSTICK_LEFT")]).isEqualTo(0.7f);
        assertThat(values[InputNames.PAD_NAMES.indexOf("PAD_LSTICK_DOWN")]).isEqualTo(0.4f);

        a.broken = true;
        pads.read(0, values);
        assertThat(values).as("off, and nothing is thrown").containsOnly(0f);
        assertThat(pads.refresh()).isZero();
    }

    @Test
    void withoutAnAppThereAreNone() {
        Gdx.app = null;
        assertThat(new GdxGamepads().refresh()).isZero();
    }
}
