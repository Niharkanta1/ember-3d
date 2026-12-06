package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.TwinStick;
import dev.ember3d.input.internal.CameraPointerRays;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.GamepadSource;
import dev.ember3d.input.internal.GdxInputSource;
import dev.ember3d.input.internal.InputNames;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The twin-stick control (F3-028), criteria 6-7: keys, a fake pad and the mouse through a top-down camera. */
class TwinStickControlTest extends CharacterTestBase {

    static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": {
                "actions": { "fire": ["MOUSE_LEFT", "PAD_R2"], "dodge": ["SPACE", "PAD_A"] },
                "axes": {
                  "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
                            "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] },
                  "aim": { "left": ["LEFT", "PAD_RSTICK_LEFT"], "right": ["RIGHT", "PAD_RSTICK_RIGHT"],
                           "up": ["UP", "PAD_RSTICK_UP"], "down": ["DOWN", "PAD_RSTICK_DOWN"] } } } } }
            """;
    static final float EPS = 1e-3f;

    /** A pad whose inputs the test sets. */
    static final class FakePad implements GamepadSource {
        final float[] values = new float[InputNames.PAD_COUNT];

        void set(String input, float value) {
            values[InputNames.PAD_NAMES.indexOf(input)] = value;
        }

        void rightStick(float x, float y) {
            set("PAD_RSTICK_LEFT", Math.max(0f, -x));
            set("PAD_RSTICK_RIGHT", Math.max(0f, x));
            set("PAD_RSTICK_UP", Math.max(0f, y));
            set("PAD_RSTICK_DOWN", Math.max(0f, -y));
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

    final DefaultInput input = new DefaultInput(time, events);
    final GdxInputSource src = input.source();
    final FakePad pad = new FakePad();
    final int player;
    final TwinStickControl control;
    final CharacterMotor motor;

    TwinStickControlTest() {
        input.setGamepadSource(pad);
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "controls.json"));
        input.setScreenSize(800f, 600f);
        PerspectiveCamera camera = new PerspectiveCamera(60f, 800f, 600f);   // looks along +Z at the origin
        camera.position.set(0f, 10f, -10f);
        camera.lookAt(0f, 0f, 0f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.update();
        input.setPointerRays(new CameraPointerRays(camera).setViewport(0, 0, 800, 600));
        world.addSystem(new TwinStickControlSystem(world, input));
        player = character(0f, 0f);
        world.add(player, new Team()).id = 1;
        control = world.add(player, new TwinStickControl());
        control.aimHeight = 0f;
        motor = motor(player);
        motor.acceleration = 0f;
    }

    @Override
    void beforePhase(Phase phase) {
        if (phase == Phase.INPUT) {
            input.beginFrame();
        }
    }

    @Test
    void theMoveAxisDrivesTheMotorUnderTheViewYaw() {   // criterion 6
        src.keyDown(Keys.W);
        frames(1);
        assertThat(motor.moveZ).isCloseTo(1f, within(EPS));
        assertThat(transform(player).position.z).isCloseTo(0.1f, within(EPS));   // the same frame's step
        control.viewYaw = 90f;
        frames(1);
        assertThat(motor.moveX).isCloseTo(1f, within(EPS));
        assertThat(motor.faceX).isZero();   // not aiming: the motor faces its motion
    }

    @Test
    void aimingFacesTheAimAndFiringAndDodgingFollowTheActions() {   // criterion 6
        pad.rightStick(1f, 0f);
        frames(1);
        assertThat(control.aimSource).isEqualTo(TwinStick.AimSource.STICK);
        assertThat(control.aiming).isTrue();
        assertThat(control.aimX).isCloseTo(-1f, within(EPS));   // stick right is -X at yaw 0
        assertThat(motor.faceX).isCloseTo(-1f, within(EPS));
        assertThat(control.aimPoint.x).isCloseTo(-4f, within(EPS));
        pad.rightStick(0f, 0f);
        pad.set("PAD_R2", 1f);
        frames(1);
        assertThat(control.aiming).isFalse();
        assertThat(control.firing).isTrue();
        assertThat(motor.faceX).isCloseTo(-1f, within(EPS));   // firing faces the aim too
        pad.set("PAD_R2", 0f);
        frames(1);
        assertThat(motor.faceX).isZero();

        src.keyDown(Keys.SPACE);
        frames(1);
        assertThat(motor.dodges).isEqualTo(1);
        frames(60);   // held: one dodge only
        assertThat(motor.dodges).isEqualTo(1);

        src.mouseMoved(400, 300);   // the centre pixel is the origin
        transform(player).teleport(0f, 0f, -3f);
        frames(1);
        assertThat(control.aimSource).isEqualTo(TwinStick.AimSource.MOUSE);
        assertThat(control.aimZ).isCloseTo(1f, within(0.01f));
        assertThat(control.aimPoint.z).isCloseTo(0f, within(0.01f));
    }

    @Test
    void stickAimSnapsToLivingOtherTeams() {   // criterion 7
        int foe = target(1f, 6f, 2);
        target(0f, 3f, 1);   // a teammate, nearer and straight ahead
        int dead = target(-0.5f, 4f, 2);
        world.get(dead, Health.class).dead = true;
        control.snapStrength = 1f;
        control.snapRange = 20f;
        frames(1);
        transform(player).teleport(0f, 0f, 0f);
        pad.rightStick(0f, 1f);
        frames(1);
        Vector2 expected = new Vector2(1f, 6f).nor();
        assertThat(control.aimX).isCloseTo(expected.x, within(EPS));
        assertThat(control.aimZ).isCloseTo(expected.y, within(EPS));
        assertThat(world.isAlive(foe)).isTrue();
        control.snapStrength = 0f;
        frames(1);
        assertThat(control.aimX).isCloseTo(0f, within(EPS));
    }

    @Test
    void withAnIntentTheControlWritesItInstead() {   // F3-030, criterion 1
        Intent in = world.add(player, new Intent());
        src.keyDown(Keys.D);
        pad.rightStick(1f, 0f);
        pad.set("PAD_R2", 1f);
        frames(1);
        assertThat(in.moveX).isCloseTo(-1f, within(EPS));   // D is -X at yaw 0
        assertThat(in.aimX).isCloseTo(-1f, within(EPS));
        assertThat(in.faceX).isCloseTo(-1f, within(EPS));
        assertThat(in.firing).isTrue();
        assertThat(transform(player).position.x).isLessThan(0f);   // the motor follows the intent
        src.keyDown(Keys.SPACE);
        frames(1);
        assertThat(motor.dodges).isEqualTo(1);
        assertThat(in.dodge).isFalse();
    }

    int target(float x, float z, int team) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Team()).id = team;
        world.add(e, new Health());
        return e;
    }
}
