package dev.ember3d.tiles;

import dev.ember3d.tiles.TileSet.Group;
import dev.ember3d.tiles.TileSet.Piece;
import dev.ember3d.tiles.TileSet.Role;
import java.util.List;

/**
 * Chooses the piece of each place from what is painted around it (F3-109). Whole numbers only, so every machine chooses
 * alike. Sides are numbered as {@link TileSide}, so a quarter turn adds one.
 *
 * <p>How a piece is modelled, at turn 0:
 * <ul>
 *   <li>cells: {@code edge} is open to +Z; {@code outer-corner} to +Z and +X; {@code inner-corner} misses the cell
 *       between them; {@code strip} runs along Z; {@code end} goes on to -Z only;</li>
 *   <li>walls: along X, with the front to +Z;</li>
 *   <li>posts, at the corner of cells: an {@code end}'s wall goes to +X; {@code corner} has walls to +Z and +X;
 *       {@code tee} has none to -Z.</li>
 * </ul>
 */
final class TileRules {

    private final TileSet set;
    private final TileGrid grid;
    /** What the last call chose; null for nothing. */
    Piece piece;
    int turn;
    /** The group of the last post. */
    Group group;

    TileRules(TileSet set, TileGrid grid) {
        this.set = set;
        this.grid = grid;
    }

    void cell(int x, int z, int storey) {
        piece = null;
        int number = grid.get(TileGrid.CELLS, x, z, storey);
        if (number == 0) {
            return;
        }
        group = set.group(number);
        if (byHand(TileGrid.CELLS, x, z, storey)) {
            return;
        }
        int open = 0;   // a bit for each side
        for (TileSide side : SIDES) {
            if (grid.get(TileGrid.CELLS, x + side.x, z + side.z, storey) != number) {
                open |= 1 << side.ordinal();
            }
        }
        Role role = Role.MIDDLE;
        int quarter = 0;
        switch (Integer.bitCount(open)) {
            case 0 -> {
                for (int i = 3; i >= 0; i--) {
                    TileSide a = SIDES[i];
                    TileSide b = SIDES[i + 1 & 3];
                    if (grid.get(TileGrid.CELLS, x + a.x + b.x, z + a.z + b.z, storey) != number) {
                        role = Role.INNER_CORNER;
                        quarter = i;
                    }
                }
            }
            case 1 -> {
                role = Role.EDGE;
                quarter = Integer.numberOfTrailingZeros(open);
            }
            case 2 -> {
                boolean across = open == 0b0101 || open == 0b1010;
                role = across ? Role.STRIP : Role.OUTER_CORNER;
                quarter = across ? open == 0b1010 ? 0 : 1 : firstOfPair(open);
            }
            case 3 -> {
                role = Role.END;
                quarter = Integer.numberOfTrailingZeros(~open) + 2 & 3;
            }
            default -> role = Role.SINGLE;
        }
        choose(role, quarter, TileGrid.CELLS, x, z, storey);
    }

    /** The wall on one edge of a cell; {@code layer} says which. */
    void wall(int layer, int x, int z, int storey) {
        piece = null;
        int number = grid.get(layer, x, z, storey);
        if (number == 0) {
            return;
        }
        group = set.group(number);
        if (!byHand(layer, x, z, storey)) {
            choose(Role.STRAIGHT, layer == TileGrid.WALLS_X ? 0 : 1, layer, x, z, storey);
        }
    }

    /** The post at the corner of a cell towards -X and -Z. */
    void post(int x, int z, int storey) {
        piece = null;
        int walls = 0;
        int number = 0;
        for (int side = 3; side >= 0; side--) {
            int its = switch (side) {
                case 0 -> grid.get(TileGrid.WALLS_Z, x, z, storey);
                case 1 -> grid.get(TileGrid.WALLS_X, x, z, storey);
                case 2 -> grid.get(TileGrid.WALLS_Z, x, z - 1, storey);
                default -> grid.get(TileGrid.WALLS_X, x - 1, z, storey);
            };
            if (its != 0) {
                walls |= 1 << side;
                number = its;
            }
        }
        if (number == 0 || walls == 0b0101 || walls == 0b1010) {
            return;
        }
        Role role;
        int quarter;
        switch (Integer.bitCount(walls)) {
            case 1 -> {
                role = Role.END;
                quarter = Integer.numberOfTrailingZeros(walls) + 3 & 3;
            }
            case 2 -> {
                role = Role.CORNER;
                quarter = firstOfPair(walls);
            }
            case 3 -> {
                role = Role.TEE;
                quarter = Integer.numberOfTrailingZeros(~walls) + 2 & 3;
            }
            default -> {
                role = Role.CROSS;
                quarter = 0;
            }
        }
        group = set.group(number);
        if (group.of(role) != null) {   // a corner without a post is no corner of a wall
            choose(role, quarter, 3, x, z, storey);
        }
    }

    private static final TileSide[] SIDES = TileSide.values();

    /** Of two neighbouring sides, the one from which a quarter turn leads to the other. */
    private static int firstOfPair(int bits) {
        return bits == 0b1001 ? 3 : Integer.numberOfTrailingZeros(bits);
    }

    private boolean byHand(int layer, int x, int z, int storey) {
        int fixed = grid.fixed(layer, x, z, storey);
        if (fixed < 0) {
            return false;
        }
        piece = group.pieces.get(fixed >> 2);
        turn = (fixed & 3) + Math.max(0, piece.turn) + (layer == TileGrid.WALLS_Z ? 1 : 0) & 3;
        return true;
    }

    private void choose(Role role, int quarter, int layer, int x, int z, int storey) {
        List<Piece> pieces = group.of(role);
        boolean open = role == Role.MIDDLE || role == Role.SINGLE || role == Role.CROSS;
        if (pieces == null) {
            role = layer == TileGrid.CELLS ? Role.MIDDLE : Role.STRAIGHT;
            pieces = group.of(role);
        }
        int chance = hash(x, z, storey, layer);
        int left = (chance >>> 2) % group.weight(role);
        int i = 0;
        while (left >= pieces.get(i).weight) {
            left -= pieces.get(i++).weight;
        }
        piece = pieces.get(i);
        int own = piece.turn == TileSet.ANY ? open ? chance & 3 : 0 : piece.turn;
        turn = quarter + own & 3;
    }

    /** A number of 0 or more that looks like chance and is the same for the same place. */
    static int hash(int x, int z, int storey, int layer) {
        int h = x * 0x27d4eb2d ^ z * 0x165667b1 ^ (storey * 4 + layer) * 0x9e3779b1;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return h & 0x7fffffff;
    }
}
