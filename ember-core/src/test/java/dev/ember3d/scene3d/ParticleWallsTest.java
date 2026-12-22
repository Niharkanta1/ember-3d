package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.Test;

/** Particles hit the scene's shapes (F3-120). */
class ParticleWallsTest {

    @Test
    void aSlantedWayStopsAtTheWall() {
        World world = new World(false);
        Collision collision = new Collision(world, new DefaultEventBus(false));
        int e = world.create();
        world.add(e, new Transform()).position.set(5f, 0f, 0f);
        Collider box = world.add(e, new Collider());
        box.shape = Collider.Shape.BOX;
        box.halfX = 1f;
        box.halfZ = 3f;
        collision.step();
        ParticleWalls walls = new ParticleWalls(collision, ~0);
        Vector3 point = new Vector3();
        Vector3 normal = new Vector3();
        assertThat(walls.hit(new Vector3(3f, 0.5f, 0f), new Vector3(5f, 1.5f, 0f), point, normal)).isTrue();
        assertThat(point.x).isCloseTo(4f, within(1e-3f));
        assertThat(point.y).isCloseTo(1f, within(1e-3f));
        assertThat(normal.x).isCloseTo(-1f, within(1e-3f));
        assertThat(walls.hit(new Vector3(3f, 1f, 0f), new Vector3(3.5f, 1f, 0f), point, normal)).isFalse();
        assertThat(walls.hit(new Vector3(3f, 1f, 0f), new Vector3(3f, 0f, 0f), point, normal)).as("down").isFalse();
    }
}
