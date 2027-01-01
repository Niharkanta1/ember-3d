package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Mover;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.Test;

/** Perception (F3-030), criteria 2-3. Lookers start at the origin facing +Z. */
class PerceptionSystemTest extends AiTestBase {

    static final float EPS = 1e-3f;

    PerceptionSystemTest() {
        buildGrid();
    }

    @Test
    void itSeesTheNearestLivingEntityOfAnotherTeamInRange() {   // criterion 2
        int me = looker(0f, 0f);
        actor(0f, 2f, 2);   // a teammate, nearest
        int corpse = player(0f, 3f);
        world.get(corpse, Health.class).dead = true;
        int foe = player(0f, 5f);
        player(0f, -8f);   // farther
        player(9f, 9f);   // out of range (12.7 m)
        frames(7);   // the first look comes within the interval
        Senses s = senses(me);
        assertThat(s.target).isEqualTo(foe);
        assertThat(s.seeing).isTrue();
        assertThat(s.aware).isTrue();
        assertThat(s.lastX).isCloseTo(0f, within(EPS));
        assertThat(s.lastZ).isCloseTo(5f, within(EPS));
        assertThat(s.sinceSeen).isLessThan(0.11f);
    }

    @Test
    void aSteadyOneChangesOnlyForSomebodyClearlyNearer() {   // F3-182
        int me = looker(0f, 0f);
        senses(me).steady = 2f;
        int first = player(0f, 6f);
        frames(7);
        int second = player(5f, 0f);
        frames(7);
        assertThat(senses(me).target).as("a metre nearer").isEqualTo(first);
        assertThat(senses(me).lastZ).isCloseTo(6f, within(EPS));
        transform(second).teleport(3.5f, 0f, 0f);
        frames(7);
        assertThat(senses(me).target).as("2.5 m nearer").isEqualTo(second);
        world.get(second, Health.class).dead = true;
        frames(7);
        assertThat(senses(me).target).isEqualTo(first);
    }

    @Test
    void theFieldOfViewLimitsSightAroundTheFacing() {   // criterion 2
        int me = looker(0f, 0f);
        senses(me).fieldOfView = 90f;
        int behind = player(0f, -3f);
        int side = player(4f, 2f);   // 63 degrees off the facing
        frames(7);
        assertThat(senses(me).target).isEqualTo(World.NONE);
        int ahead = player(2f, 6f);   // 18 degrees off
        frames(7);
        assertThat(senses(me).target).isEqualTo(ahead);
        transform(me).setRotation(180f, 0f, 0f);   // now facing -Z
        senses(me).memorySeconds = 0f;
        frames(7);
        assertThat(senses(me).target).isEqualTo(behind);
        assertThat(world.isAlive(side)).isTrue();
    }

    @Test
    void wallsBlockSightButOtherActorsDoNot() {   // criterion 2
        int wall = wall(0f, 3f, 2f, 0.2f);
        collision.step();   // the wall is in place before the first look
        int me = looker(0f, 0f);
        int foe = player(0f, 6f);
        frames(7);
        assertThat(senses(me).target).isEqualTo(World.NONE);
        world.destroy(wall);
        actor(0f, 2f, 2);   // a teammate in the way
        int crate = world.create();   // and a pushable crate: a mover without health
        world.add(crate, new Transform()).teleport(0.1f, 0f, 4f);
        world.add(crate, new Collider()).radius = 0.5f;
        world.add(crate, new Mover());
        frames(7);
        assertThat(senses(me).target).isEqualTo(foe);
        assertThat(senses(me).seeing).isTrue();
    }

    @Test
    void itLooksEveryIntervalOnly() {   // criterion 2
        int me = looker(0f, 0f);
        senses(me).interval = 0.5f;
        int foe = player(0f, 5f);
        frames(31);
        assertThat(senses(me).seeing).isTrue();
        transform(foe).teleport(0f, 0f, -9f);   // still in range: noticed at the next look only
        senses(me).range = 6f;
        int lost = stepsUntil(() -> !senses(me).seeing);
        assertThat(lost).isBetween(1, 31);
        senses(me).range = 12f;
        int found = stepsUntil(() -> senses(me).seeing);
        assertThat(found).isBetween(29, 31);   // one interval after the previous look
        assertThat(senses(me).lastZ).isCloseTo(-9f, within(EPS));

        senses(me).interval = 0f;   // every step
        senses(me).range = 6f;
        assertThat(stepsUntil(() -> !senses(me).seeing)).isBetween(1, 31);   // the pending look comes first
        senses(me).range = 12f;
        assertThat(stepsUntil(() -> senses(me).seeing)).isEqualTo(1);
    }

    @Test
    void aLostTargetIsRememberedForMemorySeconds() {   // criterion 3
        int me = looker(0f, 0f);
        Senses s = senses(me);
        s.memorySeconds = 1f;
        s.interval = 0f;
        int foe = player(3f, 4f);
        frames(1);
        transform(foe).teleport(8f, 0f, 9f);   // out of range
        frames(1);
        assertThat(s.seeing).isFalse();
        assertThat(s.aware).isTrue();
        assertThat(s.target).isEqualTo(foe);
        assertThat(s.lastX).isCloseTo(3f, within(EPS));
        assertThat(s.lastZ).isCloseTo(4f, within(EPS));
        frames(58);
        assertThat(s.aware).isTrue();
        assertThat(s.sinceSeen).isCloseTo(59f / 60f, within(EPS));
        frames(2);
        assertThat(s.aware).isFalse();
        assertThat(s.target).isEqualTo(World.NONE);
    }

    @Test
    void aDeadTargetIsForgottenAtOnce() {   // criterion 3
        int me = looker(0f, 0f);
        senses(me).interval = 1f;
        int foe = player(0f, 4f);
        frames(61);
        assertThat(senses(me).target).isEqualTo(foe);
        world.get(foe, Health.class).dead = true;
        frames(1);
        assertThat(senses(me).target).isEqualTo(World.NONE);
        assertThat(senses(me).aware).isFalse();
        assertThat(senses(me).seeing).isFalse();
    }

    private int stepsUntil(java.util.function.BooleanSupplier condition) {
        for (int i = 1; i <= 120; i++) {
            frames(1);
            if (condition.getAsBoolean()) {
                return i;
            }
        }
        return -1;
    }
}
