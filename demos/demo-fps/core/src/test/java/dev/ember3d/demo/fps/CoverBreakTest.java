package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.cover.CoverMover;
import org.junit.jupiter.api.Test;

/** When the cover breaks, one stands free (F3-162, criterion 6). */
class CoverBreakTest {

    static {
        GdxNativesLoader.load();
    }

    @Test
    void whoseCoverBreaksIsFreeSoonAndCanWalk() {
        for (boolean aiming : new boolean[] {false, true}) {
            Fight f = new Fight().crates();
            int crate = f.block(-0.7f, 1.2f, -8f, 0.7f, -6.6f);
            try (CoverPlay c = new CoverPlay(f)) {
                assertThat(c.take(0f, -5.6f, 0f, -1f)).isEqualTo(CoverMover.State.IN);
                assertThat(f.world.get(c.player, Crouch.class).crouched).isTrue();
                c.mover.aiming = aiming;
                c.seconds(0.4f);
                int before = c.edges.size();
                f.world.destroy(crate);
                int steps = 0;
                while (c.mover.state() != CoverMover.State.NONE && steps < 60) {
                    f.step();
                    steps++;
                }
                assertThat(steps * Fight.STEP).isLessThanOrEqualTo(0.3f);
                assertThat(c.edges.size()).isEqualTo(before - 1);
                f.step();
                assertThat(f.world.get(c.player, Crouch.class).crouched).isFalse();
                Vector3 from = new Vector3(c.at());
                f.world.get(c.player, CharacterController.class).moveZ = -1f;
                c.seconds(0.5f);
                assertThat(c.at().z).as("walks through where the crate was").isLessThan(from.z - 1f);
            }
        }
    }
}
