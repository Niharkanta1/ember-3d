package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Averaged outline normals (F3-015), on plain vertex arrays. */
class OutlineNormalsTest {

    /** A unit cube as 24 vertices (4 per face, flat face normals): position xyz, normal xyz, uv. */
    static float[] cube() {
        float[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float[] v = new float[24 * 8];
        int i = 0;
        for (float[] n : faces) {
            // the four corners of the face: the coordinate along n is fixed, the other two take +-0.5
            int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
            int a = (axis + 1) % 3;
            int b = (axis + 2) % 3;
            for (int corner = 0; corner < 4; corner++) {
                float[] p = new float[3];
                p[axis] = 0.5f * (n[0] + n[1] + n[2]);
                p[a] = (corner & 1) == 0 ? -0.5f : 0.5f;
                p[b] = (corner & 2) == 0 ? -0.5f : 0.5f;
                int o = i * 8;
                v[o] = p[0];
                v[o + 1] = p[1];
                v[o + 2] = p[2];
                v[o + 3] = n[0];
                v[o + 4] = n[1];
                v[o + 5] = n[2];
                i++;
            }
        }
        return v;
    }

    @Test
    void aHardEdgedCubeGetsOneDiagonalNormalPerCorner() {
        float[] v = cube();
        OutlineNormals.average(v, 24, 8, 0, 3);

        Set<String> directions = new HashSet<>();
        for (int i = 0; i < 24; i++) {
            int o = i * 8;
            Vector3 n = new Vector3(v[o + 3], v[o + 4], v[o + 5]);
            assertThat(n.len()).isCloseTo(1f, within(1e-5f));
            float d = (float) (1 / Math.sqrt(3));
            assertThat(n.x).as("points away from the centre, like the corner").isCloseTo(Math.signum(v[o]) * d,
                    within(1e-5f));
            assertThat(n.y).isCloseTo(Math.signum(v[o + 1]) * d, within(1e-5f));
            assertThat(n.z).isCloseTo(Math.signum(v[o + 2]) * d, within(1e-5f));
            directions.add(Math.round(n.x * 10) + "," + Math.round(n.y * 10) + "," + Math.round(n.z * 10));
        }
        assertThat(directions).hasSize(8);
    }

    @Test
    void positionsWithinATenthOfAMillimetreMergeAndOthersDoNot() {
        float[] v = {
            0f, 0f, 0f, 1f, 0f, 0f,
            0.00004f, 0f, 0f, 0f, 1f, 0f,   // within 0.1 mm: merged
            0.01f, 0f, 0f, 0f, 0f, 1f,      // 1 cm away: its own
        };
        OutlineNormals.average(v, 3, 6, 0, 3);

        float d = (float) (1 / Math.sqrt(2));
        assertThat(new float[] {v[3], v[4], v[5]}).containsExactly(new float[] {d, d, 0f}, within(1e-5f));
        assertThat(new float[] {v[9], v[10], v[11]}).containsExactly(new float[] {d, d, 0f}, within(1e-5f));
        assertThat(new float[] {v[15], v[16], v[17]}).containsExactly(0f, 0f, 1f);
    }

    @Test
    void oppositeNormalsAtOnePointKeepTheirOwnAndNoVerticesIsFine() {
        float[] v = {0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, -1f, 0f, 0f};
        OutlineNormals.average(v, 2, 6, 0, 3);
        assertThat(v[3]).isEqualTo(1f);
        assertThat(v[9]).isEqualTo(-1f);
        OutlineNormals.average(new float[0], 0, 6, 0, 3);
    }
}
