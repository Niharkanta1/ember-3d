package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Zones that change a rig (F3-066, criterion 6), and that neither new rig allocates. */
class CameraZoneTest {

    private static final double FRAME = 1.0 / 60.0;

    private final CameraHarness h = new CameraHarness();
    private final int hero = h.target(0f, 0f, 0f);

    private CameraZone zone(float x, float size) {
        int entity = h.target(x, 1f, 0f);
        h.world.get(entity, Transform.class).scale.set(size, 4f, size);
        return h.world.add(entity, new CameraZone());
    }

    private FollowCamera follow() {
        FollowCamera rig = h.world.add(h.world.create(), new FollowCamera());
        rig.lookAxis = null;
        rig.returnSpeed = 0f;
        rig.target = h.ref(hero);
        h.world.addSystem(new FollowCameraSystem(h.world, h.camera, h.time, h.input, null));
        return rig;
    }

    @Test
    void itBlendsInAndOutAndGivesEverythingBack() {
        FollowCamera rig = follow();
        rig.yaw = 33.3f;
        rig.pitch = 12.3f;
        CameraZone zone = zone(10f, 4f);
        zone.distance = 9f;
        zone.pitch = 45f;
        zone.fixedYaw = true;
        zone.yaw = -150f;
        zone.fieldOfView = 80f;
        h.frames(10, FRAME);
        h.move(hero, 10f, 0f, 0f);
        h.frame(FRAME);
        assertThat(rig.actualDistance).isCloseTo(5f, within(0.05f));
        float before = rig.actualDistance;
        for (int i = 0; i < 46; i++) {
            h.frame(FRAME);
            assertThat(rig.actualDistance - before).isBetween(0f, 0.15f);
            before = rig.actualDistance;
        }
        h.frames(3, FRAME);
        assertThat(rig.actualDistance).isEqualTo(9f);
        assertThat(h.camera.fieldOfView).isEqualTo(80f);
        assertThat(h.camera.direction.x).isCloseTo((float) (Math.sin(Math.toRadians(-150)) * Math.cos(Math.toRadians(45))),
                within(1e-3f));
        assertThat(rig.yaw).as("its own value is untouched").isEqualTo(33.3f);
        h.move(hero, 0f, 0f, 0f);
        h.frames(60, FRAME);
        assertThat(rig.view.yaw).isEqualTo(33.3f);
        assertThat(rig.view.pitch).isEqualTo(12.3f);
        assertThat(rig.actualDistance).isEqualTo(5f);
        assertThat(h.camera.fieldOfView).isEqualTo(60f);
    }

    @Test
    void theHigherPriorityWinsAndATurnedBoxIsRespected() {
        FollowCamera rig = follow();
        CameraZone wide = zone(0f, 10f);
        wide.distance = 10f;
        CameraZone narrow = zone(0f, 2f);
        narrow.distance = 2f;
        narrow.priority = 1;
        h.frames(60, FRAME);
        assertThat(rig.actualDistance).isEqualTo(2f);
        h.move(hero, 1.2f, 0f, 0f);
        h.frames(60, FRAME);
        assertThat(rig.actualDistance).isEqualTo(10f);
        h.world.get(h.world.family(CameraZone.class).entities().get(1), Transform.class).setRotation(45f, 0f, 0f);
        h.frames(60, FRAME);
        assertThat(rig.actualDistance).as("its corner is 1.41 m out now").isEqualTo(2f);
        wide.blend = 0f;
        h.move(hero, 4f, 0f, 0f);
        h.frame(FRAME);
        assertThat(rig.actualDistance).as("no time to blend").isEqualTo(10f);
    }

    @Test
    void aZoneLimitsTheSideCamera() {
        SideCamera rig = h.world.add(h.world.create(), new SideCamera());
        rig.target = h.ref(hero);
        rig.pitch = 0f;
        rig.bounds = new Rectangle(-100f, -100f, 200f, 200f);
        h.world.addSystem(new SideCameraSystem(h.world, h.camera, h.time));
        CameraZone zone = zone(40f, 40f);   // 20 to 60 along X, 1 m to -1 and 3 m up
        zone.limits = true;
        zone.distance = 4f;
        h.move(hero, 19f, 0f, 0f);
        h.frames(60, FRAME);
        Vector3 before = new Vector3(rig.focus);
        for (int i = 0; i < 120; i++) {
            h.move(hero, 19f + i * 0.02f, 0f, 0f);
            h.frame(FRAME);
            assertThat(rig.focus.dst(before)).as("frame " + i).isLessThan(0.25f);
            before.set(rig.focus);
        }
        float halfHeight = 4f * (float) Math.tan(Math.toRadians(20));
        assertThat(rig.focus.x).isGreaterThanOrEqualTo(20f + halfHeight * 1280f / 720f - 1e-3f);
        assertThat(rig.focus.y).isBetween(-1f + halfHeight - 1e-3f, 3f - halfHeight + 1e-3f);
    }

    @Test
    void theNewRigsDoNotAllocate() {
        FollowCamera follow = follow();
        follow.lookAxis = null;
        SideCamera side = h.world.add(h.world.create(), new SideCamera());
        side.target = h.ref(hero);
        side.bounds = new Rectangle(-100f, -100f, 200f, 200f);
        h.world.addSystem(new SideCameraSystem(h.world, h.camera, h.time));
        zone(1f, 2f).limits = true;
        zone(2f, 2f).distance = 3f;
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);   // the first call allocates
        for (int i = 0; i < 4000; i++) {
            if (i == 3000) {
                before = threads.getThreadAllocatedBytes(id);
            }
            follow.enabled = (i & 1) == 0;
            side.enabled = !follow.enabled;
            h.move(hero, (i % 400) * 0.01f, 0f, 0f);
            h.world.runPhase(Phase.LATE, h.time);
        }
        assertThat(threads.getThreadAllocatedBytes(id) - before).as("bytes in 1,000 frames: less than "
                + "an object every second one, as the JVM itself may leave a few").isLessThan(4000L);
    }
}
