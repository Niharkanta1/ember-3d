package dev.ember3d.terrain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.MeshData;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Where the water of a terrain stands, and what is drawn and told of it (F3-115). */
class LakeFillTest {

    private GdxAssets assets;
    private final World world = new World(true);
    private final ComponentRegistry registry = new ComponentRegistry();
    private boolean[] told;
    private final Vector3 toldSize = new Vector3();

    @BeforeEach
    void open() {
        HeadlessGdx.install();
        assets = new GdxAssets(AssetManifest.parse("{ \"version\": 1, \"assets\": [] }", "test"),
                path -> Gdx.files.internal(path));
        registry.registerLevelWord(new LevelWord() {
            @Override
            public String key() {
                return "body";
            }

            @Override
            public List<String> values() {
                return List.of("box");
            }

            @Override
            public String apply(World world, int entity, MeshRef mesh, String value) {
                return null;
            }

            @Override
            public void applyWater(World world, int entity, Vector3 half, boolean[] cells, int across, float deep) {
                told = cells;
                toldSize.set(half);
            }
        });
    }

    @AfterEach
    void close() {
        assets.dispose();
        HeadlessGdx.clear();
    }

    /** Two round hollows of 15 m and 6 m depth at x = -30 and x = 30, with ground of 0 m between and 5 m round them. */
    static TerrainData hollows() {
        TerrainData d = new TerrainData(128, 128, 1f, -40f, 40f);
        for (int z = 0; z <= 128; z++) {
            for (int x = 0; x <= 128; x++) {
                double a = Math.hypot(x - 34, z - 64);
                double b = Math.hypot(x - 94, z - 64);
                double h = Math.abs(z - 64) < 6 && x > 34 && x < 94 ? 0 : 5;
                h = Math.min(h, a < 25 ? -15 + a * 0.6 : 5);
                h = Math.min(h, b < 25 ? -6 + b * 0.24 : 5);
                d.setHeight(x, z, (float) h);
            }
        }
        return d;
    }

    private Terrain land(TerrainData data, String waters) {
        List<String> problems = new ArrayList<>();
        Terrain out = Terrain.read(assets, "terrain.x", new JsonReader().parse("{ \"version\": 1, \"data\": \"x\", "
                + "\"waters\": [ " + waters + " ] }"), data, null, new Vector3(0f, 10f, 0f), problems);
        assertThat(problems).isEmpty();
        return out;
    }

    @Test
    void aLakeStandsInItsHollowUntilItRunsOver() {
        Terrain t = land(hollows(), "{ \"height\": -1, \"from\": [-30, 0] }");
        assertThat(t.waterAt(-30f, 0f)).isEqualTo(9f);
        assertThat(t.waterAt(-5f, 0f)).as("the shore is dry").isNaN();
        assertThat(t.waterAt(30f, 0f)).as("the other hollow is lower, but not reached").isNaN();
        assertThat(t.waterAt(500f, 0f)).isNaN();
        assertThat(t.waterProblem(0)).isNull();

        t = land(hollows(), "{ \"height\": 1, \"from\": [-30, 0] }");
        assertThat(t.waterAt(30f, 0f)).as("over the ground between").isEqualTo(11f);
        assertThat(t.waterAt(0f, 20f)).isNaN();

        assertThat(land(hollows(), "{ \"height\": -1, \"from\": [0, 40] }").waterProblem(0)).contains("higher");
        assertThat(land(hollows(), "{ \"height\": 6, \"from\": [-30, 0] }").waterProblem(0)).contains("no shore");
        assertThat(land(hollows(), "{ \"height\": -1, \"shape\": [[20, -30], [60, -30], [60, 30], [20, 30]] }")
                .waterAt(30f, 0f)).isEqualTo(9f);
    }

    @Test
    void theSurfaceCoversEveryWetPlaceOnce() {
        for (TerrainData data : List.of(hollows(), TerrainTest.hills())) {
            TerrainStyle.Water says = new TerrainStyle.Water();
            says.height = 1f;
            says.fromX = -30f;
            TerrainLake lake = new TerrainLake(data, says);
            int cells = 0;
            for (boolean cell : lake.cells) {
                cells += cell ? 1 : 0;
            }
            assertThat(cells).isPositive();
            double area = 0;
            for (MeshData m : lake.surface(1f, 0f)) {
                m.check("lake");
                for (int i = 0; i < m.indexCount; i += 3) {
                    int a = m.indices[i] & 0xffff;
                    int b = m.indices[i + 1] & 0xffff;
                    int c = m.indices[i + 2] & 0xffff;
                    double one = up(m.positions, a, b, c);
                    assertThat(one).as("faces up").isPositive();
                    area += one;
                }
                assertThat(m.indexCount / 3).as("strips, not cells").isLessThan(cells);
            }
            assertThat(area).isCloseTo(cells, within(0.01));
        }
    }

    private static double up(float[] p, int a, int b, int c) {
        double ux = p[b * 3] - p[a * 3];
        double uz = p[b * 3 + 2] - p[a * 3 + 2];
        double vx = p[c * 3] - p[a * 3];
        double vz = p[c * 3 + 2] - p[a * 3 + 2];
        return (uz * vx - ux * vz) / 2;
    }

    @Test
    void aGameGetsItsSurfaceAndItsWaterAndTheyFollowTheGround() {
        TerrainData data = hollows();
        Terrain t = land(data, "{ \"height\": -1, \"from\": [-30, 0] }");
        t.place(world, registry, null);
        t.update(Long.MAX_VALUE);
        assertThat(t.waiting()).isZero();
        assertThat(world.family(Model.class).entities().size).isEqualTo(4 + 1);
        int wet = count(told);
        assertThat(toldSize.y * 2f).as("reaches below the ground").isGreaterThan(14f);
        int before = t.version(-60f, -60f, 60f, 60f);

        for (int z = 40; z < 90; z++) {   // half the hollow is filled up
            for (int x = 36; x < 64; x++) {
                data.setHeight(x, z, 5f);
            }
        }
        t.changed(36, 40, 63, 89, true);
        assertThat(t.waterAt(-20f, 0f)).isNaN();
        t.update(Long.MAX_VALUE);
        assertThat(count(told)).isLessThan(wet * 2 / 3);
        assertThat(world.family(Model.class).entities().size).isEqualTo(4 + 1);
        assertThat(t.version(-60f, -60f, 60f, 60f)).isNotEqualTo(before);

        assertThat(t.settings(new JsonReader().parse("{ \"version\": 1, \"data\": \"x\" }"), new ArrayList<>()))
                .isTrue();
        t.update(Long.MAX_VALUE);
        assertThat(world.family(Model.class).entities().size).isEqualTo(4);
        t.release();
        assertThat(world.family(Model.class).entities().size).isZero();
    }

    private static int count(boolean[] cells) {
        int out = 0;
        for (boolean cell : cells) {
            out += cell ? 1 : 0;
        }
        return out;
    }

    @Test
    @Tag("timing")
    void aLakeOfALargeTerrainIsFoundAtOnce() {
        TerrainData data = new TerrainData(512, 512, 1f, -10f, 10f);
        for (int i = 0; i < 513 * 513; i++) {
            data.setHeight(i % 513, i / 513, Math.hypot(i % 513 - 256, i / 513 - 256) < 100 ? -5f : 5f);
        }
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long start = System.nanoTime();
            Terrain t = land(data, "{ \"height\": 0, \"from\": [0, 0] }");
            assertThat(t.waterAt(0f, 0f)).isEqualTo(10f);
            best = Math.min(best, System.nanoTime() - start);
        }
        assertThat(best / 1e6).as("ms for a lake of 200 m").isLessThan(200.0);
    }

    @Test
    void whatAWaterMustSay() {
        List<String> problems = new ArrayList<>();
        TerrainStyle.read(assets, "terrain.x", new JsonReader().parse("{ \"version\": 1, \"data\": \"x\", \"waters\": "
                + "[ { \"height\": 1 }, { \"from\": [0, 0], \"material\": \"material.none\", \"waves\": 3 },"
                + " { \"shape\": [[0, 0], [1, 1], 5] } ] }"), problems);
        assertThat(problems).anyMatch(p -> p.contains("water 1: it needs \"from\""))
                .anyMatch(p -> p.contains("no material")).anyMatch(p -> p.contains("\"waves\""))
                .anyMatch(p -> p.contains("list of places"));
    }
}
