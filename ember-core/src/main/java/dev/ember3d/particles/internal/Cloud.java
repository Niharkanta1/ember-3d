package dev.ember3d.particles.internal;

/** The particles of one emitter that plays (F3-120): packed at the front of arrays that are used again. */
final class Cloud {

    /** On {@link #hits}: it sticks where it hit. */
    static final int STUCK = -1;

    final int size;               // the power of two that the arrays hold
    int count;
    final float[] position;       // xyz
    final float[] velocity;       // xyz
    final float[] checked;        // xyz: until where the way was free
    final float[] age;
    final float[] life;
    final float[] large;          // times the size over life
    final float[] turn;           // degrees
    final float[] spin;
    final float[] mix;            // between the two colours; also what is random for good
    final int[] hits;
    final int[] trail;            // of the ribbons, or 0 (F3-121)
    final int[] order;            // for drawing the far ones first
    final float[] depth;
    boolean seen;                 // by the camera that is written for
    // around all of them
    float minX;
    float minY;
    float minZ;
    float maxX;
    float maxY;
    float maxZ;

    Cloud(int size) {
        this.size = size;
        position = new float[size * 3];
        velocity = new float[size * 3];
        checked = new float[size * 3];
        age = new float[size];
        life = new float[size];
        large = new float[size];
        turn = new float[size];
        spin = new float[size];
        mix = new float[size];
        hits = new int[size];
        trail = new int[size];
        order = new int[size];
        depth = new float[size];
    }

    /** Takes all of a smaller one over. */
    void take(Cloud c) {
        count = c.count;
        System.arraycopy(c.position, 0, position, 0, count * 3);
        System.arraycopy(c.velocity, 0, velocity, 0, count * 3);
        System.arraycopy(c.checked, 0, checked, 0, count * 3);
        System.arraycopy(c.age, 0, age, 0, count);
        System.arraycopy(c.life, 0, life, 0, count);
        System.arraycopy(c.large, 0, large, 0, count);
        System.arraycopy(c.turn, 0, turn, 0, count);
        System.arraycopy(c.spin, 0, spin, 0, count);
        System.arraycopy(c.mix, 0, mix, 0, count);
        System.arraycopy(c.hits, 0, hits, 0, count);
        System.arraycopy(c.trail, 0, trail, 0, count);
    }

    /** The last takes the place of one that ended. */
    void end(int i) {
        int last = --count;
        if (i == last) {
            return;
        }
        for (int k = 0; k < 3; k++) {
            position[i * 3 + k] = position[last * 3 + k];
            velocity[i * 3 + k] = velocity[last * 3 + k];
            checked[i * 3 + k] = checked[last * 3 + k];
        }
        age[i] = age[last];
        life[i] = life[last];
        large[i] = large[last];
        turn[i] = turn[last];
        spin[i] = spin[last];
        mix[i] = mix[last];
        hits[i] = hits[last];
        trail[i] = trail[last];
    }

    void noBounds() {
        minX = minY = minZ = Float.MAX_VALUE;
        maxX = maxY = maxZ = -Float.MAX_VALUE;
    }

    void bound(float x, float y, float z) {
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
    }

    /** Puts {@link #order} into the order of {@link #depth}, the farthest first; nearly in order from before. */
    void sort() {
        for (int gap = count / 2; gap > 0; gap /= 2) {
            for (int i = gap; i < count; i++) {
                int it = order[i];
                float d = depth[it];
                int k = i;
                while (k >= gap && depth[order[k - gap]] < d) {
                    order[k] = order[k - gap];
                    k -= gap;
                }
                order[k] = it;
            }
        }
    }
}
