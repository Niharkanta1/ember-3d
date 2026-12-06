package dev.ember3d.spike.s307;

import com.badlogic.gdx.utils.IntArray;

/**
 * Spike S3-07 (throwaway): planar collision on the XZ plane, the prototype of {@code ember.collision} (ADR3-005).
 * Static boxes are indexed in a uniform grid; circles move with sliding against them; movers are hashed into the same
 * grid once per step for separation and projectile hits. Nothing is allocated per step.
 */
final class ArenaCollision {

    private final float cell;
    private final float originX;
    private final float originZ;
    private final int cols;
    private final int rows;
    /** Static boxes: minX, minZ, maxX, maxZ. */
    private final float[] boxes;
    private int boxCount;
    private final IntArray[] boxCells;
    /** Movers per cell, rebuilt every step: head index per cell, next index per mover. */
    private final int[] moverHead;
    private final int[] moverNext;
    private final float[] moverX;
    private final float[] moverZ;
    private int moverCount;
    private final int maxMovers;
    private int stamp;
    private final int[] boxStamp;

    ArenaCollision(float originX, float originZ, float size, float cell, int maxBoxes, int maxMovers) {
        this.cell = cell;
        this.originX = originX;
        this.originZ = originZ;
        cols = (int) Math.ceil(size / cell);
        rows = cols;
        boxes = new float[maxBoxes * 4];
        boxStamp = new int[maxBoxes];
        boxCells = new IntArray[cols * rows];
        for (int i = 0; i < boxCells.length; i++) {
            boxCells[i] = new IntArray(4);
        }
        this.maxMovers = maxMovers;
        moverHead = new int[cols * rows];
        moverNext = new int[maxMovers];
        moverX = new float[maxMovers];
        moverZ = new float[maxMovers];
    }

    void addBox(float minX, float minZ, float maxX, float maxZ) {
        int b = boxCount++;
        boxes[b * 4] = minX;
        boxes[b * 4 + 1] = minZ;
        boxes[b * 4 + 2] = maxX;
        boxes[b * 4 + 3] = maxZ;
        for (int z = row(minZ); z <= row(maxZ); z++) {
            for (int x = col(minX); x <= col(maxX); x++) {
                if (x >= 0 && z >= 0 && x < cols && z < rows) {
                    boxCells[z * cols + x].add(b);
                }
            }
        }
    }

    private int col(float worldX) {
        return Math.max(0, Math.min(cols - 1, (int) Math.floor((worldX - originX) / cell)));
    }

    private int row(float worldZ) {
        return Math.max(0, Math.min(rows - 1, (int) Math.floor((worldZ - originZ) / cell)));
    }

    /**
     * Pushes the circle at {@code pos} (x, z) with {@code radius} out of every static box it overlaps, a few times,
     * so it slides along walls. Returns true when it touched a box.
     */
    boolean resolve(float[] pos, float radius) {
        boolean touched = false;
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            stamp++;
            int x0 = col(pos[0] - radius);
            int x1 = col(pos[0] + radius);
            int z0 = row(pos[1] - radius);
            int z1 = row(pos[1] + radius);
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    IntArray list = boxCells[z * cols + x];
                    for (int i = 0; i < list.size; i++) {
                        int b = list.items[i];
                        if (boxStamp[b] == stamp) {
                            continue;
                        }
                        boxStamp[b] = stamp;
                        if (pushOut(b, pos, radius)) {
                            moved = true;
                        }
                    }
                }
            }
            touched |= moved;
            if (!moved) {
                break;
            }
        }
        return touched;
    }

    private boolean pushOut(int b, float[] pos, float radius) {
        float minX = boxes[b * 4];
        float minZ = boxes[b * 4 + 1];
        float maxX = boxes[b * 4 + 2];
        float maxZ = boxes[b * 4 + 3];
        float nx = Math.max(minX, Math.min(pos[0], maxX));
        float nz = Math.max(minZ, Math.min(pos[1], maxZ));
        float dx = pos[0] - nx;
        float dz = pos[1] - nz;
        float d2 = dx * dx + dz * dz;
        if (d2 >= radius * radius) {
            return false;
        }
        if (d2 > 1e-10f) {
            float d = (float) Math.sqrt(d2);
            pos[0] = nx + dx / d * radius;
            pos[1] = nz + dz / d * radius;
        } else {   // centre inside: leave by the nearest side
            float left = pos[0] - minX;
            float right = maxX - pos[0];
            float near = pos[1] - minZ;
            float far = maxZ - pos[1];
            float m = Math.min(Math.min(left, right), Math.min(near, far));
            if (m == left) {
                pos[0] = minX - radius;
            } else if (m == right) {
                pos[0] = maxX + radius;
            } else if (m == near) {
                pos[1] = minZ - radius;
            } else {
                pos[1] = maxZ + radius;
            }
        }
        return true;
    }

    /**
     * The static box containing the point, or -1. When one is found, {@code normal} gets the box side the point came
     * through from (fromX, fromZ).
     */
    int pointHit(float x, float z, float fromX, float fromZ, float[] normal) {
        IntArray list = boxCells[row(z) * cols + col(x)];
        for (int i = 0; i < list.size; i++) {
            int b = list.items[i];
            float minX = boxes[b * 4];
            float minZ = boxes[b * 4 + 1];
            float maxX = boxes[b * 4 + 2];
            float maxZ = boxes[b * 4 + 3];
            if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) {
                normal[0] = fromX < minX ? -1f : fromX > maxX ? 1f : 0f;
                normal[1] = normal[0] != 0f ? 0f : fromZ < minZ ? -1f : 1f;
                return b;
            }
        }
        return -1;
    }

    /** Starts a new step's mover hash. */
    void clearMovers() {
        java.util.Arrays.fill(moverHead, -1);
        moverCount = 0;
    }

    /** Adds mover {@code id} (0 .. maxMovers-1) at (x, z). */
    void addMover(int id, float x, float z) {
        int c = row(z) * cols + col(x);
        moverX[id] = x;
        moverZ[id] = z;
        moverNext[id] = moverHead[c];
        moverHead[c] = id;
        moverCount++;
    }

    /**
     * Adds to {@code push} (x, z) the separation of the mover {@code self} at (x, z) from the movers within
     * {@code range}.
     */
    void separation(int self, float x, float z, float range, float[] push) {
        push[0] = 0f;
        push[1] = 0f;
        int x0 = col(x - range);
        int x1 = col(x + range);
        int z0 = row(z - range);
        int z1 = row(z + range);
        float r2 = range * range;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                for (int m = moverHead[cz * cols + cx]; m >= 0; m = moverNext[m]) {
                    if (m == self) {
                        continue;
                    }
                    float dx = x - moverX[m];
                    float dz = z - moverZ[m];
                    float d2 = dx * dx + dz * dz;
                    if (d2 < r2 && d2 > 1e-8f) {
                        float d = (float) Math.sqrt(d2);
                        float w = (range - d) / range;
                        push[0] += dx / d * w;
                        push[1] += dz / d * w;
                    }
                }
            }
        }
    }

    /** The first mover within {@code radius} of (x, z), or -1. */
    int moverAt(float x, float z, float radius) {
        int x0 = col(x - radius);
        int x1 = col(x + radius);
        int z0 = row(z - radius);
        int z1 = row(z + radius);
        float r2 = radius * radius;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                for (int m = moverHead[cz * cols + cx]; m >= 0; m = moverNext[m]) {
                    float dx = x - moverX[m];
                    float dz = z - moverZ[m];
                    if (dx * dx + dz * dz < r2) {
                        return m;
                    }
                }
            }
        }
        return -1;
    }

    int maxMovers() {
        return maxMovers;
    }
}
