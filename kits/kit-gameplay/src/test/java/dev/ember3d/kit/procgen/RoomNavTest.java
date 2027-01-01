package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.sun.management.ThreadMXBean;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * The walking grid of streamed rooms (F3-177) on the F3-038 test modules: every room has a barrel and a turned crate,
 * and a mover and a trigger, which close nothing; doors are boxes across the 3 m openings.
 */
class RoomNavTest {

    static final float CELL = 12f;
    static final long SEED = 42;

    /** Where things stand in a room cell, metres from its middle. */
    static final float BARREL = 3f;
    static final float CRATE = -3f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(true);
    final IntArray barrels = new IntArray();
    final IntArray doors = new IntArray();
    final RoomBuilder builder = new RoomBuilder() {
        private final Vector3 at = new Vector3();

        @Override
        public void buildRoom(World w, SectorLayout layout, SectorLayout.Room room, Matrix4 placement, IntArray out) {
            placement.getTranslation(at);
            int barrel = circle(at.x + BARREL, at.z, 0.45f);
            barrels.add(barrel);
            out.add(barrel);
            int crate = box(at.x + CRATE, at.z, 0.7f, 0.5f);
            w.get(crate, Transform.class).setRotation(30f, 0f, 0f);
            out.add(crate);
            int mover = circle(at.x, at.z + 3f, 0.4f);
            w.add(mover, new Mover());
            out.add(mover);
            int trigger = circle(at.x, at.z - 3f, 1f);
            w.get(trigger, Collider.class).trigger = true;
            out.add(trigger);
        }

        @Override
        public int buildPiece(World w, Piece kind, float x, float z, float yawDegrees) {
            int e = box(x, z, 1.5f, 0.25f);
            w.get(e, Transform.class).setRotation(yawDegrees, 0f, 0f);
            if (kind != Piece.CAP) {
                w.add(e, new Door());
                doors.add(e);
            }
            return e;
        }
    };
    final WorldStreamer streamer = new WorldStreamer(world, events, TestModules.generator(), SEED, builder,
            StreamSettings.defaults(CELL));
    final RoomNav nav = new RoomNav(world, events, CELL, 48f, 0.5f);
    final NavGrid grid = nav.grid();

    private int circle(float x, float z, float radius) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Collider()).radius = radius;
        return e;
    }

    private int box(float x, float z, float halfX, float halfZ) {
        int e = circle(x, z, 0f);
        Collider c = world.get(e, Collider.class);
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
        return e;
    }

    private boolean open(float x, float z) {
        return grid.isWalkable(grid.cellX(x), grid.cellZ(z));
    }

    private Vector3 at(int entity) {
        return world.transforms().getWorldPosition(entity, new Vector3());
    }

    @Test
    void aLoadedRoomIsOpenButForWhatIsSolidAndAnUnloadedOneIsClosed() {
        assertThat(open(0.1f, 0.1f)).isFalse();
        streamer.prime(0f, 0f);
        assertThat(open(0.1f, 0.1f)).as("only marked in the update").isFalse();
        nav.updateAll(0f, 0f);
        Vector3 barrel = at(barrels.first());
        assertThat(open(barrel.x, barrel.z)).isFalse();
        assertThat(open(barrel.x + 0.7f, barrel.z)).as("too near for a body").isFalse();
        assertThat(open(barrel.x + 1.3f, barrel.z)).isTrue();
        assertThat(open(barrel.x - BARREL + 0.1f, barrel.z + 3.1f)).as("a mover").isTrue();
        assertThat(open(barrel.x - BARREL + 0.1f, barrel.z - 3.1f)).as("a trigger").isTrue();
        assertThat(sameAsTheBuilder()).as("cells looked at").isGreaterThan(2000);
        streamer.unloadAll();
        nav.update(0f, 0f);
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                assertThat(grid.isWalkable(x, z)).isFalse();
            }
        }
    }

    @Test
    void aRoomIsMarkedOverAFewFrames() {
        streamer.prime(0f, 0f);
        int rooms = streamer.stats().loadedRooms();
        int frames = 1;
        while (nav.update(0f, 0f)) {
            frames++;
        }
        assertThat(frames).isBetween(2 * rooms, 5 * rooms);   // at most 2 props and 8 pieces each
        sameAsTheBuilder();
    }

    @Test
    void aRoomUnloadedWhileItIsMarkedLeavesNothing() {
        streamer.prime(0f, 0f);
        nav.update(0f, 0f);
        nav.update(0f, 0f);
        streamer.unloadAll();
        nav.updateAll(0f, 0f);
        streamer.prime(0f, 0f);
        nav.updateAll(0f, 0f);
        frames(10);
        sameAsTheBuilder();
    }

    @Test
    void aBrokenBarrelOpensItsCellsButNotThoseSomethingElseCloses() {
        streamer.prime(0f, 0f);
        Vector3 b = at(barrels.first());
        int beside = circle(b.x + 0.9f, b.z, 0.45f);   // put there by a handler of RoomLoaded, say
        nav.updateAll(0f, 0f);
        world.destroy(barrels.first());
        frames(5);
        assertThat(open(b.x - 0.6f, b.z)).isTrue();
        assertThat(open(b.x + 0.3f, b.z)).isFalse();
        world.destroy(beside);
        frames(5);
        assertThat(open(b.x + 0.3f, b.z)).isTrue();
        sameAsTheBuilder();
    }

    @Test
    void aDoorClosesItsCellsUntilItHasSunkAndAgainWhenItShuts() {
        streamer.prime(0f, 0f);
        nav.updateAll(0f, 0f);
        int door = doors.first();
        Vector3 d = at(door);
        assertThat(open(d.x + 0.1f, d.z + 0.1f)).isFalse();
        world.get(door, Transform.class).position.y = -1f;
        nav.update(0f, 0f);
        assertThat(open(d.x + 0.1f, d.z + 0.1f)).as("half open").isFalse();
        world.get(door, Transform.class).position.y = -3f;
        nav.update(0f, 0f);
        assertThat(open(d.x + 0.1f, d.z + 0.1f)).isTrue();
        world.get(door, Transform.class).position.y = 0f;
        nav.update(0f, 0f);
        assertThat(open(d.x + 0.1f, d.z + 0.1f)).isFalse();
    }

    @Test
    void theGridFollowsThePlayerAndSaysTheSameAsOneMadeAnew() {
        streamer.prime(0f, 0f);
        nav.updateAll(0f, 0f);
        float origin = grid.originX();
        nav.update(3.5f, 0f);
        assertThat(grid.originX()).as("less than 4 m").isEqualTo(origin);
        for (int i = 1; i <= 60; i++) {
            float x = i * 1.3f;
            float z = i * -0.9f;
            streamer.update(x, z);
            nav.update(x, z);
            assertThat(x - grid.originX()).isBetween(19.4f, 28.6f);
            assertThat(z - grid.originZ()).isBetween(19.4f, 28.6f);
            if (i % 10 == 0) {
                streamer.prime(x, z);
                frames(8, x, z);
                nav.updateAll(x, z);
                assertThat(sameAsTheBuilder()).as("cells looked at, step " + i).isGreaterThan(1000);
            }
        }
    }

    @Test
    void aJumpBeyondTheGridAndSmallStepsBackAndForthLeaveItRight() {
        streamer.prime(0f, 0f);
        nav.updateAll(0f, 0f);
        float[][] to = {{6f, 5f}, {1f, -6f}, {-9f, -1f}, {60f, 3f}, {0f, 0f}, {-3f, 90f}, {0f, 0f}};
        for (float[] p : to) {
            nav.update(p[0], p[1]);
            sameAsTheBuilder();
        }
    }

    @Test
    void aFrameWithoutARoomToMarkAllocatesNothing() {
        streamer.prime(0f, 0f);
        nav.updateAll(0f, 0f);
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long allocated = 0;
        for (int i = 0; i < 6000; i++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            nav.update(i % 12, 0f);   // moves the grid three times in twelve
            if (i >= 5000) {
                allocated += threads.getCurrentThreadAllocatedBytes() - before;
            }
        }
        assertThat(allocated).as("bytes allocated over 1,000 updates").isZero();
    }

    @Test
    void afterDisposeItHearsOfNoMoreRooms() {
        nav.dispose();
        streamer.prime(0f, 0f);
        assertThat(nav.update(0f, 0f)).isFalse();
        assertThat(open(0.1f, 0.1f)).isFalse();
    }

    @Test
    void aSizeThatIsNoMultipleOfTheCellIsRefusedWithBothNumbers() {
        assertThatThrownBy(() -> new RoomNav(world, events, CELL, 48.2f, 0.5f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("48.2").hasMessageContaining("0.5");
        assertThatThrownBy(() -> new RoomNav(world, events, CELL, 48f, 0f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RoomNav(world, events, 0f, 48f, 0.5f))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void frames(int n) {
        frames(n, 0f, 0f);
    }

    private void frames(int n, float x, float z) {
        for (int i = 0; i < n; i++) {
            nav.update(x, z);
        }
    }

    /** Compares every cell in a loaded room with what the collision says; returns how many. */
    private int sameAsTheBuilder() {
        Collision collision = new Collision(world, new DefaultEventBus(true));
        collision.step();
        NavGrid other = new NavGrid(grid.width(), grid.depth(), grid.cellSize(), grid.originX(), grid.originZ());
        new NavGridBuilder(collision, world).agentRadius(RoomNav.AGENT_RADIUS).build(other);
        int looked = 0;
        int differ = 0;
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                if (inARoom(grid.centerX(x), grid.centerZ(z))) {
                    looked++;
                    differ += grid.isWalkable(x, z) == other.isWalkable(x, z) ? 0 : 1;
                } else {
                    assertThat(grid.isWalkable(x, z)).as("outside the rooms").isFalse();
                }
            }
        }
        assertThat(differ).as("cells that differ of " + looked).isZero();
        return looked;
    }

    private boolean inARoom(float x, float z) {
        int sx = streamer.sectorX(x);
        int sz = streamer.sectorZ(z);
        SectorLayout l = streamer.layout(sx, sz);
        if (l == null) {
            return false;
        }
        int side = TestModules.generator().rules().grid();
        int room = l.roomAt((int) Math.floor((x + CELL / 2f) / CELL) - sx * side,
                (int) Math.floor((z + CELL / 2f) / CELL) - sz * side);
        return room >= 0 && streamer.isLoaded(sx, sz, room);
    }
}
