package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The phone's budgets of F3-095, which a desktop must meet with ease: a 32 m tile of generated ground with boxes in
 * 50 ms, adding it in 0.5 ms, a level of 96 x 96 m read from bytes in 100 ms. Best of ten, printed into the report.
 */
class NavMeshBenchmarkTest {

    private static final int SAMPLES = 193;   // 96 m at 0.5 m
    private static final int ROUNDS = 10;

    static NavInput ground() {
        float[] heights = new float[SAMPLES * SAMPLES];
        for (int z = 0; z < SAMPLES; z++) {
            for (int x = 0; x < SAMPLES; x++) {
                heights[z * SAMPLES + x] = 2f * (float) (Math.sin(x * 0.07) * Math.cos(z * 0.05));
            }
        }
        NavInput in = new NavInput();
        in.addHeights(0f, 0f, 0.5f, SAMPLES, SAMPLES, heights, NavAreas.GROUND);
        for (int i = 0; i < 90; i++) {
            float x = 3f + (i * 37) % 90;
            float z = 3f + (i * 53) % 90;
            TestLevel.box(in, x, -3f, z, x + 1.5f, 4f, z + 1.5f);
        }
        return in;
    }

    @Test
    @Tag("timing")
    void tilesAndBytesFitTheirBudgets() {
        NavInput input = ground();
        NavMeshSettings settings = NavMeshBuilderTest.settings(32f);
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        NavMesh mesh = new NavMesh(settings, input.bounds(new BoundingBox()));
        NavTileData tile = new NavTileData();
        double build = Double.MAX_VALUE;
        double add = Double.MAX_VALUE;
        double read = Double.MAX_VALUE;
        for (int round = 0; round < ROUNDS; round++) {
            for (int z = 0; z < 3; z++) {
                for (int x = 0; x < 3; x++) {
                    long start = System.nanoTime();
                    builder.buildTile(input, x, z, tile);
                    long built = System.nanoTime();
                    mesh.addTile(tile);
                    long added = System.nanoTime();
                    if (x == 1 && z == 1) {   // the middle one, with neighbours on all sides
                        build = Math.min(build, (built - start) / 1e6);
                        add = Math.min(add, (added - built) / 1e6);
                    }
                }
            }
        }
        byte[] bytes = NavMeshBytes.write(mesh);
        for (int round = 0; round < ROUNDS; round++) {
            long start = System.nanoTime();
            NavMeshBytes.read(bytes, settings).dispose();
            read = Math.min(read, (System.nanoTime() - start) / 1e6);
        }
        System.out.printf("F3-095: tile %.2f ms, addTile %.3f ms, read %.2f ms (%d bytes, %d polygons)%n", build, add,
                read, bytes.length, mesh.polygonCount());
        assertThat(build).isLessThan(50);
        assertThat(add).isLessThan(0.5);
        assertThat(read).isLessThan(100);
    }

    /** What looking for links costs (F3-179): both in turn, so that a busy computer is busy for both. */
    @Test
    @Tag("timing")
    void linksTakeLittleLonger() {
        NavInput input = ground();
        NavMeshSettings settings = NavMeshBuilderTest.settings(32f);
        NavMeshBuilder plain = new NavMeshBuilder(settings);
        settings.links = new NavLinkRules();
        NavMeshBuilder linked = new NavMeshBuilder(settings);
        NavTileData tile = new NavTileData();
        double without = Double.MAX_VALUE;
        double with = Double.MAX_VALUE;
        for (int round = 0; round < 3 * ROUNDS; round++) {
            long start = System.nanoTime();
            plain.buildTile(input, 1, 1, tile);
            long between = System.nanoTime();
            linked.buildTile(input, 1, 1, tile);
            without = Math.min(without, (between - start) / 1e6);
            with = Math.min(with, (System.nanoTime() - between) / 1e6);
        }
        System.out.printf("F3-179: tile %.2f ms, with links %.2f ms%n", without, with);
        assertThat(with).isLessThan(without * 1.5);
    }
}
