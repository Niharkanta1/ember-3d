package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Buttons;
import dev.ember3d.core.Phase;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Neither rig system allocates per frame (F3-019, acceptance criterion 9). Desktop JVM only (test code). */
class CameraAllocationTest {

    @Test
    void rigSystemsDoNotAllocatePerFrame() {
        CameraHarness h = new CameraHarness();
        int target = h.target(0f, 0f, 0f);
        int a = h.world.create();
        TopDownCamera topDown = h.world.add(a, new TopDownCamera());
        topDown.target = h.ref(target);
        topDown.lookAhead = 2f;
        topDown.pixelSnap = 4f;
        h.world.add(a, new CameraShake()).addTrauma(1f);
        int b = h.world.create();
        OrbitCamera orbit = h.world.add(b, new OrbitCamera());
        orbit.target = h.ref(target);
        orbit.autoRotate = 10f;
        orbit.enabled = false;   // run both systems, one rig each
        h.world.addSystem(new TopDownCameraSystem(h.world, h.camera, h.time));
        h.world.addSystem(new OrbitCameraSystem(h.world, h.camera, h.time, h.input));
        h.source.touchDown(10, 10, 0, Buttons.LEFT);
        for (int i = 0; i < 400; i++) {   // warm-up, through both rigs' code paths
            orbit.enabled = (i & 1) == 0;
            topDown.enabled = !orbit.enabled;
            frame(h, target, i);
            h.world.runPhase(Phase.LATE, h.time);
        }

        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {   // the JVM itself may leave a few bytes in one
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {   // only the LATE phase, where the rigs run; delta stays 1/60
                orbit.enabled = (i & 1) == 0;
                topDown.enabled = !orbit.enabled;
                h.move(target, i * 0.01f, 0f, 0f);
                h.world.runPhase(Phase.LATE, h.time);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }

        assertThat(allocated).as("bytes allocated over 1,000 frames").isZero();
    }

    @Test
    void theEyesOfACharacterMakeNoGarbage() {   // F3-127
        CameraHarness h = new CameraHarness();
        int target = h.target(0f, 0f, 0f);
        FirstPersonCamera rig = h.world.add(h.world.create(), new FirstPersonCamera());
        rig.target = h.ref(target);
        rig.targetGrounded = true;
        rig.lookAxis = null;
        h.world.addSystem(new FirstPersonCameraSystem(h.world, h.camera, h.time, h.input));
        h.source.touchDown(900, 10, 0, Buttons.LEFT);
        for (int i = 0; i < 400; i++) {
            frame(h, target, i);
            h.world.runPhase(Phase.LATE, h.time);
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                rig.kick(0.1f, 0.05f);
                h.move(target, i * 0.01f, (i / 10) * 0.2f, 0f);
                h.world.runPhase(Phase.LATE, h.time);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes allocated over 1,000 frames").isZero();
    }

    private static void frame(CameraHarness h, int target, int i) {
        h.move(target, i * 0.01f, 0f, 0f);
        h.source.touchDragged(10 + (i % 50), 10, 0);
        h.frame(1.0 / 60.0);
    }
}
