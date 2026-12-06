package dev.ember3d.input.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.TwinStick;
import dev.ember3d.input.TwinStick.AimSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Twin-stick controls (F3-027) over keys, a fake pad, the mouse through a top-down camera, and the touch sticks.
 * The camera looks along +Z from (0, 10, -10) at the origin, on an 800 x 600 window: the centre pixel is the origin.
 */
class TwinStickTest {

    static final String BINDINGS = """
            { "version": 1, "contexts": {
                "gameplay": {
                  "actions": { "fire": ["MOUSE_LEFT", "PAD_R2", "SPACE"] },
                  "axes": {
                    "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
                              "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] },
                    "aim": { "left": ["LEFT", "PAD_RSTICK_LEFT"], "right": ["RIGHT", "PAD_RSTICK_RIGHT"],
                             "up": ["UP", "PAD_RSTICK_UP"], "down": ["DOWN", "PAD_RSTICK_DOWN"] } } } },
              "touchControls": {
                "joystick": { "axis": "move", "mode": "floating" },
                "aimStick": { "axis": "aim", "radius": 50, "deadZone": 0.2, "fire": "fire", "fireAt": 0.5 } } }
            """;

    static final float EPS = 1e-3f;

    @BeforeAll
    static void loadNatives() {
        GdxNativesLoader.load();
    }

    final DefaultInput input = new DefaultInput(new TimeState(1f / 60f), new DefaultEventBus(false));
    final GdxInputSource src = input.source();
    final GamepadInputTest.FakePad pad = new GamepadInputTest.FakePad();
    final TwinStick stick = new TwinStick(input, "move", "aim", "fire");
    final Vector2 v = new Vector2();
    final Vector3 p = new Vector3();
    final PerspectiveCamera camera = new PerspectiveCamera(60f, 800f, 600f);

    TwinStickTest() {
        input.setGamepadSource(pad);
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "controls.json"));
        input.setScreenSize(800f, 600f);
        camera.position.set(0f, 10f, -10f);
        camera.lookAt(0f, 0f, 0f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.update();
        input.setPointerRays(new CameraPointerRays(camera).setViewport(0, 0, 800, 600));
    }

    void frame(float x, float z) {
        input.beginFrame();
        stick.update(x, 0f, z);
    }

    void rightStick(float x, float y) {
        pad.set("PAD_RSTICK_LEFT", Math.max(0f, -x));
        pad.set("PAD_RSTICK_RIGHT", Math.max(0f, x));
        pad.set("PAD_RSTICK_UP", Math.max(0f, y));
        pad.set("PAD_RSTICK_DOWN", Math.max(0f, -y));
    }

    static void close(Vector2 actual, float x, float y) {
        assertThat(actual.x).isCloseTo(x, within(EPS));
        assertThat(actual.y).isCloseTo(y, within(EPS));
    }

    @Test
    void moveTurnsWithTheViewYawAndKeepsAnalogLength() {   // criterion 1
        frame(0f, 0f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.NONE);
        close(stick.aim(v), 0f, 1f);   // the view's forward before any input
        src.keyDown(Keys.W);
        frame(0f, 0f);
        close(stick.move(v), 0f, 1f);   // up is away from the camera: +Z
        src.keyUp(Keys.W);
        src.keyDown(Keys.D);
        frame(0f, 0f);
        close(stick.move(v), -1f, 0f);   // screen right is -X at yaw 0
        stick.viewYaw = 90f;
        src.keyUp(Keys.D);
        src.keyDown(Keys.W);
        frame(0f, 0f);
        close(stick.move(v), 1f, 0f);
        src.keyUp(Keys.W);
        stick.viewYaw = 0f;
        pad.stick(0f, 0.6f);   // the left stick, half-way: length kept
        frame(0f, 0f);
        assertThat(stick.move(v).len()).isBetween(0.3f, 0.6f);
        assertThat(stick.move(v).y).isPositive();
    }

    @Test
    void aStickAimsAndReleasingKeepsTheAim() {   // criterion 2
        stick.aimFollowsMove = false;
        rightStick(1f, 0f);
        frame(0f, 0f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.STICK);
        assertThat(stick.aiming()).isTrue();
        close(stick.aim(v), -1f, 0f);
        rightStick(0f, 0f);
        frame(0f, 0f);
        assertThat(stick.aiming()).isFalse();
        close(stick.aim(v), -1f, 0f);
        stick.viewYaw = 90f;
        src.keyDown(Keys.UP);   // keys bound to the aim axis count as a stick
        frame(0f, 0f);
        close(stick.aim(v), 1f, 0f);
    }

    @Test
    void theMouseAimsAtItsGroundPointAndFollowsThePlayer() {   // criterion 3
        frame(0f, 0f);
        src.mouseMoved(400, 300);
        frame(0f, -3f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.MOUSE);
        assertThat(stick.aiming()).isTrue();
        close(stick.aim(v), 0f, 1f);   // the centre pixel is the origin, ahead of the player
        stick.aimPoint(p);
        assertThat(p.x).isCloseTo(0f, within(EPS));
        assertThat(p.z).isCloseTo(0f, within(EPS));
        frame(3f, 0f);   // only the player moves: the aim follows
        close(stick.aim(v), -1f, 0f);
        frame(0.1f, 0f);   // closer than minMouseDistance: the aim is kept
        close(stick.aim(v), -1f, 0f);
        src.mouseMoved(200, 300);
        frame(0f, 0f);
        assertThat(stick.aim(v).x).isPositive();   // left of centre is +X at yaw 0
        input.pointerOnPlane(0f, p);
        Vector2 expected = new Vector2(p.x, p.z).nor();
        close(stick.aim(v), expected.x, expected.y);
    }

    @Test
    void aStickTakesOverAndTheMouseOnlyWhenItMoves() {   // criterion 4
        frame(0f, -3f);
        src.mouseMoved(400, 300);
        frame(0f, -3f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.MOUSE);
        rightStick(1f, 0f);
        frame(0f, -3f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.STICK);
        rightStick(0f, 0f);
        frame(0f, -3f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.STICK);
        close(stick.aim(v), -1f, 0f);
        src.mouseMoved(401, 300);
        frame(0f, -3f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.MOUSE);
    }

    @Test
    void withTouchControlsShownThePointerNeverAims() {   // criterion 4
        input.setTouchControlsVisible(true);
        stick.aimFollowsMove = false;   // the joystick below must not turn the aim
        frame(0f, 0f);
        src.touchDown(600, 300, 1, Buttons.LEFT);   // the aim stick, on the right half
        frame(0f, 0f);
        src.touchDragged(650, 300, 1);   // full right: aims and fires
        frame(0f, 0f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.STICK);
        close(stick.aim(v), -1f, 0f);
        assertThat(stick.firing()).isTrue();
        src.touchUp(650, 300, 1, Buttons.LEFT);
        frame(0f, 0f);
        assertThat(stick.firing()).isFalse();
        src.touchDown(100, 300, 0, Buttons.LEFT);   // pointer 0 moves the pointer position
        frame(0f, 0f);
        src.touchDragged(120, 280, 0);
        frame(0f, 0f);
        assertThat(stick.aimSource()).isEqualTo(AimSource.STICK);
        close(stick.aim(v), -1f, 0f);
    }

    @Test
    void theAimFollowsTheMoveWithoutAimInput() {   // criterion 5
        src.keyDown(Keys.D);
        frame(0f, 0f);
        close(stick.aim(v), -1f, 0f);
        src.keyUp(Keys.D);
        frame(0f, 0f);
        close(stick.aim(v), -1f, 0f);
        stick.aimFollowsMove = false;
        src.keyDown(Keys.A);
        frame(0f, 0f);
        close(stick.aim(v), -1f, 0f);
        stick.aimFollowsMove = true;
        src.mouseMoved(400, 300);
        frame(0f, -3f);   // the mouse source: moving does not turn the aim
        frame(0f, -3f);
        close(stick.aim(v), 0f, 1f);
    }

    @Test
    void firingFollowsTheAction() {   // criterion 6
        frame(0f, 0f);
        assertThat(stick.firing()).isFalse();
        src.touchDown(400, 300, 0, Buttons.LEFT);
        frame(0f, 0f);
        assertThat(stick.firing()).isTrue();
        src.touchUp(400, 300, 0, Buttons.LEFT);
        frame(0f, 0f);
        assertThat(stick.firing()).isFalse();
        pad.set("PAD_R2", 1f);
        frame(0f, 0f);
        assertThat(stick.firing()).isTrue();
    }

    @Test
    void snapAimPullsTowardsTheNearestTargetInTheCone() {   // criterion 7
        float[] targets = {10f, 10f, 0f, 20f, 1f, 6f, 0f, -5f};   // far, too far, nearest in cone, behind
        rightStick(0f, 1f);
        frame(0f, 0f);
        assertThat(stick.snapAim(targets, 4, 30f, 12f, 1f)).isEqualTo(2);
        Vector2 expected = new Vector2(1f, 6f).nor();
        close(stick.aim(v), expected.x, expected.y);
        frame(0f, 0f);   // half strength: half the angle
        assertThat(stick.snapAim(targets, 4, 30f, 12f, 0.5f)).isEqualTo(2);
        float half = (float) Math.atan2(1, 6) * 0.5f;
        close(stick.aim(v), (float) Math.sin(half), (float) Math.cos(half));
        frame(0f, 0f);
        assertThat(stick.snapAim(targets, 4, 10f, 12f, 1f)).isEqualTo(-1);   // 9.5 degrees off a 10 degree cone
        close(stick.aim(v), 0f, 1f);
        assertThat(stick.snapAim(targets, 1, 360f, 12f, 1f)).isEqualTo(-1);   // out of range
        assertThatThrownBy(() -> stick.snapAim(targets, 5, 30f, 12f, 1f))
                .isInstanceOf(IllegalArgumentException.class);
        rightStick(0f, 0f);
        src.mouseMoved(400, 300);
        frame(0f, -3f);
        assertThat(stick.snapAim(targets, 4, 360f, 100f, 1f)).as("never with the mouse").isEqualTo(-1);
    }

    @Test
    void aimPointLiesAheadForSticks() {   // criterion 8
        stick.stickReach = 5f;
        rightStick(-1f, 0f);
        frame(1f, 2f);
        stick.aimPoint(p);
        assertThat(p.x).isCloseTo(6f, within(EPS));
        assertThat(p.z).isCloseTo(2f, within(EPS));
    }
}
