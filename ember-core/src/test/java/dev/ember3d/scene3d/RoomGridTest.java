package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The room grid's arithmetic (F3-035): turns, sides, placements and socket poses. */
class RoomGridTest {

    private static final float CELL = 12f;

    @Test
    void sidesStepTowardsTheirNeighbourAndHaveOpposites() {
        assertThat(new int[] {RoomGrid.stepX(0), RoomGrid.stepX(1), RoomGrid.stepX(2), RoomGrid.stepX(3)})
                .containsExactly(0, 1, 0, -1);
        assertThat(new int[] {RoomGrid.stepZ(0), RoomGrid.stepZ(1), RoomGrid.stepZ(2), RoomGrid.stepZ(3)})
                .containsExactly(1, 0, -1, 0);
        assertThat(RoomGrid.opposite(RoomGrid.PLUS_Z)).isEqualTo(RoomGrid.MINUS_Z);
        assertThat(RoomGrid.opposite(RoomGrid.MINUS_X)).isEqualTo(RoomGrid.PLUS_X);
        assertThatThrownBy(() -> RoomGrid.stepX(4)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("was 4");
        assertThatThrownBy(() -> RoomGrid.opposite(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void turnsMoveCellsAndSidesTheSameWay() {
        for (int q = -5; q <= 9; q++) {
            for (int side = 0; side < 4; side++) {
                int turned = RoomGrid.turnSide(side, q);
                // A side's step, turned as a cell offset, is the turned side's step.
                assertThat(RoomGrid.turnX(RoomGrid.stepX(side), RoomGrid.stepZ(side), q))
                        .as("turn %d, side %d", q, side).isEqualTo(RoomGrid.stepX(turned));
                assertThat(RoomGrid.turnZ(RoomGrid.stepX(side), RoomGrid.stepZ(side), q))
                        .as("turn %d, side %d", q, side).isEqualTo(RoomGrid.stepZ(turned));
            }
        }
        assertThat(RoomGrid.turnSide(RoomGrid.PLUS_Z, 1)).isEqualTo(RoomGrid.PLUS_X);   // +Z goes to +X
        assertThat(RoomGrid.turnSide(RoomGrid.PLUS_Z, -1)).isEqualTo(RoomGrid.MINUS_X);
        assertThat(RoomGrid.turnSide(RoomGrid.PLUS_X, 6)).isEqualTo(RoomGrid.MINUS_X);
        assertThat(RoomGrid.turnX(1, 0, 1)).isZero();
        assertThat(RoomGrid.turnZ(1, 0, 1)).isEqualTo(-1);
        assertThat(RoomGrid.turnX(2, 3, 2)).isEqualTo(-2);
        assertThat(RoomGrid.turnZ(2, 3, 3)).isEqualTo(2);
    }

    @Test
    void placementTurnsCellsLikeTurnXAndTurnZ() {
        Matrix4 m = new Matrix4();
        Vector3 p = new Vector3();
        for (int q = 0; q < 4; q++) {
            RoomGrid.placement(3, 5, q, CELL, m);
            p.set(2 * CELL, 0, 1 * CELL).mul(m);   // the module's cell (2, 1)
            assertThat(p.x).isCloseTo((3 + RoomGrid.turnX(2, 1, q)) * CELL, within(1e-4f));
            assertThat(p.z).isCloseTo((5 + RoomGrid.turnZ(2, 1, q)) * CELL, within(1e-4f));
            assertThat(p.y).isZero();
        }
        assertThatThrownBy(() -> RoomGrid.placement(0, 0, 0, 0f, new Matrix4()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cellSize");
    }

    @Test
    void theWorkedExampleOfTheSpec() {
        RoomSocket west = new RoomSocket(0, 0, 0, RoomGrid.MINUS_X, "door", 3f, "door-west");
        RoomSocket north = new RoomSocket(1, 1, 0, RoomGrid.MINUS_Z, "door", 0f, "door-north");
        Vector3 p = new Vector3();

        assertThat(RoomGrid.socketPose(west, 3, 5, 1, CELL, p)).isEqualTo(RoomGrid.PLUS_Z);
        assertThat(p).isEqualTo(new Vector3(36, 0, 66));
        assertThat(RoomGrid.socketPose(north, 3, 5, 1, CELL, p)).isEqualTo(RoomGrid.MINUS_X);
        assertThat(p).isEqualTo(new Vector3(30, 0, 48));
    }

    @Test
    void socketPoseAgreesWithThePlacementForEveryTurn() {
        RoomSocket north = new RoomSocket(1, 1, 0, RoomGrid.MINUS_Z, "door", 0f, "door-north");
        Matrix4 m = new Matrix4();
        Vector3 pose = new Vector3();
        Vector3 placed = new Vector3();
        for (int q = 0; q < 4; q++) {
            RoomGrid.socketPose(north, -2, 7, q, CELL, pose);
            placed.set(CELL, 0, -CELL / 2f).mul(RoomGrid.placement(-2, 7, q, CELL, m));
            assertThat(pose.dst(placed)).as("turn %d", q).isLessThan(1e-4f);
        }
    }

    @Test
    void noAllocation() {
        RoomSocket socket = new RoomSocket(0, 1, 0, RoomGrid.MINUS_Z, "door", 0f, "s");
        Matrix4 m = new Matrix4();
        Vector3 p = new Vector3();
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        int sink = 0;
        for (int i = 0; i < 50_000; i++) {   // warm up (JIT)
            sink += work(socket, m, p, i);
        }
        threads.getThreadAllocatedBytes(id);
        long allocated = Long.MAX_VALUE;
        for (int window = 0; window < 5; window++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 10_000; i++) {
                sink += work(socket, m, p, i);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(sink).isNotZero();
        assertThat(allocated).as("bytes allocated by 10000 calls of each (fewest of five windows)").isZero();
    }

    private static int work(RoomSocket socket, Matrix4 m, Vector3 p, int i) {
        RoomGrid.placement(i, -i, i, CELL, m);
        int side = RoomGrid.socketPose(socket, i, i, i, CELL, p);
        return side + RoomGrid.turnSide(i & 3, i) + RoomGrid.turnX(i, 1, i) + RoomGrid.turnZ(1, i, i)
                + RoomGrid.opposite(i & 3) + RoomGrid.stepX(i & 3) + RoomGrid.stepZ(i & 3) + 1;
    }

    @Test
    void nearestEdgeFindsTheOuterEdgeNotAnInnerOne() {
        int[] edge = new int[3];
        assertThat(RoomGrid.nearestEdge(0.5f, 5f, 1, 1, 12f, edge)).isCloseTo((float) Math.sqrt(1.25), within(1e-5f));
        assertThat(edge).containsExactly(0, 0, RoomGrid.PLUS_Z);

        RoomGrid.nearestEdge(6f, 1f, 2, 1, 12f, edge);   // on the border between the two cells
        assertThat(edge[2]).isIn(RoomGrid.PLUS_Z, RoomGrid.MINUS_Z);
        assertThat(RoomGrid.nearestEdge(18f, 24f, 2, 3, 12f, edge)).isZero();
        assertThat(edge).containsExactly(1, 2, RoomGrid.PLUS_X);

        assertThatThrownBy(() -> RoomGrid.nearestEdge(0f, 0f, 0, 1, 12f, edge)).hasMessageContaining("width");
        assertThatThrownBy(() -> RoomGrid.nearestEdge(0f, 0f, 1, 1, 12f, new int[2])).hasMessageContaining("outEdge");
        assertThatThrownBy(() -> RoomGrid.nearestEdge(0f, 0f, 1, 1, 0f, edge)).hasMessageContaining("cellSize");
    }
}
