package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Ragdolls end (F3-089): the oldest beyond the limit, after their life, or asleep; frozen or destroyed. */
class RagdollLimitsTest {

    @Test
    void aFourthRemovesTheOldest() {
        PhysicsConfig config = new PhysicsConfig();
        config.maxRagdolls = 3;
        try (Rigs rigs = new Rigs(config)) {
            rigs.floor();
            int[] figures = new int[4];
            for (int i = 0; i < figures.length; i++) {
                figures[i] = rigs.figure(i * 3f, 0f);
            }
            rigs.frame();
            for (int i = 0; i < figures.length; i++) {
                rigs.ragdoll(figures[i]).life = 100f;
                rigs.seconds(0.1f);
            }
            assertThat(rigs.ragdolls.activeCount()).isEqualTo(3);
            assertThat(rigs.get(figures[0]).active()).isFalse();
            assertThat(rigs.get(figures[3]).active()).isTrue();
            assertThat(rigs.sent(RagdollEnded.class)).containsExactly(new RagdollEnded(figures[0], true));
            int parts = rigs.world.family(RigidBody.class).size();
            assertThat(parts).as("three ragdolls of seven and the floor").isEqualTo(22);
        }
    }

    @Test
    void oneThatNeverRestsEndsAfterItsLifeAndOneOnTheGroundWhenAsleep() {
        try (Rigs rigs = new Rigs()) {
            rigs.floor();
            int falling = rigs.figure(100f, 0f);   // past the floor's edge: it falls and falls
            int lying = rigs.figure(0f, 0f);
            rigs.frame();
            rigs.ragdoll(falling).life = 1f;
            rigs.ragdoll(lying).life = 30f;
            rigs.seconds(0.9f);
            assertThat(rigs.sent(RagdollEnded.class)).doesNotContain(new RagdollEnded(falling, true));
            rigs.seconds(0.3f);
            assertThat(rigs.sent(RagdollEnded.class)).contains(new RagdollEnded(falling, true));
            rigs.seconds(8f);
            assertThat(rigs.sent(RagdollEnded.class)).as("asleep long before 30 s")
                    .contains(new RagdollEnded(lying, true));
            assertThat(rigs.world.family(RigidBody.class).size()).as("only the floor").isEqualTo(1);
            assertThat(rigs.world.isAlive(lying)).as("frozen: the game's").isTrue();
        }
    }

    @Test
    void notFrozenItIsDestroyed() {
        try (Rigs rigs = new Rigs()) {
            int figure = rigs.figure(0f, 0f);
            rigs.frame();
            Ragdoll r = rigs.ragdoll(figure);
            r.life = 0.5f;
            r.freezeWhenAsleep = false;
            rigs.seconds(0.8f);
            assertThat(rigs.world.isAlive(figure)).isFalse();
            assertThat(rigs.sent(RagdollEnded.class)).containsExactly(new RagdollEnded(figure, false));
            assertThat(rigs.world.family(RigidBody.class).size()).isZero();
        }
    }

    @Test
    void manyMadeAndEndedLeaveNothingBehind() {
        PhysicsConfig config = new PhysicsConfig();
        config.maxRagdolls = 3;
        try (Rigs rigs = new Rigs(config)) {
            rigs.floor();
            for (int i = 0; i < 60; i++) {
                int figure = rigs.figure((i % 6) * 3f, 0f);
                rigs.frame();
                Ragdoll r = rigs.ragdoll(figure);
                r.freezeWhenAsleep = false;
                r.life = 0.3f;
                rigs.seconds(0.1f);
            }
            rigs.seconds(1f);
            assertThat(rigs.ragdolls.activeCount()).isZero();
            assertThat(rigs.world.family(RigidBody.class).size()).isEqualTo(1);
            assertThat(rigs.world.family(Transform.class).size()).as("the floor").isEqualTo(1);
            assertThat(rigs.world.family(Joint.class).size()).isZero();
        }
    }
}
