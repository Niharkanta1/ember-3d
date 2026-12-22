package dev.ember3d.tiles;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.tiles.TileSet.Role;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every role in every turn, and variants (F3-109). */
class TileRulesTest {

    @TempDir
    Path folder;
    private TileAssets game;
    private TileSet set;
    private TileGrid grid = new TileGrid();
    private TileRules rules;

    @BeforeEach
    void read() throws Exception {
        game = new TileAssets(folder, Map.of("tileset.test", TileAssets.SET));
        List<String> problems = new ArrayList<>();
        set = TileSet.read(game.assets, "tileset.test", problems);
        assertThat(problems).isEmpty();
        fresh();
    }

    @AfterEach
    void close() {
        game.close();
    }

    private void fresh() {
        grid = new TileGrid();
        rules = new TileRules(set, grid);
    }

    /** Turns an offset right-handed about +Y. */
    private static int[] turned(int x, int z, int quarters) {
        for (int i = 0; i < quarters; i++) {
            int was = x;
            x = z;
            z = -was;
        }
        return new int[] {x, z};
    }

    private void cells(Role role, int... offsets) {
        for (int turn = 0; turn < 4; turn++) {
            for (int at : new int[] {0, -16, 15}) {   // inside a chunk, and at its borders
                fresh();
                grid.set(TileGrid.CELLS, at, at, 0, 1);
                for (int i = 0; i < offsets.length; i += 2) {
                    int[] o = turned(offsets[i], offsets[i + 1], turn);
                    grid.set(TileGrid.CELLS, at + o[0], at + o[1], 0, 1);
                }
                rules.cell(at, at, 0);
                assertThat(rules.piece.role).as("turn %s at %s", turn, at).isEqualTo(role);
                if (role != Role.SINGLE) {
                    int half = role == Role.STRIP ? 1 : 3;
                    assertThat(rules.turn & half).as("%s, turn %s at %s", role, turn, at).isEqualTo(turn & half);
                }
            }
        }
    }

    @Test
    void cellsTakeTheirRoleFromTheirNeighbours() {
        cells(Role.EDGE, 1, 0, -1, 0, 0, -1);
        cells(Role.OUTER_CORNER, -1, 0, 0, -1);
        cells(Role.INNER_CORNER, 1, 0, -1, 0, 0, 1, 0, -1, -1, -1, -1, 1, 1, -1);
        cells(Role.STRIP, 0, 1, 0, -1);
        cells(Role.END, 0, -1);
        cells(Role.SINGLE);
    }

    @Test
    void aCellWithAllEightNeighboursIsAMiddleAndAnotherGroupIsNoNeighbour() {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                grid.set(TileGrid.CELLS, x, z, 0, 1);
            }
        }
        rules.cell(0, 0, 0);
        assertThat(rules.piece.role).isEqualTo(Role.MIDDLE);

        grid.set(TileGrid.CELLS, 0, 1, 0, 4);
        rules.cell(0, 0, 0);
        assertThat(rules.piece.role).isEqualTo(Role.EDGE);
        assertThat(rules.turn).isZero();
    }

    /** Walls leave the corner (0, 0) towards these sides, by their number at turn 0. */
    private void posts(Role role, int... sides) {
        for (int turn = 0; turn < 4; turn++) {
            fresh();
            for (int side : sides) {
                switch (side + turn & 3) {
                    case 0 -> grid.set(TileGrid.WALLS_Z, 0, 0, 0, 2);
                    case 1 -> grid.set(TileGrid.WALLS_X, 0, 0, 0, 2);
                    case 2 -> grid.set(TileGrid.WALLS_Z, 0, -1, 0, 2);
                    default -> grid.set(TileGrid.WALLS_X, -1, 0, 0, 2);
                }
            }
            rules.post(0, 0, 0);
            if (role == null) {
                assertThat(rules.piece).isNull();
            } else {
                assertThat(rules.piece.role).as("turn %s", turn).isEqualTo(role);
                assertThat(rules.turn).as("%s, turn %s", role, turn).isEqualTo(role == Role.CROSS ? 0 : turn);
            }
        }
    }

    @Test
    void postsTakeTheirRoleFromTheWallsThatMeet() {
        posts(Role.END, 1);
        posts(Role.CORNER, 0, 1);
        posts(Role.TEE, 0, 1, 3);
        posts(Role.CROSS, 0, 1, 2, 3);
        posts(null, 1, 3);
    }

    @Test
    void aWallAlongZIsTheWallAlongXTurnedOnceAndAFixedPieceTurnsFromThere() {
        grid.set(TileGrid.WALLS_X, 2, 3, 0, 2);
        grid.set(TileGrid.WALLS_Z, 2, 3, 0, 2);
        rules.wall(TileGrid.WALLS_X, 2, 3, 0);
        assertThat(rules.piece.role).isEqualTo(Role.STRAIGHT);
        assertThat(rules.turn).isZero();
        rules.wall(TileGrid.WALLS_Z, 2, 3, 0);
        assertThat(rules.turn).isEqualTo(1);

        grid.fix(TileGrid.WALLS_Z, 2, 3, 0, 5, 2);
        rules.wall(TileGrid.WALLS_Z, 2, 3, 0);
        assertThat(rules.piece.role).isEqualTo(Role.DOOR);
        assertThat(rules.turn).isEqualTo(3);
        grid.set(TileGrid.WALLS_Z, 2, 3, 0, 2);
        rules.wall(TileGrid.WALLS_Z, 2, 3, 0);
        assertThat(rules.piece.role).as("painting takes the piece set by hand away").isEqualTo(Role.STRAIGHT);
    }

    @Test
    void missingRolesFallBackAndVariantsFollowTheirWeights() {
        grid.set(TileGrid.CELLS, 0, 0, 0, 3);
        rules.cell(0, 0, 0);
        assertThat(rules.piece.role).isEqualTo(Role.MIDDLE);

        int[] seen = new int[3];
        int[] turns = new int[4];
        for (int x = 0; x < 102; x++) {
            for (int z = 0; z < 102; z++) {
                grid.set(TileGrid.CELLS, x, z, 1, 1);
            }
        }
        for (int x = 1; x < 101; x++) {
            for (int z = 1; z < 101; z++) {
                rules.cell(x, z, 1);
                int variant = set.group(1).of(Role.MIDDLE).indexOf(rules.piece);
                seen[variant]++;
                if (variant == 2) {
                    turns[rules.turn]++;
                } else {
                    assertThat(rules.turn).isZero();
                }
            }
        }
        assertThat(seen[0]).isBetween(4700, 5300);
        assertThat(seen[1]).isBetween(2300, 2700);
        for (int each : turns) {
            assertThat(each).isBetween(500, 750);
        }
    }
}
