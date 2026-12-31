package dev.ember3d.kit.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.LoadedGround;
import dev.ember3d.kit.procgen.PlaceSolids;
import dev.ember3d.kit.procgen.PrefabFootprints;
import dev.ember3d.kit.procgen.ScatterEntry;
import dev.ember3d.kit.procgen.Scattered;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.nav.NavTileData;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Navmesh tiles of generated ground and its places (F3-099, criterion 3; the valley itself: ValleyNavMeshTest). */
class GroundNavSourceTest {

    private static final String GATES = "'gates': [ { 'side': 'south', 'offset': 16 },"
            + " { 'side': 'north', 'offset': 16 }, { 'side': 'east', 'offset': 16 }, { 'side': 'west', 'offset': 16 } ]";
    private static final String HALL = "{ 'version': 2, 'place': { 'ground': '%s', 'rim': 2, 'footprint': [32, 32], "
            + GATES + " }, 'objects': ["
            + " { 'name': 'wall', 'position': [16, 1.5, 24], 'set': { 'Box': [6, 1.5, 0.5] } },"
            + " { 'name': 'deck', 'position': [6, 0.15, 8], 'set': { 'Box': [2, 0.15, 2] } },"
            + " { 'name': 'keep-off', 'position': [25, 0.15, 8], 'set': { 'Box': [2, 0.15, 2] }, 'nav': 'block' },"
            + " { 'name': 'reeds', 'position': [25, 0.05, 25], 'set': { 'Box': [2, 0.05, 2] }, 'nav': 'grass' },"
            + " { 'name': 'arch', 'position': [6, 1, 25], 'set': { 'Box': [2, 1, 2] }, 'nav': 'ignore' },"
            + " { 'name': 'lift', 'position': [16, 1, 6], 'set': { 'Box': [1, 1, 1], 'Moves': 1 } },"
            + " { 'name': 'crate', 'prefab': 'prefab.crate', 'position': [16, 0, 12] },"
            + " { 'name': 'lamp', 'prefab': 'prefab.lamp', 'position': [12, 0, 12] } ] }";
    private static final PlaceSolids SOLIDS = new PlaceSolids() {
        @Override
        public boolean box(MapFile.MapObject object, Vector3 offset, Vector3 halfExtents) {
            JsonValue half = (JsonValue) object.set().get("Box");
            if (half != null) {
                offset.setZero();
                halfExtents.set(half.getFloat(0), half.getFloat(1), half.getFloat(2));
            }
            return half != null;
        }

        @Override
        public boolean moves(MapFile.MapObject object, String[] path, Vector3 by) {
            return object.set().containsKey("Moves");
        }

        @Override
        public int pointOf(MapFile.MapObject object, String path) {
            return -1;
        }
    };
    private static final PrefabFootprints FOOTPRINTS = prefab -> {
        if (prefab.equals("prefab.crate")) {
            return new PrefabFootprints.Footprint(0.6f, 1f, 0.5f);
        }
        throw new IllegalArgumentException(prefab + " has no body");
    };

    private final LoadedGround loaded = new LoadedGround();
    private final NavMeshSettings settings = new NavMeshSettings();
    private final GroundNavSource source = new GroundNavSource(loaded.ground, settings);
    private final NavMesh mesh = new NavMesh(settings, new BoundingBox(new Vector3(-64f, -20f, -64f),
            new Vector3(64f, 40f, 64f)));
    private final NavPoint found = new NavPoint();

    private AreaGround hall(String kind, float roughness, float water) {
        String json = HALL.formatted(kind);
        source.setPlaces(SOLIDS, FOOTPRINTS, id -> LoadedGround.map(id, json));
        return loaded.load(LoadedGround.map("map.hall", json), "map.hall", LoadedGround.theme(roughness, water), 0, 0);
    }

    private void build() {
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        NavTileData tile = new NavTileData();
        for (int z = -2; z < 2; z++) {
            for (int x = -2; x < 2; x++) {
                NavInput input = new NavInput();
                if (source.tileInput(x, z, input) && builder.buildTile(input, x, z, tile)) {
                    mesh.addTile(tile);
                }
            }
        }
    }

    private boolean on(Vector3 at, int area) {
        NavFilter filter = new NavFilter();
        filter.includeAreas = 1 << area;
        return new NavQuery(mesh).nearest(at, new Vector3(0.05f, 0.6f, 0.05f), filter, found)
                && Math.abs(found.position.x - at.x) < 0.05f && Math.abs(found.position.z - at.z) < 0.05f
                && Math.abs(found.position.y - at.y) < 0.6f;
    }

    @Test
    void aPlacesSolidsAreWalkedOnOrRoundAsTheirWordsSay() {
        for (String kind : new String[] {"flatten", "keep"}) {
            AreaGround area = hall(kind, kind.equals("keep") ? 0f : 0.7f, -20f);
            build();
            Vector3 at = new Vector3();
            assertThat(on(floor(area, 10f, 14f, at), NavAreas.GROUND)).as(kind).isTrue();
            assertThat(on(floor(area, 16f, 24f, at), NavAreas.GROUND)).as("in the wall").isFalse();
            assertThat(on(floor(area, 16f, 23.2f, at), NavAreas.GROUND)).as("too near the wall").isFalse();
            assertThat(on(floor(area, 6f, 8f, at).add(0f, 0.3f, 0f), NavAreas.GROUND)).as("on the deck").isTrue();
            assertThat(on(floor(area, 25f, 8f, at), NavAreas.GROUND)).as("on the closed deck").isFalse();
            assertThat(on(floor(area, 25f, 25f, at), NavAreas.GRASS)).as("the reeds").isTrue();
            assertThat(on(floor(area, 6f, 25f, at), NavAreas.GROUND)).as("under the ignored arch").isTrue();
            assertThat(on(floor(area, 16f, 6f, at), NavAreas.GROUND)).as("where the lift goes").isTrue();
            assertThat(on(floor(area, 16f, 12f, at), NavAreas.GROUND)).as("in the crate").isFalse();
            assertThat(on(floor(area, 16.8f, 12f, at), NavAreas.GROUND)).as("too near the crate").isFalse();
            assertThat(on(floor(area, 17.3f, 12f, at), NavAreas.GROUND)).as("past the crate").isTrue();
            assertThat(on(floor(area, 12f, 12f, at), NavAreas.GROUND)).as("at the lamp, without a body").isTrue();

            if (kind.equals("flatten")) {   // the terraces of the kept ground close the way round
                NavMeshPath path = new NavMeshPath();
                assertThat(new NavQuery(mesh).findPath(floor(area, 16f, 28f, at), floor(area, 16f, 20f, new Vector3()),
                        new NavFilter(), path)).isTrue();
                assertThat(path.partial()).isFalse();
                assertThat(path.length()).as("round the wall").isGreaterThan(14f);
            }
            loaded.unload(area);
        }
    }

    /** The ground at a position of the place's map. */
    private static Vector3 floor(AreaGround area, float x, float z, Vector3 out) {
        area.plan().place().toWorld(x, 0f, z, out);
        out.y = area.heightAtLocal(out.x - area.minX(), out.z - area.minZ());
        return out;
    }

    @Test
    void shallowWaterIsWadedAndDeepWaterIsNot() {
        float level = 2f;
        AreaGround area = loaded.load(LoadedGround.map("map.hall", HALL.formatted("keep")), "map.hall",
                LoadedGround.theme(1f, level), 0, 0);
        for (float wade : new float[] {0.9f, 0.4f}) {
            source.wadingDepth = wade;
            build();
            Vector3 at = new Vector3();
            int waded = 0;
            int deep = 0;
            for (int z = 4; z < area.samplesZ() - 4; z++) {
                for (int x = 4; x < area.samplesX() - 4; x++) {
                    float depth = level - area.height(x, z);
                    at.set(area.minX() + x * 0.5f, area.height(x, z), area.minZ() + z * 0.5f);
                    // Within a cell and a triangle of the edge it may be either.
                    if (depth > wade + 0.7f) {
                        deep++;
                        assertThat(on(at, NavAreas.WATER) || on(at, NavAreas.GROUND)).as("%s m deep", depth).isFalse();
                    } else if (depth > 0.1f && depth < wade - 0.1f && on(at, NavAreas.WATER)) {
                        waded++;
                    }
                }
            }
            System.out.println("wading " + wade + ": " + waded + " samples waded, " + deep + " deep");
            assertThat(deep).isPositive();
            assertThat(waded).isPositive();
        }
    }

    @Test
    void aTileIsBuiltAgainWhenAnotherAreaIsLoadedAndGoesWithItsAreas() throws InterruptedException {
        AreaGround west = hall("flatten", 0f, -20f);
        NavBuilds builds = new NavBuilds(settings);
        try {
            NavStreamer streamer = new NavStreamer(mesh, source, builds);
            streamer.keepRadius = 20f;
            streamer.dropRadius = 100f;
            Vector3 there = floor(west, 26f, 16f, new Vector3());
            fill(streamer, 16f);
            assertThat(streamer.ready(there.x, there.z)).isTrue();
            assertThat(on(there, NavAreas.GROUND)).isTrue();
            int before = source.version(0, 0);
            int apart = source.version(-1, 0);

            String json = HALL.formatted("flatten");
            AreaGround east = loaded.load(LoadedGround.map("map.hall", json), "map.hall",
                    LoadedGround.theme(0f, -20f), 1, 0);
            Vector3 beyond = floor(east, 5f, 16f, new Vector3());
            assertThat(source.version(0, 0)).isNotEqualTo(before);
            assertThat(source.version(-1, 0)).as("a tile without it").isEqualTo(apart);
            assertThat(streamer.ready(there.x, there.z)).as("outdated").isFalse();
            assertThat(on(there, NavAreas.GROUND)).as("the old tile stays meanwhile").isTrue();
            fill(streamer, 16f);
            assertThat(on(beyond, NavAreas.GROUND)).isTrue();
            assertThat(new NavQuery(mesh).findPath(there, beyond, new NavFilter(), new NavMeshPath())).isTrue();

            loaded.unload(west);
            loaded.unload(east);
            fill(streamer, 16f);
            assertThat(source.version(0, 0)).isZero();
            assertThat(mesh.tileCount()).isZero();
            assertThat(source.tileInput(0, 0, new NavInput())).isFalse();
        } finally {
            builds.dispose();
        }
    }

    /** Props of an area as the ground's builder tells of them: the place's crate and two scattered ones. */
    private List<GroundBuilder.Made> crates(World world, AreaGround area, float... at) {
        List<GroundBuilder.Made> out = new ArrayList<>();
        for (int i = 0; i < at.length; i += 2) {
            Vector3 p = floor(area, at[i], at[i + 1], new Vector3());
            int e = world.create();
            world.add(e, new Transform()).teleport(p.x, p.y, p.z);
            Scattered object = i == 0 ? null : new Scattered("prefab.crate", null, p.x, p.y, p.z, 0f, 0.6f,
                    ScatterEntry.Layer.PROP, i);
            out.add(new GroundBuilder.Made(e, object, p.x, p.y, p.z));
        }
        return out;
    }

    /** Frames until a point is walked on (or no longer), with the tiles built meanwhile; -1 if never in 2 s. */
    private int framesUntil(boolean walked, Vector3 at, NavStreamer streamer) throws InterruptedException {
        for (int frame = 0; frame < 120; frame++) {
            if (on(at, NavAreas.GROUND) == walked) {
                return frame;
            }
            source.update(1f / 60f);
            streamer.update(16f, 0f);
            for (int wait = 0; !streamer.complete() && wait < 2000; wait++) {   // the worker, however slow it is here
                Thread.sleep(1);
                streamer.update(16f, 0f);
            }
        }
        return -1;
    }

    @Test
    void aBrokenCrateOpensItsWayAndAPushedOneClosesWhereItLies() throws InterruptedException {
        AreaGround area = hall("flatten", 0f, -20f);
        World world = new World(true);
        List<GroundBuilder.Made> made = crates(world, area, 16f, 12f, 10f, 14f, 12f, 20f);
        source.watch(world, a -> made);
        NavBuilds builds = new NavBuilds(settings);
        try {
            NavStreamer streamer = new NavStreamer(mesh, source, builds);
            streamer.keepRadius = 20f;
            streamer.dropRadius = 100f;
            fill(streamer, 16f);
            Vector3 ofPlace = floor(area, 16f, 12f, new Vector3());
            Vector3 second = floor(area, 10f, 14f, new Vector3());
            Vector3 third = floor(area, 12f, 20f, new Vector3());
            for (Vector3 at : new Vector3[] {ofPlace, second, third}) {
                assertThat(on(at, NavAreas.GROUND)).isFalse();
            }

            world.destroy(made.get(0).entity());
            assertThat(framesUntil(true, ofPlace, streamer)).as("the place's crate").isBetween(1, 60);
            world.destroy(made.get(1).entity());
            assertThat(framesUntil(true, second, streamer)).as("a scattered one").isBetween(1, 60);

            Transform t = world.get(made.get(2).entity(), Transform.class);
            t.position.x += 0.4f;
            int before = source.version(0, 0);
            for (int i = 0; i < 120; i++) {
                source.update(1f / 60f);
            }
            assertThat(source.version(0, 0)).as("not far enough").isEqualTo(before);
            Vector3 there = floor(area, 12f, 26f, new Vector3());
            t.teleport(there.x, there.y, there.z);
            assertThat(framesUntil(false, there, streamer)).as("closed where it lies").isBetween(1, 60);
            assertThat(framesUntil(true, third, streamer)).as("open where it was").isNotNegative();
        } finally {
            builds.dispose();
        }
    }

    /** Criterion 3: rolling over the corner of four tiles, and still at most two builds a second. */
    @Test
    void aRollingCrateDoesNotKeepTheBuilderBusy() {
        AreaGround area = hall("flatten", 0f, -20f);
        World world = new World(true);
        List<GroundBuilder.Made> made = crates(world, area, 16f, 12f, 10f, 14f);
        source.watch(world, a -> made);
        for (int z = -1; z <= 0; z++) {
            for (int x = -1; x <= 0; x++) {
                source.tileInput(x, z, new NavInput());
            }
        }
        Transform t = world.get(made.get(1).entity(), Transform.class);
        int[] versions = new int[9];
        for (int i = 0; i < 9; i++) {
            versions[i] = source.version(i % 3 - 1, i / 3 - 1);
        }
        int builds = 0;
        int seconds = 6;
        for (int frame = 0; frame < seconds * 60; frame++) {
            t.position.x = MathUtils.sinDeg(frame * 2f) * 6f;
            t.position.z = MathUtils.cosDeg(frame * 2f) * 6f;
            source.update(1f / 60f);
            for (int i = 0; i < 9; i++) {
                int now = source.version(i % 3 - 1, i / 3 - 1);
                builds += now != versions[i] ? 1 : 0;
                versions[i] = now;
            }
        }
        assertThat(builds).isBetween(seconds, seconds * 2 + 1);
    }

    private static void fill(NavStreamer streamer, float x) throws InterruptedException {
        for (int frame = 0; frame < 20_000; frame++) {
            streamer.update(x, 0f);
            if (streamer.complete()) {
                return;
            }
            Thread.sleep(1);
        }
        throw new AssertionError("never complete");
    }

    @Test
    void whatCannotBeSaysSo() {
        settings.tileSize = 0f;
        assertThatThrownBy(() -> new GroundNavSource(loaded.ground, settings)).hasMessageContaining("tileSize");
        assertThatThrownBy(() -> source.watchProps(new World(true))).hasMessageContaining("setProps");
        String json = HALL.formatted("flatten").replace("'nav': 'grass'", "'nav': 'gras'");
        AreaGround area = hall("flatten", 0f, -20f);
        source.setPlaces(SOLIDS, null, id -> LoadedGround.map(id, json));
        assertThat(area.plan().place()).isNotNull();
        assertThatThrownBy(() -> source.tileInput(0, 0, new NavInput())).hasMessageContaining("reeds")
                .hasMessageContaining("gras");
        source.setPlaces(SOLIDS, null, id -> null);
        assertThatThrownBy(() -> source.tileInput(0, 0, new NavInput())).hasMessageContaining("map.hall");
    }
}
