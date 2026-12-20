package dev.ember3d.games.tumble.enemy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.navgrid.NavGrid;
import org.junit.jupiter.api.Test;

/** Where a Lobber climbs to throw from (F3-092): walkable cells by their heights on a 40 x 40 m grid of 0.5 m. */
class LobberAimTest {

    private final NavGrid grid = new NavGrid(80, 80, 0.5f, 0f, 0f);
    private final LobberAim aim = new LobberAim(grid);
    private final Vector2 out = new Vector2();

    LobberAimTest() {
        grid.enableHeights();
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                grid.setHeight(x, z, 0f);
            }
        }
    }

    private void raise(float x0, float z0, float x1, float z1, float height) {
        for (int z = grid.cellZ(z0); z < grid.cellZ(z1); z++) {
            for (int x = grid.cellX(x0); x < grid.cellX(x1); x++) {
                grid.setHeight(x, z, height);
            }
        }
    }

    @Test
    void picksTheNearestGroundHighEnoughWithinReach() {
        raise(10f, 26f, 14f, 30f, 2f);   // near the Lobber, 2 m up
        raise(28f, 26f, 32f, 30f, 3f);   // higher, but farther from the Lobber
        assertThat(aim.pick(10f, 32f, 20f, 0f, 20f, 1.5f, 12f, out)).isTrue();
        assertThat(out.x).isBetween(10f, 14f);
        assertThat(out.y).isBetween(26f, 30f);
    }

    @Test
    void takesLowerGroundWhenNoneIsAsHighAsItLikes() {
        raise(12f, 12f, 15f, 15f, 0.8f);
        assertThat(aim.pick(0f, 0f, 20f, 0f, 20f, 1.5f, 12f, out)).isTrue();
        assertThat(grid.height(grid.cellX(out.x), grid.cellZ(out.y))).isEqualTo(0.8f);
    }

    @Test
    void keepsAwayFromThePlayerAndOutsideItsReach() {
        raise(19f, 19f, 22f, 22f, 3f);   // high, but within 5 m of the player
        raise(36f, 36f, 39f, 39f, 3f);   // high, but beyond the search radius
        assertThat(aim.pick(0f, 0f, 20f, 0f, 20f, 1.5f, 12f, out)).isFalse();
    }

    @Test
    void groundThatCannotBeWalkedIsNotPicked() {
        raise(10f, 10f, 13f, 13f, 2f);
        for (int z = grid.cellZ(10f); z < grid.cellZ(13f); z++) {
            for (int x = grid.cellX(10f); x < grid.cellX(13f); x++) {
                grid.setWalkable(x, z, false);
            }
        }
        assertThat(aim.pick(0f, 0f, 20f, 0f, 20f, 1.5f, 12f, out)).isFalse();
    }
}
