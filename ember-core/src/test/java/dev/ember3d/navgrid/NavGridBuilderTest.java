package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.Test;

/** Building grids from planar colliders (F3-025, criterion 2). */
class NavGridBuilderTest {

    private final World world = new World(true);
    private final Collision collision = new Collision(world, new DefaultEventBus(false));
    /** 10 x 10 cells of 1 m from (0, 0). */
    private final NavGrid grid = new NavGrid(10, 10, 1f, 0f, 0f);

    @Test
    void aBoxBlocksTheCellsAnAgentAtTheirCentreWouldTouch() {
        box(5f, 5f, 1f, 1f);   // covers 4..6 on X and Z
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(0.4f).build(grid);
        // centres 4.5 and 5.5 are inside; 3.5 is 0.5 from the edge (more than 0.4); 6.5 likewise
        for (int z = 0; z < 10; z++) {
            for (int x = 0; x < 10; x++) {
                boolean inside = x >= 4 && x <= 5 && z >= 4 && z <= 5;
                assertThat(grid.isWalkable(x, z)).as("cell %d, %d", x, z).isEqualTo(!inside);
            }
        }
        // a larger agent reaches one more ring (edge at 4: centre 3.5 is 0.5 away)
        new NavGridBuilder(collision, world).agentRadius(0.6f).build(grid);
        assertThat(grid.isWalkable(3, 5)).isFalse();
        assertThat(grid.isWalkable(2, 5)).isTrue();
        assertThat(grid.isWalkable(3, 3)).isTrue();   // the corner is 0.71 from (3.5, 3.5)
    }

    @Test
    void circlesAndPolygonsBlockToo() {
        int c = entity(2.5f, 2.5f);
        world.add(c, new Collider()).radius = 0.3f;
        int p = entity(7f, 7f);
        Collider poly = world.add(p, new Collider());
        poly.shape = Collider.Shape.POLYGON;
        poly.points = new float[] {-0.2f, -0.2f, 0.8f, -0.2f, -0.2f, 0.8f};
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(0.3f).build(grid);
        assertThat(grid.isWalkable(2, 2)).isFalse();
        assertThat(grid.isWalkable(3, 2)).isTrue();
        assertThat(grid.isWalkable(7, 7)).isFalse();   // (7.5, 7.5) is inside the triangle's reach
        assertThat(grid.isWalkable(6, 6)).isTrue();
    }

    @Test
    void triggersMoversOtherLayersAndOtherHeightsDoNotBlock() {
        int trigger = box(1f, 1f, 0.5f, 0.5f);
        world.get(trigger, Collider.class).trigger = true;
        int mover = entity(3.5f, 3.5f);
        world.add(mover, new Collider()).radius = 0.4f;
        world.add(mover, new Mover());
        int layered = box(5.5f, 5.5f, 0.5f, 0.5f);
        world.get(layered, Collider.class).layer = 3;
        int high = box(7.5f, 7.5f, 0.5f, 0.5f);
        world.get(high, Collider.class).minY = 1.5f;
        collision.setQueryTriggers(true);   // the builder skips triggers either way
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(0.2f).mask(~(1 << 3)).height(0.5f).build(grid);
        assertThat(grid.isWalkable(1, 1)).isTrue();
        assertThat(grid.isWalkable(3, 3)).isTrue();
        assertThat(grid.isWalkable(5, 5)).isTrue();
        assertThat(grid.isWalkable(7, 7)).isTrue();
        new NavGridBuilder(collision, world).agentRadius(0.2f).height(2f).build(grid);
        assertThat(grid.isWalkable(5, 5)).isFalse();
        assertThat(grid.isWalkable(7, 7)).isFalse();
    }

    @Test
    void aRegionBuildChangesOnlyItsCells() {
        NavGridBuilder builder = new NavGridBuilder(collision, world).agentRadius(0.2f);
        int crate = box(2.5f, 2.5f, 0.5f, 0.5f);
        box(7.5f, 7.5f, 0.5f, 0.5f);
        collision.step();
        builder.build(grid);
        assertThat(grid.isWalkable(2, 2)).isFalse();
        assertThat(grid.isWalkable(7, 7)).isFalse();
        // the crate breaks, and someone marked a far cell by hand
        world.destroy(crate);
        grid.setWalkable(0, 9, false);
        collision.step();
        int version = grid.version();
        builder.build(grid, 2f, 2f, 3f, 3f);
        assertThat(grid.isWalkable(2, 2)).isTrue();
        assertThat(grid.isWalkable(7, 7)).isFalse();
        assertThat(grid.isWalkable(0, 9)).isFalse();
        assertThat(grid.version()).isEqualTo(version + 1);
    }

    private int box(float x, float z, float halfX, float halfZ) {
        int e = entity(x, z);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
        return e;
    }

    private int entity(float x, float z) {
        int e = world.create();
        Transform t = new Transform();
        t.position.set(x, 0f, z);
        world.add(e, t);
        return e;
    }
}
