package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.Assets;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.Theme;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.physics.Water;
import dev.ember3d.physics.WaterHit;
import dev.ember3d.scene3d.RoomGrid;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Generated ground with height-field collision (F3-078, criteria 4 and 6). */
class PhysicsGroundTest {

    static final long SEED = 42L;

    static final String AREAS = """
            { "version": 1, "areas": [
              { "id": "area.camp", "role": "safe", "size": [1, 1], "tags": ["theme:forest"],
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "-Z" }, { "cell": [0, 0], "side": "-X" } ] },
              { "id": "area.cross", "role": "normal", "size": [1, 1],
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "-Z" }, { "cell": [0, 0], "side": "-X" } ] },
              { "id": "area.bend", "role": "normal", "size": [1, 1], "weight": 2,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" } ] },
              { "id": "area.pass", "role": "normal", "size": [1, 1], "weight": 2,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "-Z" } ] },
              { "id": "area.fork", "role": "normal", "size": [1, 1], "weight": 2,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "-X" } ] },
              { "id": "area.field", "role": "normal", "size": [2, 1],
                "gates": [ { "cell": [0, 0], "side": "-X" }, { "cell": [1, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "+Z" }, { "cell": [1, 0], "side": "-Z" } ] },
              { "id": "area.basin", "role": "normal", "size": [2, 2], "tags": ["theme:quarry"],
                "gates": [ { "cell": [0, 0], "side": "-Z" }, { "cell": [1, 1], "side": "+Z" },
                           { "cell": [1, 0], "side": "+X" }, { "cell": [0, 1], "side": "-X" } ] }
            ] }
            """;
    static final String RULES = """
            { "version": 1, "grid": 6, "rooms": [12, 13],
              "modules": ["area.camp", "area.cross", "area.bend", "area.pass", "area.fork", "area.field",
                          "area.basin"] }
            """;
    static final String COLOURS = """
            "colours": { "low": "#5f8a3c", "high": "#8fb35a", "slope": "#6d6a4a", "cliff": "#5c5548",
                         "path": "#b49b6c", "shore": "#a59a72" } }""";

    final JsonReader reader = new JsonReader();
    final SectorGenerator generator = new SectorGenerator(ProcgenRules.parse(reader.parse(RULES), "rules"),
            AreaModules.parse(reader.parse(AREAS), "areas.json"));
    final Themes themes = Themes.of(
            Theme.parse("forest", reader.parse("{ \"roughness\": 0.7, \"terraceHeight\": 2.0, \"waterLevel\": -0.5, "
                    + COLOURS), "forest"),
            Theme.parse("quarry", reader.parse("{ \"roughness\": 0.8, \"terraceHeight\": 2.5, \"waterLevel\": -1.0, "
                    + COLOURS), "quarry"),
            Theme.parse("ruins", reader.parse("{ \"roughness\": 0.5, \"terraceHeight\": 3.0, \"waterLevel\": 0.0, "
                    + COLOURS), "ruins"));
    final dev.ember3d.kit.procgen.Ground ground = new dev.ember3d.kit.procgen.Ground();

    /** Assets that take made models and draw nothing. */
    static Assets modelSink() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> {
                    if (method.getName().endsWith("Model") || method.getName().equals("unload")) {
                        return null;
                    }
                    throw new AssertionError(method.getName());
                });
    }

    /** Builds every area of the sector into {@code g}'s world. */
    SectorLayout build(Ground g, int sx, int sz) {
        GroundBuilder builder = new GroundBuilder(modelSink(), new GroundRule(SEED, themes), ground,
                new PhysicsGround(g.physics), null);
        SectorLayout layout = generator.generate(SEED, sx, sz);
        for (int r = 0; r < layout.roomCount(); r++) {
            SectorLayout.Room room = layout.room(r);
            builder.buildRoom(g.world, layout, room, RoomGrid.placement(layout.worldCellX(room),
                    layout.worldCellZ(room), room.turns(), GroundRule.CELL_SIZE, new Matrix4()), new IntArray());
        }
        return layout;
    }

    @Test
    void theHeightQueryAgreesWithARayDownOnTheCollisionToJoltsPrecision() {
        try (Ground g = new Ground()) {
            SectorLayout layout = build(g, 0, 0);
            Random random = new Random(7);
            CastHit hit = new CastHit();
            Vector3 down = new Vector3(0f, -1f, 0f);
            int points = 0;
            double worst = 0;
            double worstWalkable = 0;
            int steep = 0;
            int over = 0;
            while (points < 1_000) {
                SectorLayout.Room room = layout.room(random.nextInt(layout.roomCount()));
                float x = layout.worldCellX(room) * 32f + (random.nextFloat() - 0.5f) * 31.9f;
                float z = layout.worldCellZ(room) * 32f + (random.nextFloat() - 0.5f) * 31.9f;
                float h = ground.heightAt(x, z);
                assertThat(g.physics.raycast(new Vector3(x, 50f, z), down, 100f, ~0, hit)).isTrue();
                double off = Math.abs(hit.point.y - h);
                AreaGround a = ground.areaAt(x, z);
                int sx = Math.round((x - a.minX()) / 0.5f);
                int sz = Math.round((z - a.minZ()) / 0.5f);
                float slope = 0;
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int ix = Math.max(0, Math.min(a.samplesX() - 1, sx + dx));
                        int iz = Math.max(0, Math.min(a.samplesZ() - 1, sz + dz));
                        slope = Math.max(slope, a.slopeDegrees(ix, iz));
                    }
                }
                if (slope < 45f) {
                    worstWalkable = Math.max(worstWalkable, off);
                } else {
                    steep++;
                }
                if (off > 0.001) {
                    over++;
                }
                worst = Math.max(worst, off);
                points++;
            }
            // Jolt keeps 8 bits a height per block of 2 x 2 cells: a block of a cliff 2.7 m high has steps of 1 cm
            assertThat(worstWalkable).as("worst difference on walkable ground, metres").isLessThanOrEqualTo(0.002);
            assertThat(worst).as("worst difference, metres").isLessThanOrEqualTo(0.01);
            assertThat(steep).as("points beside a slope of 45 degrees or more").isGreaterThan(100);
            assertThat(over).as("points more than 1 mm off").isLessThan(400);
        }
    }

    @Test
    void aCapsuleWalksEveryPathOfATwelveAreaSectorWithoutAJump() {
        try (Ground g = new Ground()) {
            SectorLayout layout = build(g, 0, 0);
            assertThat(layout.roomCount()).isGreaterThanOrEqualTo(12);
            List<float[]> route = route(layout);
            AreaGround start = ground.areaAt(route.get(0)[0], route.get(0)[1]);
            int hero = g.hero(route.get(0)[0], ground.heightAt(route.get(0)[0], route.get(0)[1]) + 0.05f,
                    route.get(0)[1]);
            g.seconds(0.5f);
            int reached = 0;
            int steps = 0;
            float walked = 0f;
            for (float[] to : route) {
                float budget = 0f;
                float limit = (float) Math.hypot(to[0] - g.pos(hero).x, to[1] - g.pos(hero).z) / 3f + 3f;
                while (true) {
                    Vector3 at = g.pos(hero);
                    float dx = to[0] - at.x;
                    float dz = to[1] - at.z;
                    float distance = (float) Math.hypot(dx, dz);
                    if (distance < 0.6f) {
                        break;
                    }
                    assertThat(budget).as("time to reach %.1f, %.1f from %s (start %s)", to[0], to[1], at,
                            start.plan().name()).isLessThan(limit);
                    g.walk(hero, dx / distance, dz / distance);
                    Vector3 before = g.pos(hero).cpy();
                    g.step();
                    steps++;
                    walked += before.dst(g.pos(hero));
                    budget += Ground.STEP;
                    float floor = ground.heightAt(at.x, at.z);
                    assertThat(at.y).as("feet over the ground at %s", at).isGreaterThan(floor - 0.3f);
                }
                reached++;
            }
            assertThat(reached).isEqualTo(route.size());
            assertThat(walked).as("metres walked (937 when written)").isGreaterThan(800f);
            assertThat(steps).isGreaterThan(9_000);
            assertThat(g.sent(dev.ember3d.kit.character.Jumped.class)).isEmpty();
        }
    }

    /**
     * Waypoints that go through every connection of the sector there and back, depth first from the safe room: hub,
     * the gate's inner end, the gate, the other side's inner end, its hub.
     */
    List<float[]> route(SectorLayout layout) {
        GroundRule rule = new GroundRule(SEED, themes);
        List<AreaPlan> plans = new ArrayList<>();
        for (int r = 0; r < layout.roomCount(); r++) {
            plans.add(rule.plan(layout, r));
        }
        List<float[]> route = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        visit(layout, plans, layout.safeRoom(), seen, route);
        assertThat(seen).hasSize(layout.roomCount());
        return route;
    }

    private void visit(SectorLayout layout, List<AreaPlan> plans, int room, Set<Integer> seen, List<float[]> route) {
        seen.add(room);
        AreaPlan here = plans.get(room);
        route.add(new float[] {here.hubXMm() / 1000f, here.hubZMm() / 1000f});
        for (SectorLayout.Connection c : layout.connections()) {
            int other = c.roomA() == room ? c.roomB() : c.roomB() == room ? c.roomA() : -1;
            if (other < 0 || seen.contains(other)) {
                continue;
            }
            AreaPlan.Gate out = gateTo(here, plans.get(other));
            AreaPlan there = plans.get(other);
            AreaPlan.Gate in = gateTo(there, here);
            add(route, out, 4f);
            add(route, out, 0f);
            add(route, in, 4f);
            visit(layout, plans, other, seen, route);
            add(route, in, 4f);
            add(route, in, 0f);
            add(route, out, 4f);
            route.add(new float[] {here.hubXMm() / 1000f, here.hubZMm() / 1000f});
        }
    }

    private static void add(List<float[]> route, AreaPlan.Gate gate, float inward) {
        route.add(new float[] {gate.xMm() / 1000f - RoomGrid.stepX(gate.side()) * inward,
                gate.zMm() / 1000f - RoomGrid.stepZ(gate.side()) * inward});
    }

    /** The gate of {@code from} on the edge it shares with {@code to}. */
    private static AreaPlan.Gate gateTo(AreaPlan from, AreaPlan to) {
        for (AreaPlan.Gate g : from.gates()) {
            for (AreaPlan.Gate h : to.gates()) {
                if (g.xMm() == h.xMm() && g.zMm() == h.zMm()) {
                    return g;
                }
            }
        }
        throw new AssertionError("no gate between " + from.name() + " and " + to.name());
    }

    @Test
    void anAreaWithGroundBelowItsLevelHasOneWaterOverAllOfIt() {
        try (Ground g = new Ground()) {
            SectorLayout layout = build(g, 0, 0);
            g.step();
            WaterHit hit = new WaterHit();
            int wet = 0;
            for (int r = 0; r < layout.roomCount(); r++) {
                SectorLayout.Room room = layout.room(r);
                AreaGround area = ground.areaAt(layout.worldCellX(room) * 32f, layout.worldCellZ(room) * 32f);
                float level = area.plan().theme().waterLevel();
                for (int z = 1; z < area.samplesZ() - 1; z += 3) {
                    for (int x = 1; x < area.samplesX() - 1; x += 3) {
                        float wx = area.minX() + x * GroundRule.SAMPLE_SPACING;
                        float wz = area.minZ() + z * GroundRule.SAMPLE_SPACING;
                        float h = area.height(x, z);
                        boolean found = g.physics.waterAt(wx, h, wz, hit);
                        assertThat(found).as("%s at %d, %d", area.plan().name(), x, z).isEqualTo(area.underWater(x, z));
                        if (found) {
                            assertThat(hit.level).isCloseTo(level, within(1e-4f));
                            assertThat(hit.depth).isCloseTo(level - h, within(1e-4f));
                            wet++;
                        }
                    }
                }
            }
            assertThat(wet).isPositive();
        }
    }

    @Test
    void everyQuarterOfACellGetsItsOwnHeightFieldOneAStep() {
        try (Ground g = new Ground()) {
            IntArray bodies = new IntArray();
            SectorLayout layout = generator.generate(SEED, 0, 0);
            GroundBuilder builder = new GroundBuilder(modelSink(), new GroundRule(SEED, themes), ground,
                    new PhysicsGround(g.physics), null);
            int big = -1;
            for (int r = 0; r < layout.roomCount() && big < 0; r++) {
                big = layout.room(r).module().width() * layout.room(r).module().depth() > 1 ? r : -1;
            }
            assertThat(big).isNotNegative();
            SectorLayout.Room room = layout.room(big);
            builder.buildRoom(g.world, layout, room, RoomGrid.placement(layout.worldCellX(room),
                    layout.worldCellZ(room), room.turns(), 32f, new Matrix4()), bodies);

            int pieces = room.module().width() * room.module().depth() * 4;
            assertThat(new PhysicsGround(g.physics).pieces(ground.areaAt(layout.worldCellX(room) * 32f,
                    layout.worldCellZ(room) * 32f))).as("and one for the water (F3-082)").isEqualTo(pieces + 1);
            int water = g.world.has(bodies.get(pieces), Water.class) ? 1 : 0;
            assertThat(bodies.size).as("one body a quarter cell, the water if any and the ground's entity")
                    .isEqualTo(pieces + water + 1);
            for (int i = 0; i < pieces; i++) {
                RigidBody body = g.world.get(bodies.get(i), RigidBody.class);
                assertThat(body.shape).isEqualTo(RigidBody.Shape.HEIGHT_FIELD);
                assertThat(body.type).isEqualTo(RigidBody.Type.STATIC);
                assertThat(g.physics.hasBody(bodies.get(i))).isTrue();
            }
        }
    }
}
