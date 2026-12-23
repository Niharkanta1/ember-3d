package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.LogConfig;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.Renderer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What is held before the camera (F3-128, criteria 3 and 4). */
class ViewModelTest {

    private final CameraHarness h = new CameraHarness();
    private final ViewModel m = new ViewModel();
    private final int gun = h.target(0f, 0f, 0f);
    private int layer = 1;
    private final ViewModelSystem system;

    ViewModelTest() {
        Renderer renderer = (Renderer) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Renderer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "camera" -> h.camera;
                    case "nearLayer" -> layer;
                    case "nearFieldOfView" -> 40f;
                    default -> throw new AssertionError(method.getName());
                });
        system = new ViewModelSystem(h.world, renderer);
        h.world.addSystem(system);
        h.world.add(gun, m);
        h.camera.near = 0.1f;
        look(0f, 0f);
    }

    private void look(float yaw, float pitch) {
        CameraPose.direction(yaw, -pitch, h.camera.direction);
        h.camera.up.set(0f, 1f, 0f);
        h.camera.update();
    }

    /** Where it is from the eyes: right, up, ahead. */
    private Vector3 held() {
        Vector3 to = new Vector3(h.world.get(gun, Transform.class).position).sub(h.camera.position);
        Vector3 right = new Vector3(h.camera.direction).crs(h.camera.up).nor();
        Vector3 up = new Vector3(right).crs(h.camera.direction).nor();
        return new Vector3(to.dot(right), to.dot(up), to.dot(h.camera.direction));
    }

    @Test
    void itIsAtTheHipAndAtTheSightWhereverOneLooks() {
        look(130f, 40f);
        h.frames(120, 1.0 / 60);
        assertThat(held().epsilonEquals(m.hip, 1e-3f)).as(held().toString()).isTrue();
        Vector3 front = h.world.get(gun, Transform.class).getForward(new Vector3());
        assertThat(front.epsilonEquals(h.camera.direction, 1e-3f)).isTrue();
        m.aimed = 1f;
        h.frame(1.0 / 60);
        assertThat(held().epsilonEquals(m.sight, 1e-3f)).as(held().toString()).isTrue();
        m.lowered = 1f;
        h.frame(1.0 / 60);
        assertThat(held().y).isCloseTo(m.sight.y - m.lowerBy, within(1e-3f));
    }

    @Test
    void itStaysBehindATurn() {
        h.frames(2, 1.0 / 60);
        look(-5f, 0f);   // to the right
        h.frame(1.0 / 60);
        assertThat(held().x).isLessThan(m.hip.x - 0.01f);
        h.frames(60, 1.0 / 60);
        assertThat(held().epsilonEquals(m.hip, 1e-3f)).isTrue();
    }

    @Test
    void aKickIsTheSameAtAnySpeedAndSettlesInASecond() {
        List<Float> most = new ArrayList<>();
        for (int fps : new int[] {30, 60, 144}) {
            h.frames(2, 1.0 / fps);
            m.kick();
            float farthest = 0f;
            for (int i = 0; i < fps; i++) {
                h.frame(1.0 / fps);
                farthest = Math.max(farthest, m.hip.z - held().z);
            }
            most.add(farthest);
            assertThat(held().epsilonEquals(m.hip, 1e-3f)).as(fps + " frames").isTrue();
        }
        assertThat(most.get(1)).isCloseTo(m.kick, within(m.kick * 0.1f));
        assertThat(most.get(0)).isCloseTo(most.get(2), within(m.kick * 0.1f));
    }

    @Test
    void itBobsWithTheWalkAndNotInTheAir() {
        h.frames(2, 1.0 / 60);
        float aside = 0f;
        for (int i = 0; i < 120; i++) {
            h.camera.position.z += 4f / 60f;
            h.camera.update();
            h.frame(1.0 / 60);
            aside = Math.max(aside, Math.abs(held().x - m.hip.x));
        }
        assertThat(aside).isBetween(0.007f, 0.011f);
        m.walking = false;
        h.frames(120, 1.0 / 60);
        assertThat(held().epsilonEquals(m.hip, 1e-3f)).isTrue();
    }

    @Test
    void theMuzzleIsWhereItIsSeen() {
        look(70f, 20f);
        h.frames(60, 1.0 / 60);
        for (float aimed : new float[] {0f, 1f}) {
            m.aimed = aimed;
            h.frame(1.0 / 60);
            PerspectiveCamera near = new PerspectiveCamera(40f, 1280f, 720f);
            near.near = 0.01f;
            near.position.set(h.camera.position);
            near.direction.set(h.camera.direction);
            near.up.set(h.camera.up);
            near.update();
            Vector3 drawn = near.project(new Vector3(m.muzzle).mul(h.world.transforms().getWorldMatrix(gun,
                    new com.badlogic.gdx.math.Matrix4())), 0f, 0f, 1280f, 720f);
            Vector3 out = new Vector3();
            system.muzzle(gun, out);
            Vector3 seen = h.camera.project(new Vector3(out), 0f, 0f, 1280f, 720f);
            assertThat(seen.x).isCloseTo(drawn.x, within(1f));
            assertThat(seen.y).isCloseTo(drawn.y, within(1f));
        }
    }

    @Test
    void withoutANearLayerItSaysSoOnce() {
        layer = -1;
        List<String> lines = new ArrayList<>();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((level, category, message, error) -> lines.add(message));
        try {
            h.frames(3, 1.0 / 60);
        } finally {
            LogConfig.resetToDefaults();
        }
        assertThat(lines).hasSize(1).first().asString().contains("setNearLayer");
    }
}
