package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.Test;

/** Room for a camera among planar colliders (F3-066). */
class PlanarCameraProbeTest {

    private final World world = new World(true);
    private final Collision collision = new Collision(world, new DefaultEventBus(false));
    private final PlanarCameraProbe probe = new PlanarCameraProbe(collision);
    private final Vector3 from = new Vector3(0f, 1.4f, 0f);

    private int circle(float z, float radius) {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(0f, 0f, z);
        world.add(entity, new Collider()).radius = radius;
        collision.step();
        return entity;
    }

    private float free(Vector3 direction, int ignore) {
        return probe.free(from, direction.nor(), 5f, 0.25f, ~0, ignore);
    }

    @Test
    void aWallStopsItAlongTheSlantedWay() {
        assertThat(free(new Vector3(0f, 0f, -1f), World.NONE)).isEqualTo(5f);
        circle(-3f, 0.5f);
        assertThat(free(new Vector3(0f, 0f, -1f), World.NONE)).isCloseTo(2.25f, within(1e-3f));
        assertThat(free(new Vector3(0f, 1f, -1f), World.NONE)).isCloseTo(2.25f * 1.4142f, within(1e-3f));
        assertThat(free(new Vector3(0f, 1f, 0f), World.NONE)).as("straight up").isEqualTo(5f);
        assertThat(probe.free(from, new Vector3(0f, 0f, -1f), 5f, 0.25f, 0, World.NONE)).as("no layer").isEqualTo(5f);
    }

    @Test
    void itLooksOnBehindWhatItIgnores() {
        int hero = circle(0f, 0.4f);
        assertThat(free(new Vector3(0f, 0f, -1f), World.NONE)).isZero();
        assertThat(free(new Vector3(0f, 0f, -1f), hero)).isEqualTo(5f);
        circle(-3f, 0.5f);
        assertThat(free(new Vector3(0f, 0f, -1f), hero)).isCloseTo(2.25f, within(1e-3f));
    }
}
