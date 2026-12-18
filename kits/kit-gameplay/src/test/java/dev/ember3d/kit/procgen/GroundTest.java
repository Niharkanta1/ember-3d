package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.RoomGrid;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Height queries over the loaded ground (F3-078). */
class GroundTest {

    final World world = new World(false);
    final Ground ground = new Ground();
    final GroundRule rule = new GroundRule(42L, TestGround.themes());
    final GroundBuilder builder = new GroundBuilder(new MeshAssets(), rule, ground, GroundCollision.NONE, null);
    final SectorLayout layout = TestGround.generator().generate(42L, 0, 0);

    AreaGround build(int room) {
        SectorLayout.Room r = layout.room(room);
        builder.buildRoom(world, layout, r, RoomGrid.placement(layout.worldCellX(r), layout.worldCellZ(r), r.turns(),
                32f, new Matrix4()), new IntArray());
        return ground.areaAt(layout.worldCellX(r) * 32f, layout.worldCellZ(r) * 32f);
    }

    int largest() {
        int best = 0;
        for (int r = 0; r < layout.roomCount(); r++) {
            RoomModuleSize s = new RoomModuleSize(layout.room(r).module().width(), layout.room(r).module().depth());
            RoomModuleSize b = new RoomModuleSize(layout.room(best).module().width(),
                    layout.room(best).module().depth());
            if (s.cells() > b.cells()) {
                best = r;
            }
        }
        return best;
    }

    record RoomModuleSize(int w, int d) {
        int cells() {
            return w * d;
        }
    }

    @Test
    void atSamplesTheHeightIsTheRulesAndBetweenItFollowsTheTriangles() {
        AreaGround a = build(0);
        AreaPlan p = a.plan();
        for (int z = 0; z < a.samplesZ(); z += 3) {
            for (int x = 0; x < a.samplesX(); x += 3) {
                float wx = a.minX() + x * 0.5f;
                float wz = a.minZ() + z * 0.5f;
                assertThat(ground.heightAt(wx, wz)).isCloseTo(rule.heightMm(p, p.minSampleX() + x,
                        p.minSampleZ() + z) / 1000f, within(1e-3f));
            }
        }
        // a quarter of the way along the diagonal's lower triangle
        float h00 = a.height(10, 10);
        float h10 = a.height(11, 10);
        float h11 = a.height(11, 11);
        float expected = h00 + (h10 - h00) * 0.5f + (h11 - h10) * 0.25f;
        assertThat(ground.heightAt(a.minX() + 5.25f, a.minZ() + 5.125f)).isCloseTo(expected, within(1e-4f));
    }

    @Test
    void everyCellOfAnAreaFindsItAndNothingElseIsLoaded() {
        int big = largest();
        AreaGround a = build(big);
        SectorLayout.Room r = layout.room(big);
        int cells = r.module().width() * r.module().depth();
        int found = 0;
        for (int z = -1; z <= 3; z++) {
            for (int x = -1; x <= 3; x++) {
                int cx = layout.worldCellX(r) + RoomGrid.turnX(Math.max(0, x), Math.max(0, z), r.turns());
                int cz = layout.worldCellZ(r) + RoomGrid.turnZ(Math.max(0, x), Math.max(0, z), r.turns());
                found += ground.areaAt(cx * 32f + 3f, cz * 32f - 5f) == a ? 1 : 0;
            }
        }
        assertThat(cells).isGreaterThan(1);
        assertThat(found).isGreaterThanOrEqualTo(cells);
        assertThat(ground.heightAt(-5_000f, 0f)).isNaN();
        assertThat(ground.areaAt(-5_000f, 0f)).isNull();
        assertThat(ground.normalAt(-5_000f, 0f, new Vector3())).isEqualTo(new Vector3(0, 1, 0));
    }

    @Test
    void theNormalIsTheTrianglesAndPadsAreLevel() {
        AreaGround a = build(0);
        AreaPlan.Gate g = a.plan().gates().get(0);
        float gx = g.xMm() / 1000f - RoomGrid.stepX(g.side()) * 1f;
        float gz = g.zMm() / 1000f - RoomGrid.stepZ(g.side()) * 1f;
        Vector3 flat = ground.normalAt(gx + 0.1f, gz + 0.2f, new Vector3());
        assertThat(flat.y).isEqualTo(1f);
        assertThat(Math.abs(flat.x) + Math.abs(flat.z)).isZero();
        assertThat(ground.heightAt(gx + 0.3f, gz - 0.2f)).isEqualTo(g.heightMm() / 1000f);

        Random random = new Random(3);
        for (int i = 0; i < 200; i++) {
            float x = a.minX() + 1f + random.nextFloat() * 30f;
            float z = a.minZ() + 1f + random.nextFloat() * 30f;
            Vector3 n = ground.normalAt(x, z, new Vector3());
            float e = 0.01f;
            float slopeX = (ground.heightAt(x + e, z) - ground.heightAt(x - e, z)) / (2 * e);
            float slopeZ = (ground.heightAt(x, z + e) - ground.heightAt(x, z - e)) / (2 * e);
            if (Math.abs(slopeX + n.x / n.y) < 0.05f && Math.abs(slopeZ + n.z / n.y) < 0.05f) {
                continue;   // the same plane
            }
            // the point lies on a triangle edge: both sides' slopes differ, the normal is one of them
            float fx = (x - a.minX()) / 0.5f;
            float fz = (z - a.minZ()) / 0.5f;
            float u = fx - (float) Math.floor(fx);
            float v = fz - (float) Math.floor(fz);
            assertThat(Math.min(Math.min(u, 1 - u), Math.min(Math.min(v, 1 - v), Math.abs(u - v)))).isLessThan(0.05f);
        }
        assertThat(n(ground.normalAt(a.minX() + 7.3f, a.minZ() + 9.1f, new Vector3()))).isCloseTo(1f, within(1e-5f));
    }

    static float n(Vector3 v) {
        return v.len();
    }

    @Test
    void underWaterIsBelowTheThemesWaterLevel() {
        AreaGround a = build(0);
        float water = a.plan().theme().waterLevel();
        int below = 0;
        for (int z = 0; z < a.samplesZ(); z++) {
            for (int x = 0; x < a.samplesX(); x++) {
                boolean under = ground.isUnderWater(a.minX() + x * 0.5f, a.minZ() + z * 0.5f);
                assertThat(under).isEqualTo(a.height(x, z) < water);
                assertThat(a.underWater(x, z)).isEqualTo(under);
                below += under ? 1 : 0;
            }
        }
        assertThat(ground.isUnderWater(-5_000f, 0f)).isFalse();
        assertThat(below).isGreaterThanOrEqualTo(0);
    }

    @Test
    void slopesAndPathsOfTheBuiltArea() {
        AreaGround a = build(0);
        AreaPlan.Gate g = a.plan().gates().get(0);
        int sx = g.xMm() / 500 - a.plan().minSampleX() - RoomGrid.stepX(g.side()) * 2;
        int sz = g.zMm() / 500 - a.plan().minSampleZ() - RoomGrid.stepZ(g.side()) * 2;
        assertThat(a.onPath(sx, sz)).isTrue();
        assertThat(a.slopeDegrees(sx, sz)).isZero();
        assertThat(a.heightMm(sx, sz)).isEqualTo(g.heightMm());
        float[] block = new float[9];
        a.copyHeights(sx - 1, sz - 1, 3, block);
        assertThat(block[4]).isEqualTo(a.height(sx, sz));
        // somewhere on a rim: steep
        float steepest = 0;
        for (int z = 2; z < 8; z++) {
            steepest = Math.max(steepest, a.slopeDegrees(10, z));
        }
        assertThat(steepest).isGreaterThan(45f);
    }
}
