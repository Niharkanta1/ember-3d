package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.kit.combat.ProjectileImpact;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.physics.RigidBody;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Projectiles of {@code kit.combat} on physics (F3-084, criteria 2 and 3). */
class PhysicsShotsTest {

    private final Shooting s = new Shooting();
    private final Ground g = s.g;

    @AfterEach
    void close() {
        s.close();
    }

    @Test
    void aShotAt300MetresASecondStopsAtAThinWall() {   // criterion 2
        int wall = g.box(RigidBody.Type.STATIC, 2f, 2f, 0.02f, 0f, 1f, 7.3f);
        s.gun.speed = 300f;
        s.gun.range = 100f;
        s.fire(0f, 1f, 0f, 0f, 0f, 1f);
        g.seconds(0.2f);
        assertThat(s.projectiles.active()).isZero();
        ProjectileImpact impact = s.impacts().get(0);
        assertThat(impact.target()).isEqualTo(wall);
        assertThat(impact.z()).isCloseTo(7.28f, within(0.001f));
        assertThat(impact.normalZ()).isCloseTo(-1f, within(0.001f));
    }

    @Test
    void aBallMeetsAThinPoleThatARayMisses() {   // criterion 2
        int pole = g.box(RigidBody.Type.STATIC, 0.02f, 2f, 0.02f, 0.1f, 1f, 5f);
        s.gun.range = 10f;
        s.fire(0f, 1f, 0f, 0f, 0f, 1f);
        g.seconds(0.6f);
        assertThat(s.impacts()).isEmpty();
        s.gun.radius = 0.1f;
        s.fire(0f, 1f, 0f, 0f, 0f, 1f);
        g.seconds(0.6f);
        assertThat(s.impacts()).extracting(ProjectileImpact::target).containsExactly(pole);
        assertThat(s.impacts().get(0).x()).as("on its surface").isCloseTo(0.08f, within(0.01f));
    }

    @Test
    void theGroundStopsAShotThatGoesDown() {
        g.floor();
        s.fire(0f, 1f, 0f, 0f, -1f, 1f);
        g.seconds(0.3f);
        ProjectileImpact impact = s.impacts().get(0);
        assertThat(impact.z()).isCloseTo(1f, within(0.01f));
        assertThat(impact.y()).isCloseTo(0f, within(0.001f));
        assertThat(impact.normalY()).isCloseTo(1f, within(0.001f));
    }

    @Test
    void aCrateIsPushedAlongTheShotAndAWallIsNot() {   // criterion 3
        g.floor();
        int crate = g.crate(40f, 0f, 3f);
        int wall = g.box(RigidBody.Type.STATIC, 0.5f, 0.5f, 0.5f, 5f, 0.5f, 3f);
        g.seconds(0.5f);
        s.gun.push = 80f;
        s.fire(0f, 0.4f, 0f, 0f, 0f, 1f);
        s.fire(5f, 0.4f, 0f, 0f, 0f, 1f);
        g.seconds(1f);
        assertThat(g.pos(crate).z).isGreaterThan(3.15f);
        assertThat(g.pos(crate).x).isCloseTo(0f, within(0.05f));
        assertThat(g.pos(wall)).isEqualTo(new Vector3(5f, 0.5f, 3f));
        assertThat(s.impacts()).hasSize(2);
    }

    @Test
    void itHurtsTheOtherTeamPushesItBackAndPassesItsOwn() {
        g.floor();
        int mate = s.target(0f, 0f, 2f, 0);
        int one = s.target(0f, 0f, 4f, 1);
        int two = s.target(0f, 0f, 6f, 1);
        int three = s.target(0f, 0f, 8f, 1);
        g.seconds(0.3f);
        s.gun.pierce = 1;
        s.gun.knockback = 0.5f;
        s.fire(0f, 1f, 0f, 0f, 0f, 1f);
        g.seconds(1f);
        assertThat(s.health(mate)).isEqualTo(3);
        assertThat(s.health(one)).isEqualTo(2);
        assertThat(s.health(two)).isEqualTo(2);
        assertThat(s.health(three)).isEqualTo(3);
        assertThat(g.sent(Damaged.class)).hasSize(2);
        assertThat(g.pos(one).z).as("knocked back").isCloseTo(4.5f, within(0.03f));
        assertThat(g.pos(three).z).isCloseTo(8f, within(0.01f));
    }

    @Test
    void twoHundredRaysMakeNoGarbage() {
        g.floor();
        TimeState time = new TimeState(Ground.STEP);
        s.gun.range = 1e6f;
        s.gun.speed = 1f;
        for (int i = 0; i < 200; i++) {
            s.fire(0.1f * (i % 20), 1f + i / 20 * 0.1f, 0f, 0f, 0f, 1f);
        }
        for (int i = 0; i < 600; i++) {
            g.world.runPhase(Phase.FIXED, time);
        }
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 400; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            g.world.runPhase(Phase.FIXED, time);
            allocated += i < 200 ? 0 : threads.getThreadAllocatedBytes(id) - before;
        }
        assertThat(s.projectiles.active()).isEqualTo(200);
        assertThat(allocated / 200).as("bytes a step, of which the physics step makes some").isLessThan(1_000L);
    }
}
