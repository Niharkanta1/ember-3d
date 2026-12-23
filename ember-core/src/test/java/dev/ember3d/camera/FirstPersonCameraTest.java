package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.input.InputBindings;
import dev.ember3d.render.Model;
import dev.ember3d.render.RenderView;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

/** The eyes of a character (F3-127, criteria 1, 2, 3 and 5) with real input events. */
class FirstPersonCameraTest {

    private static final double FRAME = 1.0 / 60.0;
    private static final String BINDINGS = """
            { "version": 1, "contexts": {
                "gameplay": { "actions": { "jump": ["SPACE"] }, "axes": {
                  "look": { "left": ["LEFT"], "right": ["RIGHT"], "up": ["UP"], "down": ["DOWN"] } } } } }
            """;

    private final CameraHarness h = new CameraHarness();
    private final int hero = h.target(0f, 0f, 0f);
    private final FirstPersonCamera rig;
    private int layers = ~0;

    FirstPersonCameraTest() {
        h.input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        rig = h.world.add(h.world.create(), new FirstPersonCamera());
        rig.target = h.ref(hero);
        rig.targetGrounded = true;
        RenderView view = (RenderView) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {RenderView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "camera" -> h.camera;
                    case "layers" -> layers;
                    case "setLayers" -> {
                        layers = (int) args[0];
                        yield proxy;
                    }
                    default -> throw new AssertionError(method.getName());
                });
        h.world.addSystem(new FirstPersonCameraSystem(h.world, view, h.time, h.input));
    }

    private void drag(int fromX, int byX, int byY) {
        h.source.touchDown(fromX, 300, 0, Buttons.LEFT);
        h.frame(FRAME);
        h.source.touchDragged(fromX + byX, 300 + byY, 0);
        h.frame(FRAME);
        h.source.touchUp(fromX + byX, 300 + byY, 0, Buttons.LEFT);
        h.frame(FRAME);
    }

    @Test
    void itLooksOutOfTheEyes() {
        rig.yaw = 90f;
        h.frame(FRAME);
        assertThat(h.camera.position.epsilonEquals(new Vector3(0f, 1.6f, 0f), 0.011f)).isTrue();
        assertThat(h.camera.direction.epsilonEquals(new Vector3(1f, 0f, 0f), 1e-3f)).isTrue();
        assertThat(h.camera.fieldOfView).isEqualTo(70f);
        Vector3 eye = new Vector3();
        Vector3 way = new Vector3();
        rig.aim(eye, way);
        assertThat(way.epsilonEquals(h.camera.direction, 1e-4f)).isTrue();
        assertThat(eye.y).isEqualTo(1.6f);
    }

    @Test
    void stickAndFingerTurnItAndThePitchKeepsItsLimits() {
        h.source.keyDown(Keys.RIGHT);
        h.frames(30, FRAME);
        h.source.keyUp(Keys.RIGHT);
        assertThat(rig.yaw).isCloseTo(-100f, within(4f));
        assertThat(h.camera.direction.x).as("to the right, which is -X").isNegative();
        h.source.keyDown(Keys.UP);
        h.frames(120, FRAME);
        h.source.keyUp(Keys.UP);
        assertThat(rig.pitch).isEqualTo(85f);
        assertThat(h.camera.direction.y).isGreaterThan(0.99f);
        h.frame(FRAME);
        rig.pitch = 0f;
        float yaw = rig.yaw;
        drag(200, 100, 50);
        assertThat(rig.yaw).as("the left half is not for looking").isEqualTo(yaw);
        drag(900, 100, 50);
        assertThat(rig.yaw).isCloseTo(yaw - 12f, within(0.01f));
        assertThat(rig.pitch).as("a finger down looks down").isCloseTo(-6f, within(0.01f));
    }

    @Test
    void lookingIsSlowerZoomed() {
        rig.zoom = 1f;
        h.frame(FRAME);
        assertThat(h.camera.fieldOfView).isEqualTo(45f);
        drag(900, 100, 0);
        assertThat(rig.yaw).isBetween(-7.2f, -7f);
    }

    @Test
    void stairsAreEasedAndJumpsAreNot() {
        h.frame(FRAME);
        float before = h.camera.position.y;
        float most = 0f;
        for (int i = 1; i <= 120; i++) {   // 3.5 m/s over steps 0.25 m high and 0.3 m deep
            float z = i * 3.5f / 60f;
            h.move(hero, 0f, 0.25f * (int) (z / 0.3f), z);
            h.frame(FRAME);
            most = Math.max(most, h.camera.position.y - before);
            assertThat(h.camera.position.y).isGreaterThanOrEqualTo(before - 1e-4f);
            before = h.camera.position.y;
        }
        assertThat(most).isLessThan(0.06f);
        h.frames(60, FRAME);
        float stood = h.world.get(hero, dev.ember3d.ecs.Transform.class).position.y;
        assertThat(h.camera.position.y).isCloseTo(stood + 1.6f, within(0.001f));
        rig.targetGrounded = false;
        h.move(hero, 0f, stood + 0.2f, 7f);
        h.frame(FRAME);
        assertThat(h.camera.position.y).as("a jump").isCloseTo(stood + 1.8f, within(0.001f));
    }

    @Test
    void aPlatformCarriesTheEyesAtOnce() {
        h.frame(FRAME);
        rig.targetCarried.set(0f, 6f, 0f);
        for (int i = 1; i <= 30; i++) {
            h.move(hero, 0f, i * 0.1f, 0f);
            h.frame(FRAME);
            assertThat(h.camera.position.y).isCloseTo(1.6f + i * 0.1f, within(0.001f));
        }
    }

    @Test
    void aKickComesBackByItsShare() {
        h.frame(FRAME);
        rig.kick(2f, 1f);
        assertThat(rig.pitch).isEqualTo(2f);
        assertThat(rig.yaw).isEqualTo(-1f);
        h.frames(120, FRAME);
        assertThat(rig.pitch).isCloseTo(0.6f, within(0.01f));
        assertThat(rig.yaw).isCloseTo(-0.3f, within(0.01f));
    }

    @Test
    void whatThePlayerPullsDownDoesNotComeBackAgain() {
        h.frame(FRAME);
        rig.kickReturnShare = 1f;
        rig.kickReturn = 0.001f;   // all but still while the player pulls
        rig.kick(6f, 0f);
        drag(900, 0, 50);
        assertThat(rig.pitch).isCloseTo(0f, within(0.05f));
        rig.kickReturn = 8f;
        h.frames(120, FRAME);
        assertThat(rig.pitch).isCloseTo(0f, within(0.05f));
    }

    @Test
    void itsOwnModelsAreLeftOutOfThisViewOnly() {
        Model body = h.world.add(hero, new Model("model.hero"));
        int hat = h.target(0f, 0f, 0f);
        Model worn = h.world.add(hat, new Model("model.hat"));
        worn.layer = 2;
        h.world.transforms().setParent(hat, hero);
        h.frame(FRAME);
        assertThat(body.layer).isEqualTo(31);
        assertThat(worn.layer).isEqualTo(31);
        assertThat(body.visible).as("its shadow stays").isTrue();
        assertThat(layers & 1 << 31).isZero();
        rig.enabled = false;
        h.frame(FRAME);
        assertThat(body.layer).isZero();
        assertThat(worn.layer).isEqualTo(2);
    }

    @Test
    void withoutATargetItStaysWhereItIs() {
        h.frame(FRAME);
        h.world.destroy(hero);
        h.frame(FRAME);
        assertThat(h.camera.position.y).isCloseTo(1.6f, within(0.001f));
    }
}
