package dev.ember3d.demo.viewer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** The pawn's walk round the waypoints (F3-022). */
class PatrolTest {

    private final Transform walker = new Transform();
    private final Patrol square = new Patrol(new float[] {0f, 0f, 4f, 0f, 4f, 4f, 0f, 4f}, 2f);

    @Test
    void walksTowardsTheNextPointAtItsSpeedAndFacesThatWay() {
        walker.teleport(0f, 0f, 0f);
        square.update(0.5f, walker);   // reaches (0, 0) at once, then 1 m towards (4, 0)

        assertThat(walker.position.x).isCloseTo(1f, within(1e-5f));
        assertThat(walker.position.z).isCloseTo(0f, within(1e-5f));
        assertThat(square.next()).isEqualTo(1);
        Vector3 forward = walker.getForward(new Vector3());
        assertThat(forward.x).isCloseTo(1f, within(1e-4f));
    }

    @Test
    void goesRoundTheCornersAndLoops() {
        walker.teleport(0f, 0f, 0f);
        square.update(0.01f, walker);
        for (int i = 0; i < 400; i++) {
            square.update(0.02f, walker);   // 8 s at 2 m/s: one 16 m lap
        }
        assertThat(walker.position.x).isCloseTo(0f, within(0.05f));
        assertThat(walker.position.z).isCloseTo(0f, within(0.05f));

        square.update(1f, walker);   // the second lap starts towards (4, 0)
        assertThat(walker.position.x).isCloseTo(2f, within(0.05f));
        assertThat(walker.getForward(new Vector3()).x).isCloseTo(1f, within(1e-3f));
    }

    @Test
    void oneLongStepPassesSeveralPoints() {
        walker.teleport(0f, 0f, 0f);
        square.update(5f, walker);   // 10 m: (0,0) -> (4,0) -> (4,4) -> 2 m towards (0,4)

        assertThat(walker.position.x).isCloseTo(2f, within(1e-4f));
        assertThat(walker.position.z).isCloseTo(4f, within(1e-4f));
        assertThat(square.next()).isEqualTo(3);
    }

    @Test
    void needsTwoPoints() {
        assertThatThrownBy(() -> new Patrol(new float[] {1f, 2f}, 1f)).isInstanceOf(IllegalArgumentException.class);
    }
}
