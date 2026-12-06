package dev.ember3d.demo.arena;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collider;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import org.junit.jupiter.api.Test;

/** The hand-made room (F3-033): its pieces, colliders and navigation grid. */
class ArenaLayoutTest {

    final ArenaWorld arena = new ArenaWorld();
    final NavGrid grid = arena.grid;

    @Test
    void everyGateReachesTheCentreAndThePlayersStartIsFree() {
        FlowField field = new FlowField(grid);
        field.setGoal(ArenaLayout.START_X, ArenaLayout.START_Z);
        field.update();

        assertThat(grid.isWalkable(grid.cellX(ArenaLayout.START_X), grid.cellZ(ArenaLayout.START_Z))).isTrue();
        Vector2 dir = new Vector2();
        for (int i = 0; i < ArenaLayout.GATES.length; i += 2) {
            float x = ArenaLayout.GATES[i];
            float z = ArenaLayout.GATES[i + 1];
            assertThat(grid.isWalkable(grid.cellX(x), grid.cellZ(z))).as("gate %d", i / 2).isTrue();
            assertThat(field.reachable(x, z)).as("gate %d", i / 2).isTrue();
            assertThat(field.direction(x, z, dir)).isTrue();
            assertThat(field.distance(x, z)).isLessThan(16f);   // around the pillar, not around the room
        }
        // every slot of a group, 1.2 m either side of a gate, stands on a walkable cell
        for (int i = 0; i < ArenaLayout.GATES.length; i += 2) {
            float gx = ArenaLayout.GATES[i];
            float gz = ArenaLayout.GATES[i + 1];
            for (float side = -1.2f; side <= 1.2f; side += 1.2f) {
                float x = gz != 0f ? gx + side : gx;
                float z = gz != 0f ? gz : gz + side;
                assertThat(field.reachable(x, z)).as("gate %d side %s", i / 2, side).isTrue();
            }
        }
    }

    @Test
    void theRoomIsWalledAndHasItsCover() {
        int walls = 0;
        int boxes = 0;
        IntArray colliders = arena.world.family(Collider.class).entities();
        for (int i = 0; i < colliders.size; i++) {
            if (arena.world.has(colliders.get(i), Model.class)) {
                boxes++;
            } else {
                walls++;
            }
        }
        int instanced = 0;
        IntArray models = arena.world.family(Model.class).entities();
        for (int i = 0; i < models.size; i++) {
            instanced += arena.world.get(models.get(i), Model.class).instanced ? 1 : 0;
        }
        int outlined = arena.world.family(Outline.class).entities().size;
        assertThat(walls).isEqualTo(4);
        assertThat(boxes).isEqualTo(ArenaLayout.BLOCKS.length + ArenaLayout.PILLARS.length
                + ArenaLayout.BARRELS.length);
        assertThat(outlined).isEqualTo(boxes);
        assertThat(instanced).isEqualTo(36 + 24);   // floor tiles and wall pieces
        // the edge cells are blocked by the walls; about three quarters of the room is walkable
        assertThat(grid.isWalkable(0, 0)).isFalse();
        int walkable = 0;
        for (int x = 0; x < grid.width(); x++) {
            for (int z = 0; z < grid.depth(); z++) {
                walkable += grid.isWalkable(x, z) ? 1 : 0;
            }
        }
        assertThat(walkable).isBetween(grid.width() * grid.depth() / 2, grid.width() * grid.depth() * 9 / 10);
    }
}
