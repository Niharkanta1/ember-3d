package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Noise;
import org.junit.jupiter.api.Test;

/** Hearing (F3-085, criterion 2), on the plane. */
class HearingTest extends AiTestBase {

    @Override
    void addSystems() {
        world.addSystem(new PerceptionSystem(world, new CollisionSenses(world, collision), events));
        world.addSystem(brains);
        world.addSystem(swarm);
    }

    private void noise(float x, float z, float loudness, int source) {
        events.publish(new Noise(x, 1f, z, loudness, source));
        frames(2);
    }

    @Test
    void aShotBehindAWallTurnsItThatWayAndItGoesThere() {
        wall(0f, 0f, 5f, 0.3f);
        buildGrid();
        int me = swarmer(0f, -4f);
        int foe = player(0f, 4f);
        senses(me).range = 2f;
        senses(me).memorySeconds = 10f;
        noise(0f, 4f, 10f, foe);
        assertThat(senses(me).hears).isTrue();
        assertThat(senses(me).target).as("it knows where, not who").isEqualTo(World.NONE);
        assertThat(intent(me).faceZ).isGreaterThan(0.99f);
        assertThat(Math.abs(intent(me).moveX)).as("round the wall").isGreaterThan(0.1f);
        transform(foe).teleport(8f, 0f, -8f);
        frames(300);
        assertThat(transform(me).position.z).isGreaterThan(2f);
        assertThat(senses(me).hears).as("it has been there").isFalse();
        assertThat(intent(me).moveZ).isZero();
    }

    @Test
    void itHearsWithinTheLoudnessAndItsOwnHearing() {
        buildGrid();
        int near = looker(0f, 0f);
        int far = looker(9f, 0f);
        int deaf = looker(0f, 1f);
        senses(deaf).hearing = 0f;
        int keen = looker(-9f, 0f);
        senses(keen).hearing = 2f;
        noise(0f, -2f, 6f, World.NONE);
        assertThat(senses(near).hears).isTrue();
        assertThat(senses(far).hears).isFalse();
        assertThat(senses(deaf).hears).isFalse();
        assertThat(senses(keen).hears).isTrue();
        frames(200);
        assertThat(senses(near).hears).as("forgotten after memorySeconds").isFalse();
    }

    @Test
    void theDeadAndTheNoisesOwnTeamDoNotMind() {
        buildGrid();
        int me = looker(0f, 0f);
        int friend = actor(2f, 0f, 2);
        int dead = looker(1f, 0f);
        world.get(dead, Health.class).dead = true;
        noise(2f, 0f, 9f, friend);
        assertThat(senses(me).hears).isFalse();
        noise(2f, 0f, 9f, World.NONE);
        assertThat(senses(me).hears).isTrue();
        assertThat(senses(dead).hears).isFalse();
    }
}
