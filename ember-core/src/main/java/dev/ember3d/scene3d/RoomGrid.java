package dev.ember3d.scene3d;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * The room grid's arithmetic (F3-035, ADR3-006): cells, sides and quarter turns about +Y, shared by the generator,
 * sector streaming and tests so they agree.
 * <ul>
 *   <li>A room module's origin is the centre of its cell (0, 0); cell (i, j) is centred at
 *       (i × cell, 0, j × cell).</li>
 *   <li>Sides: {@link #PLUS_Z} 0, {@link #PLUS_X} 1, {@link #MINUS_Z} 2, {@link #MINUS_X} 3.</li>
 *   <li>A quarter turn is right-handed about +Y, like {@code Transform} yaw: +Z goes to +X, so a cell offset
 *       (i, j) becomes (j, -i) and side s becomes s + 1. Any whole number of turns is taken modulo 4.</li>
 * </ul>
 * Every method is static and allocates nothing; they may be called every frame.
 *
 * <pre>{@code
 * Matrix4 at = RoomGrid.placement(3, 5, 1, 12f, new Matrix4());   // cell (3, 5), turned 90 degrees
 * Level room = loader.load(world(), "room.hall", at);
 * }</pre>
 */
@PublicApi
public final class RoomGrid {

    public static final int PLUS_Z = 0;
    public static final int PLUS_X = 1;
    public static final int MINUS_Z = 2;
    public static final int MINUS_X = 3;

    private static final int[] STEP_X = {0, 1, 0, -1};
    private static final int[] STEP_Z = {1, 0, -1, 0};
    /** cos and sin of 0, 90, 180 and 270 degrees. */
    private static final int[] COS = {1, 0, -1, 0};
    private static final int[] SIN = {0, 1, 0, -1};
    private static final String[] NAMES = {"+Z", "+X", "-Z", "-X"};

    private RoomGrid() {
    }

    /** The X step from a cell to its neighbour on {@code side}: 0, 1, 0, -1. */
    public static int stepX(int side) {
        return STEP_X[check(side)];
    }

    /** The Z step from a cell to its neighbour on {@code side}: 1, 0, -1, 0. */
    public static int stepZ(int side) {
        return STEP_Z[check(side)];
    }

    public static int opposite(int side) {
        return (check(side) + 2) & 3;
    }

    /** The side after {@code quarterTurns} turns. */
    public static int turnSide(int side, int quarterTurns) {
        return (check(side) + quarterTurns) & 3;
    }

    /** X of the cell offset (i, j) after {@code quarterTurns} turns. */
    public static int turnX(int i, int j, int quarterTurns) {
        return switch (quarterTurns & 3) {
            case 0 -> i;
            case 1 -> j;
            case 2 -> -i;
            default -> -j;
        };
    }

    /** Z of the cell offset (i, j) after {@code quarterTurns} turns. */
    public static int turnZ(int i, int j, int quarterTurns) {
        return switch (quarterTurns & 3) {
            case 0 -> j;
            case 1 -> -i;
            case 2 -> -j;
            default -> i;
        };
    }

    /**
     * The placement to pass to {@link LevelLoader#load(dev.ember3d.ecs.World, String, Matrix4)} for a module whose
     * cell (0, 0) sits on grid cell (cellX, cellZ), turned by {@code quarterTurns}. Returns {@code out}.
     */
    public static Matrix4 placement(int cellX, int cellZ, int quarterTurns, float cellSize, Matrix4 out) {
        checkCell(cellSize);
        int q = quarterTurns & 3;
        out.idt();
        float[] v = out.val;
        v[Matrix4.M00] = COS[q];
        v[Matrix4.M02] = SIN[q];
        v[Matrix4.M20] = -SIN[q];
        v[Matrix4.M22] = COS[q];
        v[Matrix4.M03] = cellX * cellSize;
        v[Matrix4.M23] = cellZ * cellSize;
        return out;
    }

    /**
     * Where a socket of a module placed at (cellX, cellZ), turned by {@code quarterTurns}, lies in the world: the
     * middle of its cell edge at y 0, written to {@code outPosition}. Returns the socket's side in the world.
     */
    public static int socketPose(RoomSocket socket, int cellX, int cellZ, int quarterTurns, float cellSize,
            Vector3 outPosition) {
        checkCell(cellSize);
        int q = quarterTurns & 3;
        int side = socket.side();
        float half = cellSize / 2f;
        float lx = socket.cellX() * cellSize + stepX(side) * half;
        float lz = socket.cellZ() * cellSize + stepZ(side) * half;
        outPosition.set(cellX * cellSize + COS[q] * lx + SIN[q] * lz, 0f,
                cellZ * cellSize - SIN[q] * lx + COS[q] * lz);
        return (side + q) & 3;
    }

    /**
     * The outer cell edge of a footprint of {@code width} x {@code depth} cells whose middle is nearest to the point
     * (x, z) of the module, written to {@code outEdge} as cell x, cell z and side. Returns the distance in metres
     * (F3-059: the room checks and the editor's sockets). Where two are as near, the first by cell x, cell z and side.
     */
    public static float nearestEdge(float x, float z, int width, int depth, float cellSize, int[] outEdge) {
        checkCell(cellSize);
        if (width < 1 || depth < 1) {
            throw new IllegalArgumentException("width and depth must be 1 or more (were " + width + " x " + depth + ")");
        }
        if (outEdge.length < 3) {
            throw new IllegalArgumentException("outEdge needs 3 places (has " + outEdge.length + ")");
        }
        float half = cellSize / 2f;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) {
                for (int side = 0; side < 4; side++) {
                    int nx = i + STEP_X[side];
                    int nz = j + STEP_Z[side];
                    if (nx >= 0 && nx < width && nz >= 0 && nz < depth) {
                        continue;   // an inner edge
                    }
                    float dx = x - (i * cellSize + STEP_X[side] * half);
                    float dz = z - (j * cellSize + STEP_Z[side] * half);
                    float d = (float) Math.sqrt(dx * dx + dz * dz);
                    if (d < best) {
                        best = d;
                        outEdge[0] = i;
                        outEdge[1] = j;
                        outEdge[2] = side;
                    }
                }
            }
        }
        return best;
    }

    /** "+Z", "+X", "-Z" or "-X", for messages. */
    static String name(int side) {
        return NAMES[check(side)];
    }

    private static int check(int side) {
        if (side < 0 || side > 3) {
            throw new IllegalArgumentException("side must be 0 to 3 (was " + side + ")");
        }
        return side;
    }

    private static void checkCell(float cellSize) {
        if (!(cellSize > 0f)) {
            throw new IllegalArgumentException("cellSize must be above 0 (was " + cellSize + ")");
        }
    }
}
