package dev.ember3d.spike.s311;

/**
 * Where grass and trees grow (throwaway): rules from the seed and the place only, in integer arithmetic, so every
 * device places the same tufts and trees. Grass is tried on a lattice of 0.4 m cells and trees on one of 1.6 m cells,
 * each place jittered inside its cell.
 */
final class Scatter {

    static final int GRASS_CELL = 400;
    static final int GRASS_CELLS = Area.SIZE_MM / GRASS_CELL;
    static final int TREE_CELL = 1_600;
    static final int TREE_CELLS = Area.SIZE_MM / TREE_CELL;
    static final int KIND_SHORT = 0;
    static final int KIND_TALL = 1;
    static final int KIND_FLOWERING = 2;
    static final int TREE_BROADLEAF = 0;
    static final int TREE_PALM = 1;
    static final int TREE_CANOPY = 2;
    static final int TREE_BUSH = 3;

    private Scatter() {
    }

    /**
     * The grass tuft of cell i, j of area {@code area}: its kind, or -1 for none. {@code out} gets x and z in
     * millimetres and a hash for the tuft's own variation.
     */
    static int grass(GroundHeights ground, int area, int i, int j, int[] out) {
        int k = hash(area * 7_368_787 + j * 104_729 + i * 1_299_709 + 17);
        int x = area * Area.SIZE_MM + i * GRASS_CELL + GRASS_CELL / 2 + k % 321 - 160;
        int z = j * GRASS_CELL + GRASS_CELL / 2 + (k >>> 9) % 321 - 160;
        if (Math.abs(z - GroundHeights.PATH_Z) < 2_300 || z < 0 || z > Area.SIZE_MM) {
            return -1;
        }
        if (ground.height(x, z) < GroundHeights.WATER_LEVEL + 100 || steeperThan(ground, x, z, 704)) {
            return -1;   // not under water, not on cliffs (tan² 40° = 0.704)
        }
        int r = hash(k) % 100;
        if (r < 18) {
            return -1;   // bare patches
        }
        out[0] = x;
        out[1] = z;
        out[2] = hash(k + 1);
        if (r < 28) {
            return KIND_FLOWERING;
        }
        return ground.jungle(x, z) < -8_000 ? KIND_TALL : KIND_SHORT;
    }

    /**
     * The tree of cell i, j of area {@code area}: its kind, or -1 for none. {@code out} gets x and z in millimetres
     * and a hash for its size and turn.
     */
    static int tree(GroundHeights ground, int area, int i, int j, int[] out) {
        int k = hash(area * 15_485_863 + j * 7_919 + i * 104_723 + 91);
        int x = area * Area.SIZE_MM + i * TREE_CELL + TREE_CELL / 2 + k % 1_301 - 650;
        int z = j * TREE_CELL + TREE_CELL / 2 + (k >>> 11) % 1_301 - 650;
        if (Math.abs(z - GroundHeights.PATH_Z) < 4_500) {
            return -1;
        }
        int h = ground.height(x, z);
        if (h < GroundHeights.WATER_LEVEL + 300 || steeperThan(ground, x, z, 333)) {
            return -1;   // dry ground up to 30 degrees (tan² 30° = 0.333)
        }
        int chance = ground.jungle(x, z) > -10_000 ? 85 : 20;
        int r = hash(k) % 100;
        if (r >= chance) {
            return -1;
        }
        out[0] = x;
        out[1] = z;
        out[2] = hash(k + 3);
        int pick = (out[2] >>> 4) % 100;
        if (h < GroundHeights.WATER_LEVEL + 1_200 && pick < 60) {
            return TREE_PALM;   // palms by the water
        }
        return pick < 25 ? TREE_CANOPY : pick < 55 ? TREE_BROADLEAF : pick < 75 ? TREE_PALM : TREE_BUSH;
    }

    /** Whether the ground at x, z is steeper than the angle whose tangent squared is {@code tan2} thousandths. */
    private static boolean steeperThan(GroundHeights ground, int x, int z, int tan2) {
        long dx = ground.height(x + 500, z) - ground.height(x - 500, z);
        long dz = ground.height(x, z + 500) - ground.height(x, z - 500);
        return (dx * dx + dz * dz) * 1_000L > tan2 * 1_000_000L;
    }

    static int hash(int k) {
        int h = k * 0x9e3779b1;
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return h & 0x7fffffff;
    }
}
