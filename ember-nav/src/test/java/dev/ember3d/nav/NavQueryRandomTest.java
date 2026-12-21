package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Random points (F3-096, criterion 4). */
class NavQueryRandomTest {

    private static final int DRAWS = 4000;

    private final NavFilter filter = new NavFilter();
    private final NavPoint point = new NavPoint();
    private final NavPoint centre = new NavPoint();

    /** A number made of the exact bits of 200 points on a mesh of its own. */
    private long fingerprint(long seed) {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(TestLevel.build(), 16f));
        RandomXS128 random = new RandomXS128(seed);
        long hash = 17;
        query.nearest(new Vector3(10f, 0f, 10f), filter, centre);
        for (int i = 0; i < 200; i++) {
            assertThat(i % 2 == 0 ? query.randomPoint(filter, random, point)
                    : query.randomPointAround(centre, 6f, filter, random, point)).isTrue();
            for (float v : new float[] {point.position.x, point.position.y, point.position.z}) {
                hash = hash * 31 + Float.floatToIntBits(v);
            }
        }
        return hash;
    }

    @Test
    void theSameSeedGivesTheSamePoints() {
        long first = fingerprint(42L);
        assertThat(fingerprint(42L)).isEqualTo(first);
        assertThat(fingerprint(43L)).isNotEqualTo(first);
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f})
    void everySquareMetreIsAsLikely(float tileSize) {
        NavInput in = NavMeshBuilderTest.plane(24f);
        TestLevel.box(in, 14f, 0f, 14f, 15f, 1.5f, 15f);   // cuts one side into many polygons
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, tileSize));
        RandomXS128 random = new RandomXS128(5);
        int[] quarters = new int[4];
        for (int i = 0; i < DRAWS; i++) {
            assertThat(query.randomPoint(filter, random, point)).isTrue();
            quarters[(point.position.x < 12f ? 0 : 1) + (point.position.z < 12f ? 0 : 2)]++;
        }
        for (int q = 0; q < 3; q++) {
            assertThat(quarters[q]).as("quarter %s", q).isCloseTo(DRAWS / 4, within(DRAWS / 25));
        }
    }

    @Test
    void onlyAllowedGroundIsDrawn() {
        NavInput in = NavMeshBuilderTest.plane(24f);
        in.markBox(new BoundingBox(new Vector3(1f, -1f, 1f), new Vector3(4f, 1f, 4f)), NavAreas.WATER);
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(in, 8f));
        filter.includeAreas = 1 << NavAreas.WATER;
        RandomXS128 random = new RandomXS128(5);
        for (int i = 0; i < 50; i++) {   // though only one tile of nine has any
            assertThat(query.randomPoint(filter, random, point)).isTrue();
            assertThat(point.position.x).isBetween(0.7f, 4.4f);
            assertThat(point.position.z).isBetween(0.7f, 4.4f);
        }
        filter.includeAreas = 1 << NavAreas.DOOR;
        assertThat(query.randomPoint(filter, random, point)).isFalse();
        assertThat(point.valid()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f})
    void pointsAroundStayInTheCircleAndFillIt(float tileSize) {
        NavQuery query = new NavQuery(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), tileSize));
        query.nearest(new Vector3(9f, 0f, 11f), filter, centre);
        RandomXS128 random = new RandomXS128(9);
        int left = 0;
        int near = 0;
        for (int i = 0; i < DRAWS; i++) {
            assertThat(query.randomPointAround(centre, 5f, filter, random, point)).isTrue();
            double distance = Math.hypot(point.position.x - 9f, point.position.z - 11f);
            assertThat(distance).isLessThan(5.01);
            left += point.position.x < 9f ? 1 : 0;
            near += distance < 2.5 ? 1 : 0;
        }
        assertThat(left).isCloseTo(DRAWS / 2, within(DRAWS / 20));
        assertThat(near).as("a quarter of the circle").isCloseTo(DRAWS / 4, within(DRAWS / 20));
    }
}
