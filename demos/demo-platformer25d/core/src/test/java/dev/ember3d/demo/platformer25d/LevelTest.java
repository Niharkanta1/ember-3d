package dev.ember3d.demo.platformer25d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.demo.platformer.component.Checkpoint;
import dev.ember3d.demo.platformer.component.Coin;
import dev.ember3d.demo.platformer.component.EnvironmentZone;
import dev.ember3d.demo.platformer.fixture.HeadlessLevel;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.character.JumpReach;
import dev.ember3d.physics.RigidBody;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The side-view level as data: complete, in order, and with jumps that are possible (F3-070, criteria 3 and 4). */
class LevelTest {

    private static final String MAP = "map.side-level";
    /** Metres of a jump that stay unused, so that the player need not be perfect. */
    private static final float MARGIN = 0.4f;

    /** Each jump of the main way: from where, to where. */
    private static final String[][] JUMPS = {
            {"meadow-start", "meadow-step"}, {"meadow-start", "meadow-crates"}, {"meadow-high", "meadow-board-1"},
            {"meadow-board-1", "meadow-board-3"}, {"meadow-board-3", "meadow-end"}, {"works-upper", "works-ferry"},
            {"ridge-start", "ridge-lift"}, {"ridge-second", "ridge-board-1"}, {"ridge-board-1", "ridge-board-2"},
            {"ridge-board-2", "ridge-third"}, {"ridge-tower", "ridge-ferry"}};

    @Test
    void everyPartHasItsPlace() throws Exception {
        try (HeadlessLevel play = new HeadlessLevel(MAP)) {
            assertThat(play.level.problems()).isEmpty();
            List<Integer> orders = new ArrayList<>();
            IntArray checkpoints = play.world.family(Checkpoint.class).entities();
            List<Integer> byPlace = new ArrayList<>();
            for (int i = 0; i < checkpoints.size; i++) {
                byPlace.add(checkpoints.get(i));
            }
            byPlace.sort((a, b) -> Float.compare(play.world.get(a, Transform.class).position.x,
                    play.world.get(b, Transform.class).position.x));
            for (int checkpoint : byPlace) {
                orders.add(play.world.get(checkpoint, Checkpoint.class).order);
            }
            assertThat(orders).as("checkpoints along the way").isSorted().doesNotHaveDuplicates().hasSize(6);
            assertThat(play.world.family(EnvironmentZone.class).entities().size).as("four parts").isEqualTo(4);
            assertThat(play.run.hiddenCoinCount()).as("one in each part").isEqualTo(4);
            assertThat(play.world.family(Coin.class).entities().size).isEqualTo(play.run.coinCount()).isGreaterThan(30);
        }
    }

    @Test
    void everyJumpOfTheMainWayIsPossible() throws Exception {
        try (HeadlessLevel play = new HeadlessLevel(MAP)) {
            play.run.start();
            JumpReach reach = JumpReach.of(play.controller(), play.world.get(play.run.hero(), Jump.class));
            for (String[] jump : JUMPS) {
                Transform from = play.world.get(play.level.find(jump[0]), Transform.class);
                Transform to = play.world.get(play.level.find(jump[1]), Transform.class);
                Vector3 fromHalf = halfSize(play, jump[0]);
                Vector3 toHalf = halfSize(play, jump[1]);
                float higher = to.position.y + toHalf.y - from.position.y - fromHalf.y;
                float gap = to.position.x - from.position.x - toHalf.x - fromHalf.x;
                assertThat(reach.distance(higher)).as(jump[0] + " to " + jump[1] + ", " + gap + " m away and "
                        + higher + " m higher").isGreaterThan(gap + MARGIN);
            }
        }
    }

    private static Vector3 halfSize(HeadlessLevel play, String block) {
        int entity = play.level.find(block);
        return new Vector3(play.world.get(entity, RigidBody.class).halfExtents)
                .scl(play.world.get(entity, Transform.class).scale);
    }
}
