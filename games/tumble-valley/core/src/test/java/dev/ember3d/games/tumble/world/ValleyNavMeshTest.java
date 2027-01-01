package dev.ember3d.games.tumble.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.nav.GroundNavSource;
import dev.ember3d.kit.physics.Breakable;
import dev.ember3d.kit.physics.PhysicsFootprints;
import dev.ember3d.kit.physics.PhysicsPlaceSolids;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Navmeshes on this game's generated ground (F3-099, criterion 3); the game itself still walks on the grid. The mesh is
 * streamed after the valley, area by area.
 */
class ValleyNavMeshTest {

    @Test
    void theMeshReachesEveryGateAndKeepsOutOfDeepWater() throws Exception {
        try (HeadlessValley h = new HeadlessValley()) {
            ValleyWorld valley = h.valley(7L);
            NavMeshSettings settings = new NavMeshSettings();
            NavMesh mesh = new NavMesh(settings, new BoundingBox(new Vector3(-500f, -50f, -500f),
                    new Vector3(500f, 100f, 500f)));
            NavBuilds builds = new NavBuilds(settings);
            try {
                check(h, valley, mesh, settings, builds);
            } finally {
                builds.dispose();
                mesh.dispose();
                valley.dispose();
            }
        }
    }

    /** The builder's own props, scattered and of places: each that breaks has its tile built again (F3-179). */
    @Test
    void whatBreaksOpensTheGround() throws Exception {
        try (HeadlessValley h = new HeadlessValley()) {
            ValleyWorld valley = h.valley(7L);
            GroundNavSource source = new GroundNavSource(valley.ground(), new NavMeshSettings())
                    .setProps(valley.builder()).watchProps(h.world).setPlaces(new PhysicsPlaceSolids(h.prefabs),
                    new PhysicsFootprints(h.prefabs),
                    id -> MapFile.read(id, h.assets.get(id, JsonValue.class), new ArrayList<>()));
            int scattered = 0;
            int ofPlaces = 0;
            List<String> deaf = new ArrayList<>();
            for (int room = 0; room < valley.layout().roomCount(); room++) {
                Vector3 at = valley.hub(room, new Vector3());
                valley.prime(at.x, at.z);
                AreaGround area = valley.ground().areaAt(at.x, at.z);
                for (GroundBuilder.Made made : List.copyOf(valley.builder().madeOf(area))) {
                    if (!h.world.isAlive(made.entity()) || !h.world.has(made.entity(), Breakable.class)) {
                        continue;
                    }
                    Vector3 now = h.world.get(made.entity(), Transform.class).position;
                    int x = MathUtils.floor(now.x / 32f);
                    int z = MathUtils.floor(now.z / 32f);
                    source.tileInput(x, z, new NavInput());
                    int before = source.version(x, z);
                    String name = h.world.name(made.entity());
                    h.world.destroy(made.entity());
                    for (int frame = 0; frame < 60; frame++) {
                        source.update(1f / 60f);
                    }
                    if (source.version(x, z) == before) {
                        deaf.add(area.plan().name() + ", " + name + ": " + made);
                    } else if (made.object() == null) {
                        ofPlaces++;
                    } else {
                        scattered++;
                    }
                }
            }
            System.out.println(scattered + " scattered props and " + ofPlaces + " of places opened the ground");
            assertThat(deaf).isEmpty();
            assertThat(scattered).isPositive();
            assertThat(ofPlaces).isPositive();
            valley.dispose();
        }
    }

    private static void check(HeadlessValley h, ValleyWorld valley, NavMesh mesh, NavMeshSettings settings,
            NavBuilds builds) throws InterruptedException {
        GroundNavSource source = new GroundNavSource(valley.ground(), settings).setProps(valley.builder()).setPlaces(
                new PhysicsPlaceSolids(h.prefabs), new PhysicsFootprints(h.prefabs),
                id -> MapFile.read(id, h.assets.get(id, JsonValue.class), new ArrayList<>()));
        NavStreamer streamer = new NavStreamer(mesh, source, builds);
        streamer.keepRadius = 24f;
        streamer.dropRadius = 48f;
        streamer.tilesPerFrame = 8;
        NavQuery query = new NavQuery(mesh);
        NavMeshPath path = new NavMeshPath();
        SectorLayout layout = valley.layout();
        List<String> cut = new ArrayList<>();
        int ways = 0;
        int deep = 0;
        List<Long> times = new ArrayList<>();
        Vector3 at = new Vector3();
        Vector3 to = new Vector3();
        for (int room = 0; room < layout.roomCount(); room++) {
            valley.hub(room, at);
            valley.prime(at.x, at.z);
            AreaGround area = valley.ground().areaAt(at.x, at.z);
            for (int frame = 0; !complete(streamer, area, valley, room); frame++) {
                assertThat(frame).isLessThan(60_000);
                Thread.sleep(1);
            }
            AreaPlan plan = area.plan();
            for (AreaPlan.Gate from : plan.gates()) {
                for (AreaPlan.Gate gate : plan.gates()) {
                    if (from == gate) {
                        continue;
                    }
                    inside(area, from, at);
                    inside(area, gate, to);
                    boolean there = query.findPath(at, to, new NavFilter(), path) && !path.partial();
                    ways++;
                    if (!there) {
                        cut.add(plan.name() + (plan.place() == null ? "" : ", " + plan.place().rules().id)
                                + ": " + from + " to " + gate);
                    }
                }
            }
            deep += deepSamples(area, query);
            NavInput input = new NavInput();
            for (int i = 0; i < 20; i++) {
                input.clear();
                long start = System.nanoTime();
                source.tileInput(mesh.tileX(at.x), mesh.tileZ(at.z), input);
                times.add(System.nanoTime() - start);
            }
        }
        times.sort(null);
        System.out.printf("%d ways between gates, %d deep samples, a tile's input %.2f ms (median), %.2f ms (95th)%n",
                ways, deep, times.get(times.size() / 2) / 1e6, times.get(times.size() * 95 / 100) / 1e6);
        assertThat(cut).isEmpty();
        assertThat(ways).isGreaterThan(20);
        assertThat(deep).isPositive();
    }

    /** Follows the area's corners and middle, so that all of a large area's tiles are there. */
    private static boolean complete(NavStreamer streamer, AreaGround area, ValleyWorld valley, int room) {
        Vector3 hub = valley.hub(room, new Vector3());
        streamer.keepRadius = Math.max(area.samplesX(), area.samplesZ()) * GroundRule.SAMPLE_SPACING;
        streamer.dropRadius = streamer.keepRadius + 16f;
        streamer.update(hub.x, hub.z);
        return streamer.complete();
    }

    /** One metre inside a gate, as the grid's test has it. */
    private static void inside(AreaGround area, AreaPlan.Gate gate, Vector3 out) {
        out.set(gate.xMm() / 1000f - RoomGrid.stepX(gate.side()), 0f, gate.zMm() / 1000f - RoomGrid.stepZ(gate.side()));
        out.y = area.heightAtLocal(out.x - area.minX(), out.z - area.minZ());
    }

    /** Checks that no sample in deep water is on the mesh; within a metre of its shore it may be. */
    private static int deepSamples(AreaGround area, NavQuery query) {
        float level = area.plan().theme().waterLevel();
        Vector3 at = new Vector3();
        Vector3 close = new Vector3(0.05f, 0.5f, 0.05f);
        NavPoint found = new NavPoint();
        NavFilter filter = new NavFilter();
        filter.includeAreas = 1 << NavAreas.GROUND | 1 << NavAreas.WATER;
        int deep = 0;
        for (int z = 2; z < area.samplesZ() - 2; z++) {
            for (int x = 2; x < area.samplesX() - 2; x++) {
                float shallowest = Float.MAX_VALUE;
                for (int k = 0; k < 25; k++) {
                    shallowest = Math.min(shallowest, level - area.height(x - 2 + k % 5, z - 2 + k / 5));
                }
                if (shallowest > 0.9f && !area.inPlace(x, z)) {
                    deep++;
                    at.set(area.minX() + x * 0.5f, area.height(x, z), area.minZ() + z * 0.5f);
                    assertThat(query.nearest(at, close, filter, found)
                            && Vector3.dst(found.position.x, 0f, found.position.z, at.x, 0f, at.z) < 0.05f
                            && Math.abs(found.position.y - at.y) < 0.5f)
                            .as("in water of %s m", shallowest).isFalse();
                }
            }
        }
        return deep;
    }
}
