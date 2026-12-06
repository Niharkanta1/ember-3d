package dev.ember3d.demo.arena;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The three archetypes (F3-033) in the arena without rendering: the demo's prefabs, states and systems, the player
 * standing at the start. Each enemy comes in through a gate, alerted as the scene does it.
 */
class EnemyStatesTest {

    final ArenaWorld arena = new ArenaWorld().systems();
    final List<Damaged> hits = new ArrayList<>();
    final int player;

    EnemyStatesTest() {
        player = arena.spawn("prefab.player", ArenaLayout.START_X, ArenaLayout.START_Z);
        Health h = arena.world.get(player, Health.class);
        h.max = 1_000;
        h.current = 1_000;
        arena.events.onGlobal(Damaged.class, hits::add);
    }

    int enemy(int archetype, int gate) {
        int e = arena.spawn(Waves.ARCHETYPES[archetype], ArenaLayout.GATES[gate * 2], ArenaLayout.GATES[gate * 2 + 1]);
        EnemyStates.alert(arena.world, e, player);
        return e;
    }

    long hitsBy(int source) {
        return hits.stream().filter(d -> d.source() == source && d.target() == player).count();
    }

    float distanceToPlayer(int e) {
        Transform a = arena.world.get(e, Transform.class);
        Transform b = arena.world.get(player, Transform.class);
        return (float) Math.hypot(a.position.x - b.position.x, a.position.z - b.position.z);
    }

    @Test
    void aChaserComesAroundThePillarAndHitsOnContactEveryEightTenthsOfASecond() {
        int chaser = enemy(Waves.CHASER, 0);   // the south gate: the pillar at (0, -5) hides the player

        arena.frames(6 * 60);

        assertThat(arena.world.get(chaser, Brain.class).state).isEqualTo("chase");
        assertThat(distanceToPlayer(chaser)).isLessThan(1.5f);
        long first = hitsBy(chaser);
        assertThat(first).isGreaterThan(0);
        arena.frames(4 * 60);
        // 4 s of contact: about five hits (one every 0.8 s), never more
        assertThat(hitsBy(chaser) - first).isBetween(3L, (long) (4f / EnemyStates.CONTACT_SECONDS) + 1);
    }

    @Test
    void aChaserReachesAPlayerPressedAgainstCover() {
        // touching the pillar at (0, -5): inside the grid's clearance, so the player's own cell is blocked
        arena.world.get(player, Transform.class).teleport(0f, 0f, -5f + 0.5f + EnemyStates.radius(player, arena.world));
        assertThat(arena.grid.isWalkable(arena.grid.cellX(0f), arena.grid.cellZ(-4.1f))).isFalse();
        int chaser = enemy(Waves.CHASER, 3);   // the east gate

        arena.frames(6 * 60);

        assertThat(distanceToPlayer(chaser)).isLessThan(1.5f);
        assertThat(hitsBy(chaser)).isGreaterThan(0);
    }

    @Test
    void anUnalertedEnemyBehindThePillarWaits() {
        int chaser = arena.spawn("prefab.chaser", ArenaLayout.GATES[0], ArenaLayout.GATES[1]);

        arena.frames(3 * 60);

        assertThat(arena.world.get(chaser, Brain.class).state).isEqualTo("idle chaser");
        assertThat(distanceToPlayer(chaser)).isGreaterThan(10f);
    }

    @Test
    void aShooterStopsAtItsDistanceAndFiresBurstsOfThree() {
        int shooter = enemy(Waves.SHOOTER, 3);   // the east gate

        arena.frames(12 * 60);

        assertThat(arena.world.get(shooter, Brain.class).state).isEqualTo("shoot");
        assertThat(distanceToPlayer(shooter)).isBetween(4.5f, 7.5f);
        Weapon w = arena.world.get(shooter, Weapon.class);
        assertThat(w.shots).isGreaterThanOrEqualTo(6);
        assertThat(hitsBy(shooter)).isGreaterThan(0);
    }

    @Test
    void aSpreaderStandsAtItsGateAndFiresRingsOfEight() {
        int spreader = enemy(Waves.SPREADER, 2);   // the west gate
        Transform t = arena.world.get(spreader, Transform.class);
        float x = t.position.x;
        float z = t.position.z;

        arena.frames(5 * 60);

        assertThat(arena.world.get(spreader, Brain.class).state).isEqualTo("spread");
        assertThat(Math.hypot(t.position.x - x, t.position.z - z)).isLessThan(0.2);
        Weapon w = arena.world.get(spreader, Weapon.class);
        assertThat(w.count).isEqualTo(8);
        assertThat(w.shots).isBetween(3, 4);   // one ring every 1.5 s
    }

    @Test
    void thePlayersShotsKillAChaserInTwoHits() {
        int chaser = arena.spawn("prefab.chaser", 3f, 3f);
        arena.world.remove(chaser, Brain.class);   // stands still
        Intent in = arena.world.get(player, Intent.class);
        in.aimX = 3f;
        in.aimZ = 3f;
        in.firing = true;

        arena.frames(2 * 60);

        assertThat(arena.world.get(chaser, Health.class).dead).isTrue();
        assertThat(hits.stream().filter(d -> d.target() == chaser).count()).isEqualTo(2);
        assertThat(arena.world.get(player, Weapon.class).shots).isGreaterThan(2);
    }
}
