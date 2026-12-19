package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Ragdolls on the ground and in a heap of props (F3-089): joints hold, and no part goes into the ground. */
class RagdollGroundTest {

    @Test
    void thrownOntoAHeapJointsHoldAndNoPartSinksIntoTheGround() {
        try (Rigs rigs = new Rigs()) {
            rigs.floor();
            RandomXS128 random = new RandomXS128(89L);
            for (int i = 0; i < 40; i++) {
                int e = rigs.world.create();
                rigs.world.add(e, new Transform()).teleport((i % 5 - 2) * 0.7f + random.nextFloat() * 0.1f,
                        0.3f + (i / 25) * 0.6f, (i / 5 % 5 - 2) * 0.7f);
                RigidBody box = rigs.world.add(e, new RigidBody());
                box.type = RigidBody.Type.DYNAMIC;
                box.halfExtents.set(0.3f, 0.3f, 0.3f);
                box.mass = 20f;
            }
            rigs.seconds(1f);
            int[] figures = {rigs.figure(-0.5f, 0f), rigs.figure(0.5f, 0.3f), rigs.figure(0f, -0.6f)};
            for (int figure : figures) {
                rigs.skeletons.get(figure).local.get(0).trn(0f, 1.5f, 0f);   // above the heap
                rigs.skeletons.get(figure).settle();
            }
            rigs.frame();
            for (int figure : figures) {
                Ragdoll r = rigs.ragdoll(figure);
                r.push.set(0f, -450f, 300f);   // thrown down as by a barrel's blast
                r.life = 100f;
            }
            float widest = 0f;
            float lowest = Float.MAX_VALUE;
            float[] last = new float[figures.length];
            for (int i = 0; i < 240; i++) {
                rigs.frame();
                for (int k = 0; k < figures.length; k++) {
                    if (rigs.get(figures[k]).active()) {
                        widest = Math.max(widest, rigs.widestJoint(figures[k]));
                        last[k] = rigs.lowest(figures[k]);
                        lowest = Math.min(lowest, last[k]);
                    }
                }
            }
            float end = Float.MAX_VALUE;
            for (float low : last) {
                end = Math.min(end, low);
            }
            System.out.printf("RAGDOLL widest joint %.3f m, deepest at any moment %.3f m, at the end %.3f m%n",
                    widest, lowest, end);
            assertThat(widest).as("metres a joint opened").isLessThan(0.1f);
            assertThat(end).as("metres a part ends in the ground").isGreaterThan(-0.1f);
        }
    }
}
