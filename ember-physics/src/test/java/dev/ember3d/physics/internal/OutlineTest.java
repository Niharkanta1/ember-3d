package dev.ember3d.physics.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** The lines drawn for hulls and meshes (F3-062). */
class OutlineTest {

    /** A square of {@code cells} by {@code cells} metres, flat or folded along its middle line. */
    private static ShapeData sheet(int cells, float fold) {
        ShapeData data = new ShapeData(ShapeData.Kind.MESH);
        int row = cells + 1;
        data.points = new float[row * row * 3];
        data.indices = new int[cells * cells * 6];
        int p = 0;
        int n = 0;
        for (int i = 0; i < row; i++) {
            for (int j = 0; j < row; j++) {
                data.points[p++] = i;
                data.points[p++] = Math.abs(i - cells / 2) * fold;
                data.points[p++] = j;
                if (i < cells && j < cells) {
                    int a = i * row + j;
                    for (int index : new int[] {a, a + 1, a + row + 1, a, a + row + 1, a + row}) {
                        data.indices[n++] = index;
                    }
                }
            }
        }
        return data;
    }

    private static float length(float[] lines) {
        float sum = 0f;
        for (int i = 0; i < lines.length; i += 6) {
            sum += Math.hypot(Math.hypot(lines[i] - lines[i + 3], lines[i + 1] - lines[i + 4]),
                    lines[i + 2] - lines[i + 5]);
        }
        return sum;
    }

    @Test
    void aFlatMeshShowsItsBorderAndAFoldedOneItsFoldToo() {
        assertThat(new Outline().of(sheet(10, 0f)).length / 6).isEqualTo(40);
        assertThat(new Outline().of(sheet(10, 1f)).length / 6).isEqualTo(50);
        assertThat(new Outline().of(sheet(10, 0.1f)).length / 6).as("11 degrees are no edge").isEqualTo(40);
    }

    @Test
    void aHullShowsTheEdgesOfItsFaces() {
        ShapeData box = new ShapeData(ShapeData.Kind.HULL);
        box.points = new float[9 * 3];   // the ninth is in the middle
        for (int i = 0; i < 8; i++) {
            box.points[3 * i] = i & 1;
            box.points[3 * i + 1] = (i >> 1 & 1) * 2f;
            box.points[3 * i + 2] = (i >> 2 & 1) * 3f;
        }
        box.points[24] = 0.5f;
        box.points[25] = 1f;
        box.points[26] = 1.5f;
        box.offsetX = 10f;

        float[] lines = new Outline().of(box);

        assertThat(lines.length / 6).isEqualTo(12);
        assertThat(length(lines)).isCloseTo(4f * (1f + 2f + 3f), within(0.01f));
        for (int i = 0; i < lines.length; i += 3) {
            assertThat(Math.min(Math.abs(lines[i] - 10f), Math.abs(lines[i] - 11f))).as("moved by the offset")
                    .isLessThan(0.001f);
            assertThat(lines[i + 1]).isBetween(-0.001f, 2.001f);
        }
    }

    @Test
    void tooManyLinesLeaveTheLongestOnes() {
        ShapeData data = sheet(4, 0f);
        data.points[0] = -50f;

        float[] lines = Outline.edges(data.points, data.indices, 15f, 2);

        assertThat(lines.length / 6).isEqualTo(2);
        assertThat(length(lines)).isGreaterThan(100f);
    }

    @Test
    void pointsWithoutAHullSayWhy() {
        Outline outline = new Outline();
        ShapeData data = new ShapeData(ShapeData.Kind.HULL);
        data.points = new float[12];

        assertThat(outline.of(data)).isNull();
        assertThat(outline.error).isNotBlank();
    }
}
