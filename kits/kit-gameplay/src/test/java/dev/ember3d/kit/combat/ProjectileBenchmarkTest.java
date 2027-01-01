package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 300 projectiles among 60 hurtable movers in a walled 30 x 30 m room cost under 0.5 ms per fixed step on desktop
 * (F3-029, criterion 8). Best of five batches, so one slow batch in a loaded build does not fail it.
 */
class ProjectileBenchmarkTest extends CombatTestBase {

    static final int PROJECTILES = 300;
    static final int TARGETS = 60;

    @Test
    @Tag("timing")
    void threeHundredProjectilesAmongSixtyTargets() {
        MathUtils.random.setSeed(7);
        wall(0f, 15.5f, 16f, 0.5f);
        wall(0f, -15.5f, 16f, 0.5f);
        wall(15.5f, 0f, 0.5f, 16f);
        wall(-15.5f, 0f, 0.5f, 16f);
        int[] targets = new int[TARGETS];
        for (int i = 0; i < TARGETS; i++) {
            targets[i] = body(MathUtils.random(-13f, 13f), MathUtils.random(-13f, 13f), 2);
            world.get(targets[i], Health.class).max = 1_000_000;
        }
        int player = shooter(0f, 0f, 1);
        Weapon gun = weapon(player);
        gun.impactDecal = "scorch";
        projectiles.warm("bullet", PROJECTILES);
        for (int i = 0; i < 30; i++) {
            world.runPhase(Phase.FIXED, time);
        }

        double best = Double.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long nanos = 0;
            for (int s = 0; s < 120; s++) {
                while (projectiles.active() < PROJECTILES) {   // keep 300 in flight, in every direction
                    float a = MathUtils.random(MathUtils.PI2);
                    Transform t = transform(player);
                    projectiles.fire(gun, player, t.position.x, 1f, t.position.z, MathUtils.sin(a), MathUtils.cos(a));
                }
                long t0 = System.nanoTime();
                world.runPhase(Phase.FIXED, time);
                nanos += System.nanoTime() - t0;
                events.flush();
                seen.clear();
            }
            best = Math.min(best, nanos / 120 / 1e6);
        }
        System.out.printf("ProjectileBenchmarkTest: %.3f ms per step (best batch)%n", best);
        assertThat(best).as("ms per fixed step").isLessThan(0.5);
    }
}
