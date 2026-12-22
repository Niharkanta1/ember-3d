package dev.ember3d.particles.internal;

import com.badlogic.gdx.utils.Array;
import java.util.Arrays;
import java.util.Objects;

/** The looks that quads are grouped by (F3-120): texture, blending and soft edge. They grow, never shrink. */
final class QuadLooks {

    private final Array<String> textures = new Array<>(true, 8);
    private boolean[] additive = new boolean[8];
    private float[] soft = new float[8];
    int[] count = new int[8];
    int[] start = new int[8];

    int size() {
        return textures.size;
    }

    String texture(int g) {
        return textures.get(g);
    }

    boolean additive(int g) {
        return additive[g];
    }

    float soft(int g) {
        return soft[g];
    }

    void reset() {
        Arrays.fill(count, 0);
    }

    /** The number of a look, new or known. */
    int of(String texture, boolean additive, float soft) {
        for (int g = 0; g < textures.size; g++) {
            if (this.additive[g] == additive && this.soft[g] == soft && Objects.equals(textures.get(g), texture)) {
                return g;
            }
        }
        int g = textures.size;
        textures.add(texture);
        if (g >= this.soft.length) {
            this.additive = Arrays.copyOf(this.additive, g * 2);
            this.soft = Arrays.copyOf(this.soft, g * 2);
            count = Arrays.copyOf(count, g * 2);
            start = Arrays.copyOf(start, g * 2);
        }
        this.additive[g] = additive;
        this.soft[g] = soft;
        return g;
    }
}
