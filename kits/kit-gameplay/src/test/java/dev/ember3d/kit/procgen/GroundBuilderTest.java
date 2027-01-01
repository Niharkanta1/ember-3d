package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.MeshData;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Building generated ground over several frames (F3-078), with a counting collision and assets without GL. */
class GroundBuilderTest {

    static final long SEED = 42L;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final MeshAssets assets = new MeshAssets();
    final Ground ground = new Ground();
    final GroundRule rule = new GroundRule(SEED, TestGround.themes());
    final List<String> steps = new ArrayList<>();
    final List<String> loaded = new ArrayList<>();
    final long[] clock = {0};
    int collisions;
    final GroundCollision collision = (w, area, piece, out) -> {
        int e = w.create();
        out.add(e);
        collisions++;
    };
    GroundBuilder builder;
    WorldStreamer streamer;

    @BeforeEach
    void setUp() {
        builder = new GroundBuilder(assets, rule, ground, collision, "material.ground");
        builder.setStepListener((name, nanos) -> steps.add(name));
        builder.setStepBudget(10_000f);   // whole strips, so the step count is fixed
        events.on(RoomLoaded.class, e -> loaded.add(e.layout().roomKey(e.room())));
        // every reading of the clock is 10 ms later: one step a frame
        streamer = new WorldStreamer(world, events, TestGround.generator(), SEED, builder,
                StreamSettings.defaults(GroundRule.CELL_SIZE), () -> clock[0] += 10_000_000L);
    }

    @Test
    void anAreaIsBuiltInNineStepsOneAFrameAndLoadedInTheFrameAfterTheLast() {
        int frames = 0;
        while (loaded.isEmpty()) {
            streamer.update(0f, 0f);
            frames++;
        }

        assertThat(frames).as("nine steps, then the doors and the message").isEqualTo(10);
        assertThat(steps).containsExactly("heights", "heights", "heights", "heights", "mesh", "mesh", "upload",
                "collision", "entity");
        assertThat(collisions).isEqualTo(1);
        assertThat(ground.areaCount()).isEqualTo(1);
        assertThat(assets.log).containsExactly("create ground.area-0");
    }

    @Test
    void piecesOfTheCollisionShareAStepWhileThereIsTimeAndTheLastHasItsOwn() {
        assertThat(collisionSteps(10_000f)).as("time enough").isEqualTo(2);
        assertThat(collisionSteps(0.000_001f)).as("no time to share").isEqualTo(5);
    }

    /** How many steps the collision of the first area takes when it is made in five pieces. */
    private int collisionSteps(float budget) {
        List<Integer> made = new ArrayList<>();
        GroundBuilder own = new GroundBuilder(new MeshAssets(), rule, new Ground(), new GroundCollision() {
            @Override
            public int pieces(AreaGround area) {
                return 5;
            }

            @Override
            public void create(World w, AreaGround area, int piece, IntArray out) {
                made.add(piece);
            }
        }, "material.ground");
        List<String> names = new ArrayList<>();
        own.setStepBudget(budget);
        own.setStepListener((name, nanos) -> names.add(name));
        WorldStreamer stream = new WorldStreamer(new World(false), events, TestGround.generator(), SEED, own,
                StreamSettings.defaults(GroundRule.CELL_SIZE), () -> clock[0] += 10_000_000L);
        while (!names.contains("entity")) {
            stream.update(0f, 0f);
        }
        assertThat(made).containsExactly(0, 1, 2, 3, 4);
        return (int) names.stream().filter("collision"::equals).count();
    }

    @Test
    void aTightBudgetMakesMoreShorterStepsOfTheSameGround() {
        builder.setStepBudget(0.000_001f);   // one row a step
        RoomLoaded[] made = new RoomLoaded[1];
        events.on(RoomLoaded.class, e -> made[0] = e);
        while (loaded.isEmpty()) {
            streamer.update(0f, 0f);
        }

        assertThat(steps.stream().filter("heights"::equals).count()).isEqualTo(GroundRule.SAMPLES_PER_CELL + 1);
        assertThat(steps.stream().filter("mesh"::equals).count()).isEqualTo(GroundRule.SAMPLES_PER_CELL + 1);
        SectorLayout.Room r = made[0].layout().room(made[0].room());
        AreaGround area = ground.areaAt(made[0].layout().worldCellX(r) * 32f, made[0].layout().worldCellZ(r) * 32f);
        for (int z = 0; z < area.samplesZ(); z += 7) {
            for (int x = 0; x < area.samplesX(); x += 5) {
                assertThat(area.heightMm(x, z)).isEqualTo(rule.heightMm(area.plan(), area.plan().minSampleX() + x,
                        area.plan().minSampleZ() + z));
            }
        }
        assertThatThrownBy(() -> builder.setStepBudget(0f)).hasMessageContaining("above 0 ms (was 0.0)");
    }

    /** Builds room {@code room} of sector (0, 0) in one go into {@code out}. */
    AreaGround build(int room, IntArray out) {
        SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);
        SectorLayout.Room r = layout.room(room);
        Matrix4 placement = RoomGrid.placement(layout.worldCellX(r), layout.worldCellZ(r), r.turns(),
                GroundRule.CELL_SIZE, new Matrix4());
        builder.buildRoom(world, layout, r, placement, out);
        return ground.areaAt(layout.worldCellX(r) * 32f, layout.worldCellZ(r) * 32f);
    }

    @Test
    void theMeshFollowsTheHeightsWithASkirtBelowTheEdgesAndTheEntityStandsAtTheCorner() {
        IntArray out = new IntArray();
        AreaGround area = build(0, out);
        MeshData mesh = assets.models.get("ground.area-0");
        int w = area.samplesX();
        int d = area.samplesZ();

        assertThat(mesh.vertexCount).isEqualTo(w * d + 2 * (w + d));
        assertThat(mesh.indexCount).isEqualTo((w - 1) * (d - 1) * 6 + (2 * (w - 1) + 2 * (d - 1)) * 12);
        for (int z = 0; z < d; z += 7) {
            for (int x = 0; x < w; x += 5) {
                int v = z * w + x;
                assertThat(mesh.positions[v * 3]).isEqualTo(x * 0.5f);
                assertThat(mesh.positions[v * 3 + 1]).isEqualTo(area.height(x, z));
                assertThat(mesh.positions[v * 3 + 2]).isEqualTo(z * 0.5f);
                float ny = mesh.normals[v * 3 + 1];
                assertThat(ny).isPositive().isLessThanOrEqualTo(1f);
            }
        }
        // the skirt: the -Z row first, a metre lower
        int skirt = w * d;
        assertThat(mesh.positions[(skirt + 3) * 3 + 1]).isEqualTo(area.height(3, 0) - 1f);
        assertThat(mesh.positions[(skirt + 3) * 3]).isEqualTo(1.5f);
        // the first triangle: the -X,-Z corner, the one above it on Z, then the far corner
        assertThat(new short[] {mesh.indices[0], mesh.indices[1], mesh.indices[2]})
                .containsExactly(0, (short) w, (short) (w + 1));

        assertThat(out.size).as("collision and ground entity").isEqualTo(2);
        int entity = out.get(1);
        Transform t = world.get(entity, Transform.class);
        assertThat(t.position.x).isEqualTo(area.minX());
        assertThat(t.position.z).isEqualTo(area.minZ());
        Model model = world.get(entity, Model.class);
        assertThat(model.asset).isEqualTo("ground.area-0");
        assertThat(model.material).isEqualTo("material.ground");
        // a gate's pad has the path colour, as linear light
        AreaPlan.Gate gate = area.plan().gates().get(0);
        int gx = gate.xMm() / 500 - area.plan().minSampleX() - RoomGrid.stepX(gate.side());
        int gz = gate.zMm() / 500 - area.plan().minSampleZ() - RoomGrid.stepZ(gate.side());
        int v = gz * w + gx;
        int path = area.plan().theme().colour(Theme.Part.PATH);
        assertThat(mesh.colours[v * 4]).isEqualTo((float) StrictMath.pow(((path >>> 24) & 0xff) / 255f, 2.2));
    }

    @Test
    void aRoomDroppedWhileItIsBuiltIsCancelledAndItsSlotIsReused() {
        for (int i = 0; i < 8; i++) {
            streamer.update(0f, 0f);
        }
        assertThat(loaded).isEmpty();
        assertThat(world.entityCount()).as("the collision of the room being built").isEqualTo(1);

        streamer.unloadAll();

        assertThat(world.entityCount()).isZero();
        assertThat(ground.areaCount()).isZero();
        for (int i = 0; i < 10; i++) {
            streamer.update(0f, 0f);
        }
        assertThat(loaded).hasSize(1);
        assertThat(assets.created).as("the cancelled area's slot was taken again").isEqualTo(1);
        assertThat(builder.slotCount()).isEqualTo(1);
    }

    @Test
    void aRoomBeingBuiltIsDroppedWhenThePlayerGoesFarAway() {
        for (int i = 0; i < 8; i++) {
            streamer.update(0f, 0f);
        }

        streamer.update(5_000f, 5_000f);

        assertThat(loaded).isEmpty();
        assertThat(ground.areaCount()).isZero();
        assertThat(world.entityCount()).as("only the far room's first step, which makes no entity").isZero();
    }

    @Test
    void oncePreparedThePoolMakesNoModelsGoingBackAndForth() {
        builder.prepare(5);
        assertThat(assets.created).isEqualTo(5);
        streamer.prime(0f, 0f);
        int afterStart = assets.created;
        for (int pass = 0; pass < 2; pass++) {
            for (float x = 0; x <= 600f; x += 8f) {
                streamer.update(x, 0f);
            }
            for (float x = 600f; x >= 0f; x -= 8f) {
                streamer.update(x, 0f);
            }
            if (pass == 0) {
                afterStart = assets.created;
            }
        }

        assertThat(assets.created).as("models made on the second pass").isEqualTo(afterStart);
        assertThat(assets.updated).isGreaterThan(20);
        assertThat(builder.slotCount()).isEqualTo(assets.created);
    }

    @Test
    void largerAreasArePreparedBySizeOnce() {
        int single = GroundRule.SAMPLES_PER_CELL + 1;
        int wide = 2 * GroundRule.SAMPLES_PER_CELL + 1;

        builder.prepare(2, wide, single);
        builder.prepare(2, wide, single);
        builder.prepare(1, single, wide);
        builder.prepare(1);

        assertThat(assets.created).as("2 wide, 1 deep and 1 of one cell").isEqualTo(4);
        assertThat(builder.slotCount()).isEqualTo(4);
        assertThatThrownBy(() -> builder.prepare(1, 1, single))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("An area needs at least 2 x 2 samples, given 1 x 65");
    }

    @Test
    void unloadingAnAreaRemovesItsGroundAndFreesItsSlot() {
        streamer.prime(0f, 0f);
        int areas = ground.areaCount();
        assertThat(areas).isGreaterThan(5);
        float[] spot = null;
        for (float x = -64f; x <= 64f && spot == null; x += 32f) {
            for (float z = -64f; z <= 64f && spot == null; z += 32f) {
                spot = ground.areaAt(x, z) != null ? new float[] {x, z} : null;
            }
        }
        assertThat(spot).isNotNull();
        assertThat(ground.heightAt(spot[0], spot[1])).isNotNaN();

        streamer.unloadAll();

        assertThat(ground.areaCount()).isZero();
        assertThat(ground.heightAt(spot[0], spot[1])).isNaN();
        assertThat(world.entityCount()).isZero();
        streamer.prime(0f, 0f);
        assertThat(ground.areaCount()).isEqualTo(areas);
        assertThat(builder.slotCount()).as("the same slots again").isEqualTo(assets.created);
    }

    @Test
    void aStreamerWithAnotherCellSizeIsRefused() {
        WorldStreamer wrong = new WorldStreamer(world, events, TestGround.generator(), SEED, builder,
                StreamSettings.defaults(12f));

        assertThatThrownBy(() -> wrong.prime(40f, 40f))
                .isInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("GroundBuilder needs the streamer's cell size to be 32.0 m "
                        + "(StreamSettings.cellSize is 12.0 m)");
    }

    @Test
    void disposingReleasesEveryModel() {
        builder.prepare(2);
        IntArray out = new IntArray();
        build(1, out);

        builder.dispose();

        assertThat(assets.models).isEmpty();
    }

    /** The first room of sector (0, 0) whose theme is the forest, which names scatter rules. */
    int forestRoom() {
        SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);
        for (int r = 0; r < layout.roomCount(); r++) {
            if ("forest".equals(rule.plan(layout, r).theme().id())) {
                return r;
            }
        }
        throw new AssertionError("no forest area");
    }

    @Test
    void scatteringPlansChecksAndSpawnsTenObjectsAStepBeforeTheEntity() {
        assets.json.put("scatter.forest", new JsonReader().parse(TestScatter.FOREST));
        List<Scattered> spawned = new ArrayList<>();
        builder.setScattering(new Scatterer(TestScatter.FOOTPRINTS), (w, o) -> {
            spawned.add(o);
            return w.create();
        });
        IntArray out = new IntArray();

        AreaGround area = build(forestRoom(), out);

        List<Scattered> planned = builder.scatteredOf(area);
        assertThat(planned).isNotEmpty().containsExactlyElementsOf(spawned);
        assertThat(out.size).isEqualTo(collisions + spawned.size() + 1);
        int fields = steps.indexOf("fields");
        assertThat(steps.subList(fields, fields + 3)).as("whole parts within a large budget")
                .containsExactly("fields", "ground check", "plan");
        assertThat(steps.stream().filter("plan"::equals).count())
                .isEqualTo(steps.stream().filter("check"::equals).count());
        assertThat(steps.stream().filter("spawn"::equals).count()).isEqualTo((planned.size() + 9) / 10);
        assertThat(steps.get(steps.size() - 1)).isEqualTo("entity");
        assertThat(area.attempt()).isEqualTo(steps.stream().filter("check"::equals).count() - 1);
    }

    @Test
    void aTightBudgetSplitsTheScatteringIntoMoreStepsWithTheSamePlan() {
        assets.json.put("scatter.forest", new JsonReader().parse(TestScatter.FOREST));
        builder.setScattering(new Scatterer(TestScatter.FOOTPRINTS), (w, o) -> w.create());
        List<Scattered> whole = builder.scatteredOf(build(forestRoom(), new IntArray()));
        int wholeSteps = steps.size();
        builder.dispose();
        steps.clear();

        Ground split = new Ground();
        builder = new GroundBuilder(assets, rule, split, collision, "material.ground");
        builder.setStepListener((name, nanos) -> steps.add(name));
        builder.setStepBudget(0.000_001f);   // the least of each part a step
        builder.setScattering(new Scatterer(TestScatter.FOOTPRINTS), (w, o) -> w.create());
        SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);
        SectorLayout.Room r = layout.room(forestRoom());
        builder.buildRoom(world, layout, r, RoomGrid.placement(layout.worldCellX(r), layout.worldCellZ(r), r.turns(),
                GroundRule.CELL_SIZE, new Matrix4()), new IntArray());

        assertThat(steps.size()).isGreaterThan(wholeSteps + 300);
        assertThat(steps.stream().filter("spawn"::equals).count()).as("one object a step").isEqualTo(whole.size());
        AreaGround area = split.areaAt(layout.worldCellX(r) * 32f, layout.worldCellZ(r) * 32f);
        assertThat(builder.scatteredOf(area)).containsExactlyElementsOf(whole);
    }

    @Test
    void aSpawnThatFailsIsSkippedAndTheRestAreMade() {
        assets.json.put("scatter.forest", new JsonReader().parse(TestScatter.FOREST));
        int[] calls = {0};
        builder.setScattering(new Scatterer(TestScatter.FOOTPRINTS), (w, o) -> {
            if (calls[0]++ == 0) {
                throw new IllegalStateException("no such prefab");
            }
            return w.create();
        });
        IntArray out = new IntArray();

        AreaGround area = build(forestRoom(), out);

        assertThat(out.size).isEqualTo(collisions + builder.scatteredOf(area).size() - 1 + 1);
    }

    @Test
    void scatterRulesThatAreMissingOrNamePrefabsWithoutFootprintsAreRefused() {
        Scatterer scatterer = new Scatterer(TestScatter.FOOTPRINTS);
        assertThatThrownBy(() -> builder.setScattering(scatterer, (w, o) -> World.NONE))
                .isInstanceOf(ProcgenException.class)
                .hasMessageContaining("theme 'forest' names the scatter rules \"scatter.forest\", which the manifest"
                        + " does not list");
        assets.json.put("scatter.forest", new JsonReader().parse(
                "{ \"entries\": [ { \"prefab\": \"prefab.ghost\", \"count\": [1, 1] } ] }"));
        assertThatThrownBy(() -> builder.setScattering(scatterer, (w, o) -> World.NONE))
                .isInstanceOf(ProcgenException.class)
                .hasMessageContaining("scatter/forest.json: entry 0: prefab \"prefab.ghost\" is not in the manifest");
    }

    @Test
    void coverIsPlannedAfterTheHeightsShadesTheMeshAndMakesGrassThenTreesAfterTheProps() {
        assets.json.put("scatter.forest", new JsonReader().parse(TestScatter.FOREST));
        assets.json.put("cover.forest-grass", new JsonReader().parse(TestCover.FOREST));
        assets.json.put("cover.forest-trees", new JsonReader().parse(TestCover.FOREST));
        List<Scattered> spawned = new ArrayList<>();
        ScatterSpawner spawner = (w, o) -> {
            spawned.add(o);
            return w.create();
        };
        builder.setScattering(new Scatterer(TestCover.FOOTPRINTS), spawner);
        builder.setCover(new CoverPlanner(TestCover.FOOTPRINTS), spawner);
        IntArray out = new IntArray();

        AreaGround area = build(forestRoom(), out);

        CoverArea cover = builder.coverOf(area);
        assertThat(cover).isNotNull();
        assertThat(steps.indexOf("cover")).isGreaterThan(steps.lastIndexOf("heights"))
                .isLessThan(steps.indexOf("mesh"));
        assertThat(steps.indexOf("grass")).isGreaterThan(steps.lastIndexOf("check"));
        assertThat(steps.indexOf("trees")).isGreaterThan(steps.indexOf("grass"));
        assertThat(steps.get(steps.size() - 1)).isEqualTo("entity");
        int grass = 0;
        int trees = 0;
        for (int i = 0; i < out.size; i++) {
            int e = out.get(i);
            if (world.has(e, ModelInstances.class)) {
                grass++;
                assertThat(world.get(e, Transform.class).position.y).isEqualTo(cover.originY());
            }
            Model m = world.get(e, Model.class);
            if (m != null && m.instanced) {
                trees++;
            }
        }
        int withTrunks = (int) cover.trees().stream().filter(t -> t.trunk() != null).count();
        assertThat(grass).isEqualTo(2);
        assertThat(trees).isEqualTo(cover.treeCount()).isPositive();
        List<Scattered> props = builder.scatteredOf(area);
        assertThat(props).as("trunks are not listed with the props").noneMatch(o -> o.prefab() != null
                && o.prefab().startsWith("prefab.trunk"));
        assertThat(spawned).hasSize(props.size() + withTrunks);
        CoverTree shaded = cover.trees().stream().filter(t -> t.kind() != 2).findFirst().orElseThrow();
        int sx = Math.round((shaded.x() - area.minX()) / GroundRule.SAMPLE_SPACING);
        int sz = Math.round((shaded.z() - area.minZ()) / GroundRule.SAMPLE_SPACING);
        MeshData mesh = assets.models.get("ground.area-0");
        com.badlogic.gdx.graphics.Color open = new com.badlogic.gdx.graphics.Color();
        GroundBuilder.groundColour(area, sx, sz, open, new com.badlogic.gdx.graphics.Color());
        int v = sz * area.samplesX() + sx;
        assertThat(mesh.colours[v * 4 + 1]).as("the canopy's shade in the ground's colours")
                .isLessThan(open.g * (1f - CoverPlanner.SHADE * 0.8f));
    }
}
