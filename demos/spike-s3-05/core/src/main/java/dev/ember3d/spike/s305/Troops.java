package dev.ember3d.spike.s305;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavGrid;
import java.util.Random;

/** Two groups that walk through a gap of 4 m in a wall, past each other, on a flow field each. */
final class Troops {

    static final int SIZE = 128;
    static final float SPEED = 3.5f;
    private static final float RADIUS = 0.4f;
    private static final float APART = 1.1f;
    private static final int BUCKETS = 64;

    final int count;
    final NavGrid grid = new NavGrid(SIZE, SIZE, 1f, 0f, 0f);
    final float[] x;
    final float[] z;
    final float[] vx;
    final float[] vz;
    final float[] yaw;
    final boolean[] there;
    private final FlowField[] fields = {new FlowField(grid), new FlowField(grid)};
    private final float[][] goals = {{104f, 64f}, {24f, 64f}};
    private final int[] head = new int[BUCKETS * BUCKETS];
    private final int[] next;
    private final Vector2 way = new Vector2();
    int arrived;
    int turns;
    /** Cells a field may make in a step. */
    int cells = 4000;
    long fieldNanos;

    Troops(int count, long seed) {
        this.count = count;
        grid.fill(true);
        for (int i = 0; i < SIZE; i++) {
            grid.setWalkable(0, i, false);
            grid.setWalkable(SIZE - 1, i, false);
            grid.setWalkable(i, 0, false);
            grid.setWalkable(i, SIZE - 1, false);
            if (i < 62 || i > 65) {
                grid.setWalkable(63, i, false);
                grid.setWalkable(64, i, false);
            }
        }
        x = new float[count];
        z = new float[count];
        vx = new float[count];
        vz = new float[count];
        yaw = new float[count];
        there = new boolean[count];
        next = new int[count];
        Random random = new Random(seed);
        int across = (int) Math.ceil(Math.sqrt(count / 2f));
        for (int i = 0; i < count; i++) {
            int k = i / 2;
            float dx = (k % across - across / 2f) * 1.3f + random.nextFloat() * 0.3f;
            float dz = (k / across - across / 2f) * 1.3f + random.nextFloat() * 0.3f;
            x[i] = (i % 2 == 0 ? 42f : 86f) + dx;
            z[i] = 64f + dz;
        }
        aim();
        for (FlowField f : fields) {
            f.update();
        }
    }

    private void aim() {
        fields[0].setGoal(goals[0][0], goals[0][1]);
        fields[1].setGoal(goals[1][0], goals[1][1]);
        java.util.Arrays.fill(there, false);
        arrived = 0;
    }

    /** Sends both back. */
    void back() {
        float[] g = goals[0];
        goals[0] = goals[1];
        goals[1] = g;
        aim();
        turns++;
    }

    private int bucket(float v) {
        return Math.max(0, Math.min(BUCKETS - 1, (int) (v / 2f)));
    }

    void step(float dt) {
        long t = System.nanoTime();
        fields[0].update(cells);
        fields[1].update(cells);
        fieldNanos = System.nanoTime() - t;
        java.util.Arrays.fill(head, -1);
        for (int i = 0; i < count; i++) {
            int b = bucket(z[i]) * BUCKETS + bucket(x[i]);
            next[i] = head[b];
            head[b] = i;
        }
        arrived = 0;
        for (int i = 0; i < count; i++) {
            int team = i & 1;
            float wx = 0f;
            float wz = 0f;
            if (!there[i]) {
                if (fields[team].direction(x[i], z[i], way)) {
                    wx = way.x;
                    wz = way.y;
                }
                float gx = goals[team][0] - x[i];
                float gz = goals[team][1] - z[i];
                there[i] = gx * gx + gz * gz < 4f;
            }
            float px = 0f;
            float pz = 0f;
            float shiftX = 0f;
            float shiftZ = 0f;
            int bx = bucket(x[i]);
            int bz = bucket(z[i]);
            for (int cz = Math.max(0, bz - 1); cz <= Math.min(BUCKETS - 1, bz + 1); cz++) {
                for (int cx = Math.max(0, bx - 1); cx <= Math.min(BUCKETS - 1, bx + 1); cx++) {
                    for (int o = head[cz * BUCKETS + cx]; o >= 0; o = next[o]) {
                        if (o == i) {
                            continue;
                        }
                        float dx = x[i] - x[o];
                        float dz = z[i] - z[o];
                        float d2 = dx * dx + dz * dz;
                        boolean other = (o & 1) != team;
                        float reach = other ? 2f : APART;
                        if (d2 > reach * reach) {
                            continue;
                        }
                        float d = (float) Math.sqrt(d2) + 0.0001f;
                        dx /= d;
                        dz /= d;
                        if (d < APART && (!other || there[i] || there[o])) {
                            float s = (1f - d / APART) * 1.2f;
                            px += dx * s;
                            pz += dz * s;
                            if (there[o] && !other && !there[i] && d < RADIUS * 2.4f) {
                                float gx = goals[team][0] - x[i];
                                float gz = goals[team][1] - z[i];
                                there[i] = gx * gx + gz * gz < 144f;   // stands behind one who has arrived
                            }
                        }
                        if (other && dx * wx + dz * wz < -0.3f) {   // somebody comes towards it: keeps to the right
                            float s = (1f - d / reach) * 0.9f;
                            px += -wz * s;
                            pz += wx * s;
                        }
                        // those who walk against each other squeeze past
                        float body = other && !there[i] && !there[o] ? RADIUS : RADIUS * 2f;
                        if (d < body) {
                            float s = (body - d) * 0.4f;
                            shiftX += dx * s;
                            shiftZ += dz * s;
                        }
                    }
                }
            }
            if (there[i]) {
                arrived++;
                px *= 0.3f;
                pz *= 0.3f;
            }
            wx += px;
            wz += pz;
            float l = (float) Math.sqrt(wx * wx + wz * wz);
            float speed = there[i] ? l < 0.1f ? 0f : Math.min(1f, l) * 0.6f * SPEED : SPEED;
            float k = l > 0.001f ? speed / l : 0f;
            vx[i] += (wx * k - vx[i]) * 0.2f;
            vz[i] += (wz * k - vz[i]) * 0.2f;
            move(i, vx[i] * dt + shiftX, vz[i] * dt + shiftZ);
            if (vx[i] * vx[i] + vz[i] * vz[i] > 0.3f) {
                float want = (float) Math.toDegrees(Math.atan2(vx[i], vz[i]));
                float turn = ((want - yaw[i]) % 360f + 540f) % 360f - 180f;
                yaw[i] += Math.max(-9f, Math.min(9f, turn));
            }
        }
    }

    private boolean free(float px, float pz) {
        return grid.isWalkable(grid.cellX(px - RADIUS), grid.cellZ(pz - RADIUS))
                && grid.isWalkable(grid.cellX(px + RADIUS), grid.cellZ(pz - RADIUS))
                && grid.isWalkable(grid.cellX(px - RADIUS), grid.cellZ(pz + RADIUS))
                && grid.isWalkable(grid.cellX(px + RADIUS), grid.cellZ(pz + RADIUS));
    }

    private void move(int i, float dx, float dz) {
        if (free(x[i] + dx, z[i])) {
            x[i] += dx;
        } else {   // caught on a corner: to the middle of its cell
            dz += Math.signum(grid.centerZ(grid.cellZ(z[i])) - z[i]) * 0.02f;
        }
        if (free(x[i], z[i] + dz)) {
            z[i] += dz;
        } else if (free(x[i] + Math.signum(grid.centerX(grid.cellX(x[i])) - x[i]) * 0.02f, z[i])) {
            x[i] += Math.signum(grid.centerX(grid.cellX(x[i])) - x[i]) * 0.02f;
        }
    }
}
