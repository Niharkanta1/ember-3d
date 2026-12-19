package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.physics.RigidBody;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Sight over heights (F3-085, criterion 1): a floor at 0 and a terrace at 2 m whose lip is at z = 4, as F3-075's. */
class PhysicsSensesTest {

    private final Ground g = new Ground();
    private final World world = g.world;
    private final PhysicsSenses senses = new PhysicsSenses(g.physics);
    private final Vector3 eye = new Vector3();

    PhysicsSensesTest() {
        g.floor();
        g.box(RigidBody.Type.STATIC, 10f, 1f, 8f, 0f, 1f, 12f);
        world.addSystem(new PerceptionSystem(world, senses, g.events));
    }

    @AfterEach
    void close() {
        g.close();
    }

    private int actor(float x, float y, float z, int team) {
        int e = g.hero(x, y, z);
        world.add(e, new Team()).id = team;
        world.add(e, new Health());
        return e;
    }

    private int enemy(float x, float y, float z) {
        int e = actor(x, y, z, 2);
        Senses s = world.add(e, new Senses());
        s.eyeHeight = 1.5f;
        s.range = 12f;
        return e;
    }

    private int seen(int enemy) {
        g.seconds(0.3f);
        Senses s = world.get(enemy, Senses.class);
        return s.seeing ? s.target : World.NONE;
    }

    @Test
    void fromTheTerraceItSeesThePlayerInTheOpenButNotUnderTheLip() {
        int enemy = enemy(0f, 2f, 8f);
        int player = actor(0f, 0f, -3f, 1);
        assertThat(seen(enemy)).isEqualTo(player);
        g.at(player).teleport(0f, 0f, 3f);
        assertThat(seen(enemy)).as("behind the lip").isEqualTo(World.NONE);
    }

    @Test
    void fromBelowItSeesAHeadOverTheLip() {
        int enemy = enemy(0f, 0f, 0.4f);
        world.get(enemy, Senses.class).range = 18f;
        int player = actor(0f, 2f, 13.7f, 1);
        assertThat(seen(enemy)).as("the chest is hidden, the head is not").isEqualTo(player);
        g.at(player).teleport(0f, 2f, 16f);
        assertThat(seen(enemy)).isEqualTo(World.NONE);
    }

    @Test
    void othersDoNotBlockSightButWallsAndCratesDo() {
        int enemy = enemy(0f, 0f, -8f);
        int player = actor(0f, 0f, 2f, 1);
        actor(0f, 0f, -6f, 2);
        actor(0f, 0f, -4f, 2);
        assertThat(seen(enemy)).isEqualTo(player);
        int crate = g.box(RigidBody.Type.DYNAMIC, 0.5f, 1f, 0.5f, 0f, 1f, 0f);
        assertThat(seen(enemy)).isEqualTo(World.NONE);
        world.destroy(crate);
        assertThat(seen(enemy)).isEqualTo(player);
    }

    @Test
    void aDifferenceInHeightDoesNotShortenTheRange() {
        g.box(RigidBody.Type.STATIC, 0.5f, 5f, 0.5f, 5f, 5f, -5f);
        int enemy = enemy(5f, 10f, -5f);
        int player = actor(5f, 0f, -16.5f, 1);   // 11.5 m over the ground, 15 m through the air
        assertThat(seen(enemy)).isEqualTo(player);
    }

    @Test
    void sightMakesNoGarbage() {
        int enemy = enemy(0f, 0f, 0.4f);
        int player = actor(0f, 2f, 10f, 1);
        actor(0f, 0f, 1.5f, 2);
        g.seconds(0.2f);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 4_000; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            senses.sees(enemy, eye.set(0f, 1.5f, 0.4f), player, ~0);
            if (i >= 2_000) {   // the first pass warms the measuring itself
                allocated += threads.getThreadAllocatedBytes(id) - before;
            }
        }
        assertThat(allocated / 2_000).as("bytes a call; the JVM itself may make a few hundred once").isZero();
    }
}
