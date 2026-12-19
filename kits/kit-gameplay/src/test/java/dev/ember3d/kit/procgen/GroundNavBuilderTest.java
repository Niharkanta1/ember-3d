package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.navgrid.LinkKind;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavPath;
import dev.ember3d.navgrid.PathFinder;
import org.junit.jupiter.api.Test;

/** The walking grid of generated ground (F3-086). */
class GroundNavBuilderTest {

    private static final long SEED = 42L;

    private final GroundRule rule = new GroundRule(SEED, TestGround.themes());
    private final Ground ground = new Ground();
    private final NavAgent walker = new NavAgent();
    private final SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);

    GroundNavBuilderTest() {
        walker.jumpHeight = 0f;
    }

    private static float gateX(AreaGround a, AreaPlan.Gate g) {
        return a.minX() + AreaChecks.gateSample(a, g) % a.samplesX() * 0.5f;
    }

    private static float gateZ(AreaGround a, AreaPlan.Gate g) {
        return a.minZ() + AreaChecks.gateSample(a, g) / a.samplesX() * 0.5f;
    }

    @Test
    void cellsHaveTheGroundsHeightsAndCliffsAndDeepWaterAreBlocked() {
        int cliffs = 0;
        int water = 0;
        for (int room = 0; room < layout.roomCount(); room++) {
            AreaGround a = TestScatter.area(rule, layout, room);
            NavGrid grid = new NavGrid(a.samplesX(), a.samplesZ(), 0.5f, a.minX() - 0.25f, a.minZ() - 0.25f);
            new GroundNavBuilder(walker).build(a, grid);
            float deep = a.plan().theme().waterLevel() - AreaChecks.MAX_WADE;
            for (int z = 1; z < a.samplesZ() - 2; z++) {
                for (int x = 1; x < a.samplesX() - 2; x++) {
                    float h = a.height(x, z);
                    if (h < deep) {
                        water++;
                        assertThat(grid.isWalkable(x, z)).isFalse();
                        continue;
                    }
                    assertThat(grid.height(x, z)).isEqualTo(h);
                    float in = h - a.height(x - 1, z);
                    float out = a.height(x + 1, z) - h;
                    if (a.height(x - 1, z) >= deep && a.height(x + 1, z) >= deep && in > 0.51f && out > 0.51f) {
                        cliffs++;
                        assertThat(grid.isWalkable(x, z)).as("a cliff at %d, %d", x, z).isFalse();
                    }
                }
            }
        }
        assertThat(cliffs).isPositive();
        assertThat(water).isPositive();
    }

    @Test
    void everyGateIsReachedOnFootBetweenTheProps() {
        Scatterer scatterer = new Scatterer(TestScatter.FOOTPRINTS);
        AreaChecks checks = new AreaChecks();
        CheckReport report = new CheckReport();
        Array<Scattered> props = new Array<>();
        NavPath path = new NavPath();
        int ways = 0;
        for (long seed = 1; seed <= 12; seed++) {
            SectorLayout sector = TestGround.generator().generate(seed, 0, 0);
            GroundRule r = new GroundRule(seed, TestGround.themes());
            for (int room = 0; room < sector.roomCount(); room++) {
                AreaGround a = TestScatter.area(r, sector, room);
                TestScatter.scatter(scatterer, checks, report, seed, a, TestScatter.forest(), props);
                NavGrid grid = new NavGrid(a.samplesX(), a.samplesZ(), 0.5f, a.minX() - 0.25f, a.minZ() - 0.25f);
                new GroundNavBuilder(walker).build(a, grid);
                for (Scattered p : props) {
                    if (p.layer() == ScatterEntry.Layer.PROP) {
                        grid.addObstacle(p.x(), p.z(), p.radius() + walker.radius);
                    }
                }
                PathFinder finder = new PathFinder(grid);
                for (AreaPlan.Gate from : a.plan().gates()) {
                    for (AreaPlan.Gate to : a.plan().gates()) {
                        assertThat(finder.find(walker, gateX(a, from), gateZ(a, from), gateX(a, to), gateZ(a, to),
                                path)).as("%s of seed %d, gate %s to %s", a.plan().name(), seed, from, to).isTrue();
                        ways++;
                    }
                }
            }
        }
        assertThat(ways).isGreaterThan(500);
    }

    /** Loads every area of the sector. */
    private void load() {
        for (int room = 0; room < layout.roomCount(); room++) {
            ground.add(TestScatter.area(rule, layout, room));
        }
    }

    private float middleX(int room) {
        return layout.worldCellX(layout.room(room)) * 32f;
    }

    private float middleZ(int room) {
        return layout.worldCellZ(layout.room(room)) * 32f;
    }

    @Test
    void neighboursAreJoinedAtTheirGates() {
        load();
        GroundNav nav = new GroundNav(ground, walker, 7);
        int camp = layout.safeRoom();
        nav.updateAll(middleX(camp), middleZ(camp));
        PathFinder finder = new PathFinder(nav.grid());
        NavPath path = new NavPath();
        int reached = 0;
        for (int room = 0; room < layout.roomCount(); room++) {
            AreaGround a = ground.areaAt(middleX(room), middleZ(room));
            AreaPlan.Gate g = a.plan().gates().get(0);
            int cx = nav.grid().cellX(gateX(a, g));
            int cz = nav.grid().cellZ(gateZ(a, g));
            if (nav.grid().inside(cx, cz) && finder.find(walker, middleX(camp), middleZ(camp), gateX(a, g), gateZ(a, g),
                    path)) {
                reached++;
                for (int i = 0; i < path.size(); i++) {
                    assertThat(path.y(i)).isEqualTo(nav.grid().height(nav.grid().cellX(path.x(i)),
                            nav.grid().cellZ(path.z(i))));
                }
            }
        }
        assertThat(reached).as("areas reached from the camp").isGreaterThan(5);
    }

    @Test
    void theGridFollowsThePlayerAndEndsUpAsIfItHadAlwaysBeenThere() {
        load();
        GroundNav moving = new GroundNav(ground, walker, 3);
        float x = middleX(layout.safeRoom());
        float z = middleZ(layout.safeRoom());
        moving.updateAll(x, z);
        assertThat(moving.update(x, z)).isFalse();
        float originX = moving.grid().originX();
        assertThat(moving.update(x + 19f, z)).as("not yet over the edge").isFalse();
        assertThat(moving.update(x + 21f, z)).isTrue();
        assertThat(moving.grid().originX()).isEqualTo(originX + 32f);
        moving.updateAll(x + 21f, z);
        moving.updateAll(x + 21f, z + 30f);

        GroundNav fresh = new GroundNav(ground, walker, 3);
        fresh.updateAll(x + 21f, z + 30f);
        assertThat(moving.grid().originZ()).isEqualTo(fresh.grid().originZ());
        int open = 0;
        for (int cz = 0; cz < 192; cz++) {
            for (int cx = 0; cx < 192; cx++) {
                assertThat(moving.grid().height(cx, cz)).isEqualTo(Float.valueOf(fresh.grid().height(cx, cz)));
                assertThat(moving.grid().isWalkable(cx, cz)).as("cell %d, %d", cx, cz)
                        .isEqualTo(fresh.grid().isWalkable(cx, cz));
                open += fresh.grid().isWalkable(cx, cz) ? 1 : 0;
            }
        }
        assertThat(open).isGreaterThan(5000);
    }

    @Test
    void anAreaThatUnloadsIsNoLongerWalked() {
        load();
        GroundNav nav = new GroundNav(ground, walker, 3);
        float x = middleX(layout.safeRoom());
        float z = middleZ(layout.safeRoom());
        nav.updateAll(x, z);
        NavGrid g = nav.grid();
        assertThat(g.link(g.cellX(x), g.cellZ(z), 0, walker)).isEqualTo(LinkKind.WALK);
        ground.remove(ground.areaAt(x, z));
        nav.updateAll(x, z);
        assertThat(g.isWalkable(g.cellX(x), g.cellZ(z))).isFalse();
        assertThat(g.height(g.cellX(x), g.cellZ(z))).isNaN();
        assertThatThrownBy(() -> new GroundNav(ground, walker, 2)).hasMessageContaining("1, 3, 5 or 7");
    }
}
