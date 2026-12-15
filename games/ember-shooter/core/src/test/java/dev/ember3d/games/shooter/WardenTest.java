package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Spawned;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Warden (F3-049): its fight, phases, patterns, death and reset, in the real boss room without rendering. */
class WardenTest {

    final List<WardenPhase> phases = new ArrayList<>();
    final List<BossDefeated> defeats = new ArrayList<>();
    final List<Integer> spawned = new ArrayList<>();
    HeadlessRun run;
    SectorLayout layout;
    int boss;
    final Matrix4 placement = new Matrix4();

    void world(long seed) {
        run = new HeadlessRun(seed, null);
        run.addCombat();
        run.events.on(WardenPhase.class, phases::add);
        run.events.on(BossDefeated.class, defeats::add);
        run.events.on(Spawned.class, e -> spawned.add(e.entity()));
        Health h = run.world.get(run.player, Health.class);   // outlives any pattern
        h.max = 1_000_000;
        h.current = 1_000_000;
        go(0, 0);
    }

    /** Loads a sector's boss room, with the player still in the safe room. */
    void go(int sx, int sz) {
        layout = run.generator.generate(run.state.seed(), sx, sz);
        for (int r = 0; r < layout.roomCount(); r++) {
            boss = layout.room(r).role().equals("boss") ? r : boss;
        }
        SectorLayout.Room room = layout.room(boss);
        RoomGrid.placement(layout.worldCellX(room), layout.worldCellZ(room), room.turns(), ShooterGame.CELL, placement);
    }

    Vector3 local(float x, float z) {
        return new Vector3(x, 0f, z).mul(placement);
    }

    /** Puts the player at a room-local point and runs until the room's fight has spawned. */
    void enter() {
        put(0f, 0f);
        run.streamer.prime(local(0f, 0f).x, local(0f, 0f).z);
        frames(60);
    }

    void put(float x, float z) {
        Vector3 p = local(x, z);
        run.world.get(run.player, Transform.class).teleport(p.x, 0f, p.z);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            run.frame();
        }
    }

    Health health() {
        return run.world.get(run.warden.entity(), Health.class);
    }

    Vector3 at() {
        return run.world.transforms().getWorldPosition(run.warden.entity(), new Vector3());
    }

    /** Hurts the Warden down to {@code left} health. */
    void hurtTo(int left) {
        assertThat(run.health.damage(run.warden.entity(), health().current - left, run.player, 0f, 0f, 0f)).isTrue();
    }

    // ---- criterion 1 ----

    @Test
    void theFirstBossRoomIsTheWardenAloneAndOthersAreOrdinary() {
        world(7);
        assertThat(run.warden.alive()).isFalse();
        enter();
        frames(240);
        assertThat(run.rooms.inFight()).isTrue();
        assertThat(run.warden.alive()).isTrue();
        assertThat(run.warden.health()).isEqualTo(1f);
        assertThat(health().max).isEqualTo(300);
        assertThat(spawned).containsExactly(run.warden.entity());

        world(7);
        enter();
        assertThat(at().dst(local(Warden.ENTRANCE[0], Warden.ENTRANCE[1]))).as("starts at its entrance")
                .isLessThan(1.5f);
        spawned.clear();

        world(7);
        spawned.clear();
        go(1, 0);
        enter();
        frames(240);
        assertThat(run.rooms.inFight()).isTrue();
        assertThat(run.warden.alive()).isFalse();
        assertThat(spawned).hasSizeGreaterThan(3);
    }

    // ---- criterion 2 ----

    @Test
    void phasesFollowTheHealth() {
        assertThat(Warden.phaseOf(300, 300)).isEqualTo(1);
        assertThat(Warden.phaseOf(201, 300)).isEqualTo(1);
        assertThat(Warden.phaseOf(200, 300)).isEqualTo(2);
        assertThat(Warden.phaseOf(101, 300)).isEqualTo(2);
        assertThat(Warden.phaseOf(100, 300)).isEqualTo(3);
        assertThat(Warden.phaseOf(1, 300)).isEqualTo(3);
    }

    @Test
    void aPhaseChangeShieldsForASecondAndIsPublishedOnce() {
        world(7);
        enter();
        hurtTo(196);
        assertThat(phases).containsExactly(new WardenPhase(run.warden.entity(), 2));
        assertThat(run.warden.shielded()).isTrue();
        assertThat(run.health.damage(run.warden.entity(), 50, run.player, 0f, 0f, 0f)).isFalse();
        frames(55);
        assertThat(run.warden.shielded()).isTrue();
        assertThat(run.world.get(run.warden.entity(), Intent.class).firing).isFalse();
        frames(10);
        assertThat(run.warden.shielded()).isFalse();
        assertThat(health().current).isEqualTo(196);
        hurtTo(150);
        assertThat(phases).hasSize(1);
        hurtTo(90);
        assertThat(phases).extracting(WardenPhase::phase).containsExactly(2, 3);
    }

    @Test
    void oneHitCanSkipAPhase() {
        world(7);
        enter();
        hurtTo(50);
        assertThat(phases).extracting(WardenPhase::phase).containsExactly(3);
        frames(70);
        assertThat(run.warden.phase()).isEqualTo(3);
        assertThat(run.warden.shielded()).isFalse();
    }

    // ---- criterion 3 ----

    /** Shots the Warden's weapon fired during {@code n} frames. */
    int shots(int n) {
        Weapon w = run.world.get(run.warden.entity(), Weapon.class);
        int before = w.shots;
        frames(n);
        return w.shots - before;
    }

    @Test
    void phaseOneWalksAtThePlayerFiringRings() {
        world(7);
        enter();
        float before = at().dst(local(0f, 0f));
        int most = 0;
        for (int i = 0; i < 60; i++) {
            run.frame();
            most = Math.max(most, run.projectiles.active());
        }
        assertThat(most).as("a ring's bolts, with at most one ring before it").isIn(12, 24);
        assertThat(shots(361)).isBetween(3, 4);   // one every 2 s
        Weapon w = run.world.get(run.warden.entity(), Weapon.class);
        assertThat(w.count).isEqualTo(12);
        assertThat(w.arc).isEqualTo(360f);
        assertThat(at().dst(local(0f, 0f))).isLessThan(before - 8f);
    }

    @Test
    void itReachesThePlayerRoundTheCoverAndHurtsIt() {
        for (float[] spot : new float[][] {{6f, 3f}, {0f, 0f}, {12f, 0f}, {2f, -1f}, {10f, 7f}, {-3f, 12f}, {15f, 6f}}) {
            world(7);
            enter();
            put(spot[0], spot[1]);
            Health prey = run.world.get(run.player, Health.class);
            int frames = 0;
            while (prey.current > prey.max - 1 || at().dst(local(spot[0], spot[1])) > 2.2f) {
                run.world.get(run.player, Transform.class).position.set(local(spot[0], spot[1]));   // not pushed away
                run.frame();
                assertThat(++frames).as("seconds to the player at " + spot[0] + ", " + spot[1]).isLessThan(11 * 60);
            }
        }
    }

    @Test
    void phaseTwoHoldsItsStandSpiralsAndCallsAtMostFourChasers() {
        world(7);
        enter();
        put(6f, 3f);
        frames(540);   // phase 1 has brought it to the far side of the block
        hurtTo(180);
        frames(65);
        spawned.clear();
        assertThat(shots(301)).isBetween(26, 31);   // 6 a second after the first half second
        assertThat(run.warden.livingChasers()).isEqualTo(2);
        frames(300);
        assertThat(at().dst(local(Warden.STAND[0], Warden.STAND[1]))).isLessThan(0.3f);
        frames(8 * 60);
        assertThat(run.warden.livingChasers()).isEqualTo(4);
        frames(8 * 60);
        assertThat(run.warden.livingChasers()).isEqualTo(4);
        assertThat(spawned).hasSize(4);
    }

    @Test
    void phaseThreeMixesRingsAndAimedBursts() {
        world(7);
        enter();
        hurtTo(90);
        frames(62);
        assertThat(shots(2 * 132)).isBetween(11, 13);   // two cycles of a ring and five aimed shots
        Weapon w = run.world.get(run.warden.entity(), Weapon.class);
        int rings = 0;
        int bursts = 0;
        for (int i = 0; i < 132; i++) {
            run.frame();
            rings += w.count == 12 ? 1 : 0;
            bursts += w.count == 1 && w.burst == 5 && w.speed == Warden.BURST_SPEED ? 1 : 0;
        }
        assertThat(rings).isBetween(60, 72);
        assertThat(bursts).isBetween(60, 72);
    }

    // ---- criterion 4 ----

    @Test
    void itsDeathEndsTheFight() {
        world(7);
        enter();
        hurtTo(180);
        frames(150);
        assertThat(run.warden.livingChasers()).isEqualTo(2);
        List<RoomCleared> cleared = new ArrayList<>();
        run.events.on(RoomCleared.class, cleared::add);
        int warden = run.warden.entity();
        int scrap = pickups();
        hurtTo(0);
        assertThat(defeats).containsExactly(new BossDefeated(warden, run.streamer.layout(0, 0), boss));
        assertThat(run.warden.alive()).isFalse();
        assertThat(run.warden.health()).isZero();
        assertThat(pickups()).isGreaterThan(scrap);
        frames(5);
        assertThat(run.liveHostiles()).isZero();
        assertThat(cleared).hasSize(1);
        assertThat(run.rooms.inFight()).isFalse();
        for (int d : run.world.family(Door.class).entities().toArray()) {
            assertThat(run.world.get(d, Door.class).shut).isFalse();
        }
        frames(30);
        assertThat(defeats).hasSize(1);
    }

    int pickups() {
        return run.world.family(dev.ember3d.kit.inventory.Pickup.class).entities().size;
    }

    // ---- criterion 5 ----

    @Test
    void anAbandonedFightStartsAgainAtFullHealth() {
        world(7);
        enter();
        hurtTo(180);
        frames(150);
        int first = run.warden.entity();
        run.rooms.abortFight();
        assertThat(run.warden.alive()).isFalse();
        assertThat(run.world.isAlive(first)).isFalse();
        assertThat(run.liveHostiles()).isZero();
        frames(60);   // the player still stands in the room: the fight starts again
        assertThat(run.warden.alive()).isTrue();
        assertThat(run.warden.health()).isEqualTo(1f);
        assertThat(run.warden.phase()).isEqualTo(1);
        assertThat(run.warden.shielded()).isFalse();
        assertThat(defeats).isEmpty();
    }

    // ---- criterion 6 ----

    @Test
    void aDefeatedWardenStaysDefeatedAfterALoad() {
        world(7);
        enter();
        hurtTo(0);
        frames(10);
        HeadlessRun again = new HeadlessRun(0, run.save());
        run = again;
        enter();
        frames(120);
        assertThat(again.rooms.inFight()).isFalse();
        assertThat(again.warden.alive()).isFalse();
    }

    // ---- criterion 7 ----

    @Test
    void itsEntranceAndStandAreClearInEveryTurnOfTheRoom() {
        java.util.Set<Integer> turns = new java.util.HashSet<>();
        for (long seed = 1; seed <= 12; seed++) {
            world(seed);
            enter();
            turns.add(layout.room(boss).turns());
            float r = EnemyStates.radius(run.warden.entity(), run.world);
            IntArray all = run.world.family(Collider.class, Transform.class).entities();
            for (float[] spot : new float[][] {Warden.ENTRANCE, Warden.STAND}) {
                Vector3 p = local(spot[0], spot[1]);
                float[] box = {p.x - r, p.z - r, p.x + r, p.z - r, p.x + r, p.z + r, p.x - r, p.z + r};
                for (int i = 0; i < all.size; i++) {
                    int e = all.get(i);
                    if (e == run.warden.entity() || e == run.player) {
                        continue;
                    }
                    float[] o = Collision.outline(run.world, e, new FloatArray()).toArray();
                    assertThat(Intersector.overlapConvexPolygons(box, o, null)).as("seed " + seed + " entity " + e)
                            .isFalse();
                }
            }
        }
        assertThat(turns).hasSizeGreaterThan(1);
    }

    @Test
    void theOtherSpawnersAreLeftOutOfTheFight() {
        world(7);
        enter();
        int fight = 0;
        for (int s : run.world.family(Spawner.class).entities().toArray()) {
            fight += Warden.PREFAB.equals(run.world.get(s, Spawner.class).prefab)
                    && Rooms.FIGHT.equals(run.world.get(s, Spawner.class).waitFor) ? 1 : 0;
        }
        assertThat(fight).isEqualTo(1);
    }
}
