package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.camera.SideCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The camera rigs with a character and real bodies (F3-066, criteria 2, 4, 7 and 8). */
class CameraProbeTest {

    private static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": { "actions": { "jump": ["SPACE"] }, "axes": {
                "look": { "left": ["LEFT"], "right": ["RIGHT"], "up": ["UP"], "down": ["DOWN"] },
                "move": { "left": ["A"], "right": ["D"], "up": ["W"], "down": ["S"] } } } } }
            """;

    static {
        GdxNativesLoader.load();   // a camera multiplies matrices natively
    }

    private final Ground g = new Ground();
    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultInput input = new DefaultInput(time, new DefaultEventBus(false));
    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 1920f, 1080f);
    private final CastHit hit = new CastHit();
    private long nextDelta;
    private final GameLoop loop = new GameLoop(() -> nextDelta, time, phase -> {
        if (phase == Phase.INPUT) {
            input.beginFrame();
        }
        g.world.runPhase(phase, time);
    }, 5);
    private final FollowCamera follow;
    private final SideCamera side;

    CameraProbeTest() {
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        g.floor();
        follow = g.world.add(g.world.create(), new FollowCamera());
        side = g.world.add(g.world.create(), new SideCamera());
        side.enabled = false;
        g.world.addSystem(new CharacterControlsSystem(g.world, input, camera));
        g.world.addSystem(new FollowCameraSystem(g.world, camera, time, input, new PhysicsCameraProbe(g.physics)));
        g.world.addSystem(new SideCameraSystem(g.world, camera, time));
    }

    @AfterEach
    void close() {
        g.close();
    }

    private int player(float x, float y, float z) {
        int hero = g.hero(x, y, z);
        g.world.add(hero, new CharacterControls());
        g.world.add(hero, new Jump());
        follow.target = g.world.ref(hero);
        side.target = follow.target;
        return hero;
    }

    private void frame(double seconds) {
        nextDelta = Math.round(seconds * 1e9);
        loop.frame();
    }

    /** Walks for a while with a key held; no wall may come between the focus and the camera. */
    private void walk(int hero, int key, int look, float seconds) {
        input.source().keyDown(key);
        if (look != 0) {
            input.source().keyDown(look);
        }
        Vector3 way = new Vector3();
        frame(1.0 / 60.0);   // at a start or after a teleport it may be anywhere
        float before = follow.actualDistance;
        for (int i = 0; i < seconds * 60f; i++) {
            frame(1.0 / 60.0);
            way.set(camera.position).sub(follow.focus);
            if (way.len() > 1e-3f) {
                assertThat(g.physics.raycast(follow.focus, way, way.len(), ~0, hero, hit))
                        .as("frame " + i + ": camera at " + camera.position + " looks at " + follow.focus).isFalse();
            }
            assertThat(g.physics.overlapSphere(camera.position, 0.1f, 2, new IntArray()))
                    .as("frame " + i + ": the camera is in a wall").isZero();
            assertThat(follow.actualDistance - before).as("frame " + i + ": no jump outwards").isLessThan(0.4f);
            before = follow.actualDistance;
        }
        input.source().keyUp(key);
        if (look != 0) {
            input.source().keyUp(look);
        }
    }

    private void wall(float hx, float hz, float x, float z) {
        int wall = g.box(RigidBody.Type.STATIC, hx, 2f, hz, x, 2f, z);
        g.world.get(wall, RigidBody.class).layer = 2;
    }

    @Test
    void noWallComesBetweenInARoomACorridorAndBesideAPillar() {
        wall(0.1f, 1.6f, -1.6f, 0f);   // a room of 3 m with a door in +Z
        wall(0.1f, 1.6f, 1.6f, 0f);
        wall(1.6f, 0.1f, 0f, -1.6f);
        wall(0.5f, 0.1f, -1.1f, 1.6f);
        wall(0.5f, 0.1f, 1.1f, 1.6f);
        wall(0.1f, 4f, -0.9f, 5.7f);   // a corridor behind the door, 1.6 m wide
        wall(0.1f, 4f, 0.9f, 5.7f);
        wall(0.4f, 0.4f, 0f, 13f);     // and a pillar
        int hero = player(0f, 0f, 0f);
        walk(hero, Keys.A, 0, 1f);
        walk(hero, Keys.D, Keys.RIGHT, 2f);
        walk(hero, Keys.S, Keys.LEFT, 2f);
        g.at(hero).teleport(0f, 0f, 0f);
        follow.yaw = 0f;
        walk(hero, Keys.W, 0, 2.2f);
        assertThat(g.pos(hero).z).as("through the door").isGreaterThan(5f);
        walk(hero, Keys.W, Keys.UP, 0.7f);
        walk(hero, Keys.S, Keys.RIGHT, 1f);
        follow.yaw = 0f;
        g.at(hero).teleport(0f, 0f, 10f);
        walk(hero, Keys.W, 0, 1.5f);
        for (int i = 0; i < 4; i++) {
            walk(hero, Keys.D, Keys.RIGHT, 1f);
            walk(hero, Keys.W, Keys.LEFT, 1f);
        }
    }

    @Test
    void aSteadyRideDoesNotShakeThePicture() {
        int hero = player(0f, 5.1f, 0f);
        int ferry = g.platform(0f, 5f, 0f, 120f, 0f, 0f);
        PathMover mover = g.world.get(ferry, PathMover.class);
        mover.speed = 4f;
        for (int rig = 0; rig < 2; rig++) {
            follow.enabled = rig == 0;
            side.enabled = rig == 1;
            for (double hertz : new double[] {60, 144, 45}) {
                for (int i = 0; i < hertz * 1.5; i++) {
                    frame(1.0 / hertz);
                }
                float lowX = Float.MAX_VALUE;
                float highX = -Float.MAX_VALUE;
                float lowY = Float.MAX_VALUE;
                float highY = -Float.MAX_VALUE;
                Vector3 p = new Vector3();
                for (int i = 0; i < hertz; i++) {
                    frame(i % 3 == 0 ? 1.1 / hertz : 1.0 / hertz);
                    g.world.transforms().getInterpolatedWorldPosition(hero, time.alpha(), p);
                    camera.project(p.add(0f, 1f, 0f), 0f, 0f, 1920f, 1080f);
                    lowX = Math.min(lowX, p.x);
                    highX = Math.max(highX, p.x);
                    lowY = Math.min(lowY, p.y);
                    highY = Math.max(highY, p.y);
                }
                assertThat(g.walker(hero).ground).isEqualTo(ferry);
                assertThat(g.walker(hero).platformVelocity.x).isCloseTo(4f, within(0.01f));
                assertThat(highX - lowX).as("rig " + rig + " at " + hertz).isLessThan(2f);
                assertThat(highY - lowY).as("rig " + rig + " at " + hertz).isLessThan(2f);
            }
            assertThat(follow.yaw).as("riding does not turn it").isZero();
        }
    }

    @Test
    void aHeldStickWalksStraightWhileTheCameraReturns() {
        int hero = player(0f, 0f, 0f);
        for (int key : new int[] {Keys.D, Keys.S}) {
            for (int i = 0; i < 100; i++) {
                frame(1.0 / 60.0);
            }
            float turned = follow.yaw;
            Vector3 from = new Vector3(g.pos(hero));
            input.source().keyDown(key);
            Vector3 first = new Vector3();
            for (int i = 0; i < 300; i++) {
                frame(1.0 / 60.0);
                Vector3 gone = new Vector3(g.pos(hero)).sub(from);
                if (i == 20) {
                    first.set(gone).nor();
                } else if (i > 20) {
                    assertThat(gone.nor().dot(first)).as("key " + key + ", frame " + i).isGreaterThan(0.9999f);
                }
            }
            assertThat(follow.returning).isTrue();
            assertThat(Math.abs(follow.yaw - turned)).isGreaterThan(key == Keys.D ? 85f : 175f);
            input.source().keyUp(key);
            frame(1.0 / 60.0);
            from.set(g.pos(hero));
            input.source().keyDown(Keys.W);
            for (int i = 0; i < 60; i++) {
                frame(1.0 / 60.0);
            }
            input.source().keyUp(Keys.W);
            Vector3 gone = new Vector3(g.pos(hero)).sub(from).nor();
            assertThat(gone.x * camera.direction.x + gone.z * camera.direction.z)
                    .as("pressed anew, up is away from the camera").isGreaterThan(0.9f);
        }
    }

    @Test
    void aRealJumpDoesNotMoveTheSideCamera() {
        int hero = player(0f, 0f, 0f);
        follow.enabled = false;
        side.enabled = true;
        for (int i = 0; i < 30; i++) {
            frame(1.0 / 60.0);
        }
        float y = camera.position.y;
        input.source().keyDown(Keys.SPACE);
        float top = 0f;
        for (int i = 0; i < 90; i++) {
            frame(1.0 / 60.0);
            top = Math.max(top, g.pos(hero).y);
            assertThat(camera.position.y).isCloseTo(y, within(1e-3f));
        }
        assertThat(top).isGreaterThan(1.5f);
        assertThat(g.world.name(hero)).isNotNull();
        assertThat(hero).isNotEqualTo(World.NONE);
    }
}
