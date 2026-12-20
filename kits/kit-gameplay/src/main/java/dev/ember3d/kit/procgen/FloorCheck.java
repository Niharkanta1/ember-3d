package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds a floor above another in a place made by hand (F3-086): enemies find their way on a grid with one height for
 * each cell, so nobody may walk both on a bridge and under it. Give it every floor and solid box, then {@link #check}.
 * A floor counts where a character has room to stand on it ({@value #ROOM} m); two floors more than {@value #APART} m
 * apart over two cells or more beside each other are refused. For editors and loading, not for each frame.
 */
@PublicApi
public final class FloorCheck {

    /** Cells of 0.5 m, as the walking grid's. */
    public static final float CELL = GroundRule.SAMPLE_SPACING;
    /** Floors less far apart than this may lie over each other: the top of a crate and the ground. */
    public static final float APART = 2f;
    /** The room over a floor that a character needs, in metres. */
    public static final float ROOM = 1.8f;
    private static final float SLACK = 0.01f;
    private static final float WALKED = (float) Math.cos(Math.toRadians(AreaChecks.WALK_SLOPE)) - 1e-4f;
    private static final int NAMED = 5;
    /** How deep the ground counts as solid under its surface, in metres. */
    private static final float BELOW = 1000f;

    private final float minX;
    private final float minZ;
    private final int cellsX;
    private final int cellsZ;
    private final FloatArray[] floors;
    /** Bottom and top of every solid over a cell. */
    private final FloatArray[] solids;
    private final Matrix3 turn = new Matrix3();

    /** Looks at the rectangle from (minX, minZ), {@code sizeX} by {@code sizeZ} metres. */
    public FloorCheck(float minX, float minZ, float sizeX, float sizeZ) {
        if (!(sizeX > 0f) || !(sizeZ > 0f) || sizeX * sizeZ > 1_000_000f) {
            throw new IllegalArgumentException("the size must be above 0 and at most a square kilometre (was " + sizeX
                    + " x " + sizeZ + " m)");
        }
        this.minX = minX;
        this.minZ = minZ;
        cellsX = (int) Math.ceil(sizeX / CELL);
        cellsZ = (int) Math.ceil(sizeZ / CELL);
        floors = new FloatArray[cellsX * cellsZ];
        solids = new FloatArray[cellsX * cellsZ];
    }

    /** A level floor without thickness over a rectangle, such as the ground the place stands on. */
    public FloorCheck addFloor(float x0, float z0, float x1, float z1, float y) {
        for (int i = 0; i < floors.length; i++) {
            float x = centreX(i);
            float z = centreZ(i);
            if (x >= x0 && x < x1 && z >= z0 && z < z1) {
                add(floors, i, y);
            }
        }
        return this;
    }

    /**
     * A solid box; its top is a floor where it is no steeper than characters walk. {@code rotation} null: not turned.
     */
    public FloorCheck addBox(Vector3 centre, Vector3 halfExtents, Quaternion rotation) {
        if (rotation == null) {
            turn.idt();
        } else {
            turn.set(new Matrix4(rotation));
        }
        float[] m = turn.val;   // columns: the box's own axes in the world
        float[] half = {halfExtents.x, halfExtents.y, halfExtents.z};
        float reachX = Math.abs(m[0]) * half[0] + Math.abs(m[3]) * half[1] + Math.abs(m[6]) * half[2];
        float reachZ = Math.abs(m[2]) * half[0] + Math.abs(m[5]) * half[1] + Math.abs(m[8]) * half[2];
        for (int i = 0; i < floors.length; i++) {
            float dx = centreX(i) - centre.x;
            float dz = centreZ(i) - centre.z;
            if (Math.abs(dx) > reachX || Math.abs(dz) > reachZ) {
                continue;
            }
            // the upright line through the cell's centre against the three pairs of faces
            float low = Float.NEGATIVE_INFINITY;
            float high = Float.POSITIVE_INFINITY;
            float up = 0f;
            for (int a = 0; a < 3 && low < high; a++) {
                float at = dx * m[3 * a] + dz * m[3 * a + 2];
                float climb = m[3 * a + 1];
                if (Math.abs(climb) < 1e-6f) {
                    low = Math.abs(at) < half[a] ? low : high;
                    continue;
                }
                float one = (-half[a] - at) / climb;
                float two = (half[a] - at) / climb;
                low = Math.max(low, Math.min(one, two));
                if (Math.max(one, two) < high) {
                    high = Math.max(one, two);
                    up = Math.abs(climb);
                }
            }
            if (low < high) {
                add(solids, i, centre.y + low);
                add(solids, i, centre.y + high);
                if (up >= WALKED) {
                    add(floors, i, centre.y + high);
                }
            }
        }
        return this;
    }

    /**
     * The ground of {@code area} as a floor in every cell, its height under the cell's centre, and solid below it, so
     * that the top of a box sunk into a hillside is no floor; for a check over the ground of a hand-made place
     * (F3-090). Cells off the area are left.
     */
    FloorCheck addGround(AreaGround area) {
        for (int i = 0; i < floors.length; i++) {
            float x = centreX(i) - area.minX();
            float z = centreZ(i) - area.minZ();
            if (x >= 0f && z >= 0f && x <= GroundRule.SAMPLE_SPACING * (area.samplesX() - 1)
                    && z <= GroundRule.SAMPLE_SPACING * (area.samplesZ() - 1)) {
                float h = area.heightAtLocal(x, z);
                add(floors, i, h);
                add(solids, i, h - BELOW);
                add(solids, i, h);
            }
        }
        return this;
    }

    int cellsX() {
        return cellsX;
    }

    int cellsZ() {
        return cellsZ;
    }

    /** The cell whose square holds world (x, z), or -1. */
    int cellAt(float x, float z) {
        int cx = (int) Math.floor((x - minX) / CELL);
        int cz = (int) Math.floor((z - minZ) / CELL);
        return cx < 0 || cz < 0 || cx >= cellsX || cz >= cellsZ ? -1 : cz * cellsX + cx;
    }

    /** Adds to {@code out} the floors of cell {@code i} that a character has room on. */
    void standable(int i, FloatArray out) {
        for (int f = 0; floors[i] != null && f < floors[i].size; f++) {
            if (room(i, floors[i].get(f))) {
                out.add(floors[i].get(f));
            }
        }
    }

    /** What is wrong, a line for each pair of heights, each naming cells by their centres; empty when all is well. */
    public List<String> problems() {
        float[] lowest = new float[floors.length];
        float[] highest = new float[floors.length];
        boolean[] over = new boolean[floors.length];
        for (int i = 0; i < floors.length; i++) {
            lowest[i] = Float.POSITIVE_INFINITY;
            highest[i] = Float.NEGATIVE_INFINITY;
            for (int f = 0; floors[i] != null && f < floors[i].size; f++) {
                float h = floors[i].get(f);
                if (room(i, h)) {
                    lowest[i] = Math.min(lowest[i], h);
                    highest[i] = Math.max(highest[i], h);
                }
            }
            over[i] = highest[i] - lowest[i] > APART + SLACK;
        }
        List<String> problems = new ArrayList<>();
        int[] patch = new int[floors.length];
        for (int i = 0; i < floors.length; i++) {
            if (!over[i]) {
                continue;
            }
            int count = patch(i, over, patch);
            if (count < 2) {
                continue;
            }
            StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
                    "a floor at %.2f m lies above one at %.2f m over %d cells:", highest[i], lowest[i], count));
            for (int k = 0; k < Math.min(NAMED, count); k++) {
                text.append(String.format(Locale.ROOT, " (%.2f, %.2f)", centreX(patch[k]), centreZ(patch[k])));
            }
            problems.add(count > NAMED ? text.append(" ...").toString() : text.toString());
        }
        return problems;
    }

    /**
     * Refuses the place if a floor lies above another.
     *
     * @throws ProcgenException naming the place and the cells
     */
    public void check(String place) {
        List<String> problems = problems();
        if (!problems.isEmpty()) {
            throw new ProcgenException("Place \"" + place + "\" has a floor above another, which enemies cannot find"
                    + " their way on", problems);
        }
    }

    /** Collects the cells joined to {@code first} and takes them out of {@code over}; returns how many. */
    private int patch(int first, boolean[] over, int[] patch) {
        int count = 1;
        patch[0] = first;
        over[first] = false;
        for (int k = 0; k < count; k++) {
            int x = patch[k] % cellsX;
            int z = patch[k] / cellsX;
            for (int nz = Math.max(0, z - 1); nz <= Math.min(cellsZ - 1, z + 1); nz++) {
                for (int nx = Math.max(0, x - 1); nx <= Math.min(cellsX - 1, x + 1); nx++) {
                    int n = nz * cellsX + nx;
                    if (over[n]) {
                        over[n] = false;
                        patch[count++] = n;
                    }
                }
            }
        }
        return count;
    }

    /** Whether no solid fills the room over a floor at {@code h}. */
    private boolean room(int i, float h) {
        for (int s = 0; solids[i] != null && s < solids[i].size; s += 2) {
            if (solids[i].get(s) < h + ROOM - SLACK && solids[i].get(s + 1) > h + SLACK) {
                return false;
            }
        }
        return true;
    }

    private static void add(FloatArray[] cells, int i, float value) {
        if (cells[i] == null) {
            cells[i] = new FloatArray(4);
        }
        cells[i].add(value);
    }

    float centreX(int i) {
        return minX + (i % cellsX + 0.5f) * CELL;
    }

    float centreZ(int i) {
        return minZ + (i / cellsX + 0.5f) * CELL;
    }
}
