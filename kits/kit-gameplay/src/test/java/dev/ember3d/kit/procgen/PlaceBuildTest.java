package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * An area built from a hand-made place (F3-090): its objects come last, moved onto the floor and turned, or set onto the
 * ground for keep places, and leave with the area; the checks run first.
 */
class PlaceBuildTest {

    static final long SEED = 42L;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final MeshAssets assets = new MeshAssets();
    final List<String> steps = new ArrayList<>();
    final List<String> loaded = new ArrayList<>();
    final long[] clock = {0};
    final Ground ground = new Ground();
    /** Each "object" of a place is an entity at map position (4, 1, 2), moved as the spawner is told. */
    final PlaceSpawner objects = (w, place, placement, out) -> {
        int e = w.create();
        Vector3 p = new Vector3(4f, 1f, 2f).mul(placement);
        w.add(e, new Transform()).teleport(p);
        w.setName(e, place + " object");
        out.add(e);
    };
    PlaceSpawner spawner = objects;

    /** World X and Z of the middle of the place's area in sector (0, 0). */
    float placeX;
    float placeZ;

    private WorldStreamer streamer(String header, String objects, PlaceChecks checks) {
        PlaceRules rules = TestPlaces.rules("map.camp", TestPlaces.map(header, objects));
        assets.json.put("map.camp", TestPlaces.map(header, objects));
        GroundRule rule = new GroundRule(SEED, TestGround.themes(), Places.of(List.of(rules)));
        List<RoomModule> modules = new ArrayList<>(TestGround.modules());
        modules.add(rules.module());
        SectorGenerator generator = new SectorGenerator(TestModules.rules("""
                { "version": 1, "grid": 6, "rooms": [9, 13], "safe": "camp",
                  "modules": ["area.cross", "area.bend", "area.pass", "area.fork", "map.camp"] }
                """), modules);
        SectorLayout layout = generator.generate(SEED, 0, 0);
        for (int r = 0; r < layout.roomCount(); r++) {
            if (layout.room(r).module().asset().equals("map.camp")) {
                placeX = layout.worldCellX(layout.room(r)) * GroundRule.CELL_SIZE;
                placeZ = layout.worldCellZ(layout.room(r)) * GroundRule.CELL_SIZE;
            }
        }
        GroundBuilder builder = new GroundBuilder(assets, rule, ground, (w, area, piece, out) -> { },
                "material.ground");
        builder.setStepListener((name, nanos) -> steps.add(name));
        builder.setStepBudget(10_000f);
        builder.setPlaces(spawner, checks);
        events.on(RoomLoaded.class, e -> {
            if (e.layout().room(e.room()).module().asset().equals("map.camp")) {
                loaded.add(e.layout().roomKey(e.room()));
            }
        });
        return new WorldStreamer(world, events, generator, SEED, builder, StreamSettings.defaults(GroundRule.CELL_SIZE),
                () -> clock[0] += 10_000_000L);
    }

    private static final String CAMP = "{ 'ground': 'flatten', 'rim': 8, 'role': 'camp', 'footprint': [32, 32],"
            + " 'gates': [ { 'side': 'south', 'offset': 16 }, { 'side': 'north', 'offset': 16 },"
            + " { 'side': 'east', 'offset': 16 }, { 'side': 'west', 'offset': 16 } ] }";

    private int object() {
        int e = world.findByName("map.camp object");
        assertThat(e).isNotEqualTo(World.NONE);
        return e;
    }

    @Test
    void thePlaceObjectsComeLastOnTheFloor() {
        WorldStreamer streamer = streamer(CAMP, "", new PlaceChecks(TestPlaces.SOLIDS));
        while (loaded.isEmpty()) {
            streamer.update(placeX, placeZ);
        }
        assertThat(steps).containsOnlyOnce("place");
        assertThat(steps.get(steps.indexOf("place") + 1)).as("the ground's entity comes right after").isEqualTo(
                "entity");
        Vector3 at = world.get(object(), Transform.class).position;
        AreaGround area = ground.areaAt(placeX, placeZ);
        AreaPlan.Place place = area.plan().place();
        assertThat(place).isNotNull();
        assertThat(at.y).isCloseTo(place.floorY() + 1f, org.assertj.core.api.Assertions.within(1e-4f));
        Vector3 expected = place.toWorld(4f, 1f, 2f, new Vector3());
        assertThat(at.dst(expected)).isLessThan(1e-4f);
    }

    @Test
    void aKeepPlacesObjectsStandOnTheGround() {
        WorldStreamer streamer = streamer(CAMP.replace("'flatten', 'rim': 8", "'keep'"), "", null);
        while (loaded.isEmpty()) {
            streamer.update(placeX, placeZ);
        }
        Vector3 at = world.get(object(), Transform.class).position;
        AreaGround area = ground.areaAt(placeX, placeZ);
        float ground = area.heightAtLocal(at.x - area.minX(), at.z - area.minZ());
        assertThat(at.y).isCloseTo(ground + 1f, org.assertj.core.api.Assertions.within(1e-4f));
    }

    @Test
    void aPlaceMadeInStepsTakesSeveralAndEachIsSetDown() {
        spawner = new PlaceSpawner() {
            @Override
            public void spawn(World w, String place, Matrix4 placement, IntArray out) {
                throw new AssertionError("begun in steps instead");
            }

            @Override
            public Making begin(World w, String place, Matrix4 placement) {
                Matrix4 at = new Matrix4(placement);
                int[] made = {0};
                return (deadline, out) -> {
                    objects.spawn(w, place, at, out);
                    w.setName(out.peek(), place + " object " + made[0]);
                    return ++made[0] == 3;
                };
            }
        };
        WorldStreamer streamer = streamer(CAMP.replace("'flatten', 'rim': 8", "'keep'"), "", null);
        while (loaded.isEmpty()) {
            streamer.update(placeX, placeZ);
        }
        assertThat(steps.stream().filter("place"::equals)).hasSize(3);
        AreaGround area = ground.areaAt(placeX, placeZ);
        for (int i = 0; i < 3; i++) {
            Vector3 at = world.get(world.findByName("map.camp object " + i), Transform.class).position;
            assertThat(at.y).as("set down once").isCloseTo(
                    area.heightAtLocal(at.x - area.minX(), at.z - area.minZ()) + 1f,
                    org.assertj.core.api.Assertions.within(1e-4f));
        }
    }

    @Test
    void aPlaceThatFailsItsChecksIsRefusedWithItsName() {
        WorldStreamer streamer = streamer(CAMP, TestPlaces.box("deck", 16f, 3f, 24f, 5f, 0.2f, 3f),
                new PlaceChecks(TestPlaces.SOLIDS));
        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(() -> {
            while (loaded.isEmpty()) {
                streamer.update(placeX, placeZ);
            }
        });
        assertThat(thrown).as("the streamer names the room and passes the place's refusal on")
                .hasRootCauseInstanceOf(ProcgenException.class).hasMessageContaining("map.camp")
                .hasMessageContaining("FLOOR_OVER_FLOOR");
    }
}
