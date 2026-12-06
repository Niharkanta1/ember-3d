package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The grid itself (F3-025, criterion 1). */
class NavGridTest {

    private final NavGrid grid = new NavGrid(8, 4, 0.5f, -2f, 1f);

    @Test
    void worldToCellAndBackRoundTrip() {
        assertThat(grid.cellX(-2f)).isZero();
        assertThat(grid.cellX(-1.76f)).isZero();
        assertThat(grid.cellX(-1.5f)).isEqualTo(1);
        assertThat(grid.cellX(-2.01f)).isEqualTo(-1);
        assertThat(grid.cellZ(2.9f)).isEqualTo(3);
        for (int x = 0; x < 8; x++) {
            assertThat(grid.cellX(grid.centerX(x))).isEqualTo(x);
        }
        for (int z = 0; z < 4; z++) {
            assertThat(grid.cellZ(grid.centerZ(z))).isEqualTo(z);
        }
        assertThat(grid.centerX(0)).isEqualTo(-1.75f);
        assertThat(grid.centerZ(3)).isEqualTo(2.75f);
    }

    @Test
    void cellsOutsideReadAsBlockedAndCannotBeSet() {
        assertThat(grid.isWalkable(0, 0)).isTrue();
        assertThat(grid.isWalkable(-1, 0)).isFalse();
        assertThat(grid.isWalkable(8, 0)).isFalse();
        assertThat(grid.isWalkable(0, 4)).isFalse();
        assertThatThrownBy(() -> grid.setWalkable(8, 0, false)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> grid.setCost(0, -1, 2)).isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void changesBumpTheVersionOnlyWhenSomethingChanges() {
        int v = grid.version();
        grid.setWalkable(1, 1, true);
        assertThat(grid.version()).isEqualTo(v);
        grid.setWalkable(1, 1, false);
        assertThat(grid.version()).isEqualTo(v + 1);
        assertThat(grid.isWalkable(1, 1)).isFalse();
        grid.setCost(2, 2, 7);
        assertThat(grid.version()).isEqualTo(v + 2);
        assertThat(grid.cost(2, 2)).isEqualTo(7);
        grid.setCost(2, 2, 7);
        assertThat(grid.version()).isEqualTo(v + 2);
        grid.fill(true);
        assertThat(grid.isWalkable(1, 1)).isTrue();
        assertThat(grid.cost(2, 2)).isEqualTo(1);
    }

    @Test
    void badArgumentsThrow() {
        assertThatThrownBy(() -> new NavGrid(0, 4, 1f, 0f, 0f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NavGrid(4, 4, 0f, 0f, 0f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> grid.setCost(0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> grid.setCost(0, 0, 256)).isInstanceOf(IllegalArgumentException.class);
        grid.setCost(0, 0, 255);
        assertThat(grid.cost(0, 0)).isEqualTo(255);
    }
}
