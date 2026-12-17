package dev.ember3d.demo.platformer3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.demo.platformer.component.NarrowBoard;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The help on narrow boards (F3-071) on a board along X. */
class BoardEasingSystemTest {

    private final World world = new World(true);
    private final TimeState time = new TimeState(1f / 60f);
    private final CharacterController controller = new CharacterController();
    private final int board = world.create();

    BoardEasingSystemTest() {
        world.add(board, new Transform()).rotation.setFromAxis(Vector3.Y, 90f);
        world.add(board, new NarrowBoard());
        int hero = world.create();
        world.add(hero, new Transform());
        world.add(hero, controller);
        world.add(hero, new CharacterControls());
        world.addSystem(new BoardEasingSystem(world));
        controller.ground = board;
    }

    private void move(float x, float z) {
        controller.moveX = x;
        controller.moveZ = z;
        world.runPhase(Phase.INPUT, time);
    }

    @Test
    void aWayAlongTheBoardIsBentTowardsItInBothDirections() {
        move(0.9f, 0.3f);
        assertThat(controller.moveZ).isCloseTo(0.09f, within(1e-3f));
        assertThat(controller.moveX).isGreaterThan(0.9f);
        move(-0.9f, 0.3f);
        assertThat(controller.moveZ).isCloseTo(0.09f, within(1e-3f));
        assertThat(controller.moveX).isLessThan(-0.9f);
    }

    @Test
    void aWayOffTheBoardAndOtherGroundStayAsTheyAre() {
        move(0.3f, 0.9f);
        assertThat(controller.moveX).isEqualTo(0.3f);
        assertThat(controller.moveZ).isEqualTo(0.9f);
        controller.ground = World.NONE;
        move(0.9f, 0.3f);
        assertThat(controller.moveZ).isEqualTo(0.3f);
    }

    @Test
    void itAllocatesNothing() {
        for (int i = 0; i < 2_000; i++) {
            move(0.9f, 0.3f);
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {   // the JVM itself may leave a few bytes in one
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                move(0.9f, 0.3f);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).isZero();
    }
}
