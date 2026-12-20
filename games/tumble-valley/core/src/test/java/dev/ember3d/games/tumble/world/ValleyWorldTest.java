package dev.ember3d.games.tumble.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.games.tumble.player.ValleyPlayer;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsPlaceSolids;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PlaceChecks;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The valley of F3-091: about 12 areas in three themes with the five hand-made places from every seed, the same valley
 * from the same seed, places that pass their checks wherever they are set (F3-090), and a scripted walk with physics
 * from the safe place to the boss's arena along the paths' areas, jumping where it must.
 */
class ValleyWorldTest {

    /** The places of {@code world/areas.json}. */
    static final Set<String> PLACES = Set.of("map.start", "map.steps-passage", "map.block-passage", "map.ramp-ruin",
            "map.foreman-arena");
    static final long HASHED_SEED = 7L;
    /** The valley of seed 7, as desktop makes it (F3-091 criterion 2: the phone's must be the same). */
    static final long HASH_OF_SEED_7 = 0x632f9f4032f14cccL;

    private final HeadlessValley h;
    private ValleyWorld valley;

    ValleyWorldTest() throws Exception {
        h = new HeadlessValley();
    }

    @AfterEach
    void close() {
        if (valley != null) {
            valley.dispose();
        }
        h.close();
    }

    @Test
    void everySeedMakesAboutTwelveAreasInThreeThemesWithTheFivePlaces() {
        for (long seed = 1; seed <= 40; seed++) {
            SectorLayout layout = h.data.generator().generate(seed, ValleyWorld.SECTOR_X, ValleyWorld.SECTOR_Z);
            GroundRule rule = h.data.rule(seed);
            Set<String> places = new TreeSet<>();
            Set<String> themes = new TreeSet<>();
            for (int r = 0; r < layout.roomCount(); r++) {
                AreaPlan plan = rule.plan(layout, r);
                themes.add(plan.theme().id());
                if (plan.place() != null) {
                    places.add(plan.place().rules().id);
                }
            }
            String what = "seed " + seed;
            assertThat(layout.roomCount()).as(what).isBetween(10, 14);
            assertThat(places).as(what).isEqualTo(new TreeSet<>(PLACES));
            assertThat(themes).as(what).containsExactly("forest", "quarry", "ruins");
            assertThat(layout.room(layout.safeRoom()).module().asset()).as(what).isEqualTo("map.start");
            assertThat(rule.plan(layout, layout.safeRoom()).theme().id()).as(what).isEqualTo("forest");
        }
    }

    @Test
    void theSameSeedMakesTheSameValley() {
        valley = h.valley(HASHED_SEED);
        long hash = valley.hash();
        valley.dispose();
        valley = h.valley(HASHED_SEED);

        assertThat(valley.hash()).isEqualTo(hash);
        System.out.println("hash of the valley of seed " + HASHED_SEED + ": " + Long.toHexString(hash));
        if (HASH_OF_SEED_7 != 0L) {
            assertThat(hash).as("the valley of seed 7 changed").isEqualTo(HASH_OF_SEED_7);
        }
        assertThat(ValleyWorld.hash(h.data, HASHED_SEED)).isEqualTo(hash);
        assertThat(ValleyWorld.hash(h.data, 8L)).isNotEqualTo(hash);
    }

    @Test
    void everyPlacePassesItsChecksWhereverItIsSet() {
        PlaceChecks checks = new PlaceChecks(new PhysicsPlaceSolids(h.prefabs));
        Map<String, Integer> seen = new TreeMap<>();
        for (long seed = 1; seed <= 12; seed++) {
            SectorLayout layout = h.data.generator().generate(seed, ValleyWorld.SECTOR_X, ValleyWorld.SECTOR_Z);
            GroundRule rule = h.data.rule(seed);
            for (int r = 0; r < layout.roomCount(); r++) {
                AreaPlan plan = rule.plan(layout, r);
                if (plan.place() != null) {
                    String id = plan.place().rules().id;
                    MapFile map = MapFile.read(id, h.assets.get(id, JsonValue.class), new ArrayList<>());
                    checks.require(map, AreaGround.of(rule, plan));
                    seen.merge(id, 1, Integer::sum);
                }
            }
        }
        assertThat(seen.keySet()).isEqualTo(new TreeSet<>(PLACES));
    }

    @ParameterizedTest
    @ValueSource(strings = {"map.steps-passage", "map.block-passage"})
    void eachJumpPassageIsCrossedThroughItsMiddleWithJumps(String place) {
        valley = h.valley(HASHED_SEED);
        PhysicsCharacters characters = new PhysicsCharacters(h.physics);
        h.world.addSystem(new CharacterControllerSystem(h.world, h.events, characters));
        h.addPhysics();
        SectorLayout layout = valley.layout();
        int room = -1;
        for (int r = 0; r < layout.roomCount(); r++) {
            room = layout.room(r).module().asset().equals(place) ? r : room;
        }
        ValleyRoute route = ValleyRoute.across(valley, room, 3f);
        valley.prime(route.x(0), route.z(0));
        float y = valley.ground().heightAt(route.x(0), route.z(0));
        int player = ValleyPlayer.spawn(h.world, h.prefabs, route.x(0), y, route.z(0));
        Intent intent = h.world.add(player, new Intent());
        Transform t = h.world.get(player, Transform.class);
        CharacterController c = h.world.get(player, CharacterController.class);
        RouteWalker walker = new RouteWalker(route);
        float floor = valley.rule().plan(layout, room).place().floorY();
        float highest = -Float.MAX_VALUE;
        int frames = 0;
        for (; frames < 60 * 60 && !walker.arrived(); frames++) {
            valley.update(t.position.x, t.position.z);
            walker.steer(t.position, c, intent, RouteWalker.STEP);
            h.step();
            highest = Math.max(highest, t.position.y - floor);
        }
        String what = place + ": stopped at point " + walker.point() + " of " + route.size() + " after " + frames
                + " frames, " + walker.jumps() + " jumps, at most " + highest + " m over the floor";
        System.out.println(what);
        assertThat(walker.arrived()).as(what).isTrue();
        assertThat(walker.jumps()).as(what).isPositive();
        assertThat(highest).as(what + ": it went over the blocks").isGreaterThan(1f);
    }

    @ParameterizedTest
    @ValueSource(longs = {7L, 3L, 11L})
    void aScriptedWalkGoesFromTheSafePlaceToTheArenaAlongThePaths(long seed) {
        valley = h.valley(seed);
        PhysicsCharacters characters = new PhysicsCharacters(h.physics);
        h.world.addSystem(new CharacterControllerSystem(h.world, h.events, characters));
        h.addPhysics();
        ValleyRoute route = ValleyRoute.toArena(valley);
        Vector3 at = valley.start(new Vector3());
        valley.prime(at.x, at.z);
        valley.start(at);
        int player = ValleyPlayer.spawn(h.world, h.prefabs, at.x, at.y, at.z);
        Intent intent = h.world.add(player, new Intent());
        Transform t = h.world.get(player, Transform.class);
        CharacterController c = h.world.get(player, CharacterController.class);
        RouteWalker walker = new RouteWalker(route);
        IntArray onRoute = route.rooms();
        int outside = 0;
        String firstOutside = null;
        int frames = 0;
        for (; frames < RouteWalker.MOST_FRAMES && !walker.arrived(); frames++) {
            valley.update(t.position.x, t.position.z);
            walker.steer(t.position, c, intent, RouteWalker.STEP);
            h.step();
            AreaGround area = valley.ground().areaAt(t.position.x, t.position.z);
            if (area == null || area.plan().sectorX() != ValleyWorld.SECTOR_X
                    || area.plan().sectorZ() != ValleyWorld.SECTOR_Z || !onRoute.contains(area.plan().room())) {
                outside++;
                if (firstOutside == null) {
                    firstOutside = String.format("(%.1f, %.1f, %.1f) in %s", t.position.x, t.position.y,
                            t.position.z, area == null ? "no area" : area.plan().name());
                }
            }
        }
        String what = "seed " + seed + ": stopped at point " + walker.point() + " of " + route.size() + " at "
                + String.format("(%.1f, %.1f, %.1f)", t.position.x, t.position.y, t.position.z) + " after "
                + frames + " frames, " + walker.jumps() + " jumps";
        System.out.println(what + ", worst streaming step " + valley.worstStepMillis() + " ms ("
                + valley.worstStepName() + ")");
        assertThat(walker.arrived()).as(what).isTrue();
        assertThat(outside).as(what + "; first outside the route's areas " + firstOutside).isZero();
        AreaGround last = valley.ground().areaAt(t.position.x, t.position.z);
        assertThat(last.plan().room()).as(what).isEqualTo(valley.bossRoom());
    }
}
