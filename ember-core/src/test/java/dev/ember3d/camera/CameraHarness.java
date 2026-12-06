package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.GdxInputSource;

/** A world, a camera, real input and a real game loop for the camera rig tests (F3-019). */
final class CameraHarness {

    static {
        GdxNativesLoader.load();   // PerspectiveCamera.update multiplies matrices natively
    }

    final TimeState time = new TimeState(1f / 60f);
    final DefaultInput input = new DefaultInput(time, new DefaultEventBus(false));
    final GdxInputSource source = input.source();
    final World world = new World(true);
    final PerspectiveCamera camera = new PerspectiveCamera(60f, 1280f, 720f);
    private long nextDelta;
    private final GameLoop loop = new GameLoop(() -> nextDelta, time, phase -> {
        if (phase == Phase.INPUT) {
            input.beginFrame();
        }
        world.runPhase(phase, time);
    }, 5);

    CameraHarness() {
        input.setScreenSize(1280f, 720f);
    }

    /** Runs one frame of {@code seconds}. */
    void frame(double seconds) {
        nextDelta = Math.round(seconds * 1e9);
        loop.frame();
    }

    void frames(int count, double seconds) {
        for (int i = 0; i < count; i++) {
            frame(seconds);
        }
    }

    /** A target entity at a position, with interpolation settled. */
    int target(float x, float y, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y, z);
        return e;
    }

    /** Moves a target without interpolation, so every alpha sees the new position. */
    void move(int entity, float x, float y, float z) {
        world.get(entity, Transform.class).teleport(x, y, z);
    }

    EntityRef ref(int entity) {
        return world.ref(entity);
    }

    /** The point the camera looks at, at {@code distance} along its direction. */
    Vector3 lookedAt(float distance) {
        return new Vector3(camera.position).mulAdd(camera.direction, distance);
    }
}
