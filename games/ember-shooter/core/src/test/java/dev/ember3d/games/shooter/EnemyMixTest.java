package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.inventory.ItemStack;
import dev.ember3d.kit.inventory.LootDrop;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.kit.procgen.SectorLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Enemies by depth, the variants and what a sector's enemies are worth (F3-053). */
class EnemyMixTest {

    static final Set<String> ARCHETYPES = Set.of("prefab.chaser", "prefab.shooter", "prefab.spreader");
    static final Set<String> VARIANTS = Set.of("prefab.brute", "prefab.gunner", "prefab.spinner");

    /** A room's fight spawners as it loaded: the prefab and the total of each. */
    record Spawn(String prefab, int total) {
    }

    /** Loads every room of sector (0, 0) and collects its fight spawners, by room. */
    static Map<Integer, List<Spawn>> spawns(HeadlessRun run) {
        Map<Integer, List<Spawn>> out = new HashMap<>();
        run.events.on(RoomLoaded.class, e -> {
            if (e.layout().sectorX() != 0 || e.layout().sectorZ() != 0) {
                return;
            }
            List<Spawn> list = new ArrayList<>();
            for (int i = 0; i < e.entities().size; i++) {
                int entity = e.entities().get(i);
                Spawner s = run.world.isAlive(entity) ? run.world.get(entity, Spawner.class) : null;
                if (s != null && Rooms.FIGHT.equals(s.waitFor)) {
                    list.add(new Spawn(s.prefab, s.total));
                }
            }
            out.put(e.room(), list);
        });
        SectorLayout l = run.generator.generate(run.state.seed(), 0, 0);
        run.streamer.prime(5000f, 5000f);   // the rooms around the start load again
        out.clear();
        for (int r = 0; r < l.roomCount(); r++) {
            Vector3 at = WorldWalk.middle(l, r, ShooterGame.CELL, new Vector3());
            run.streamer.prime(at.x, at.z);
        }
        assertThat(out).hasSize(l.roomCount());
        return out;
    }

    @Test
    void variantsComeFromDepthThreeAndARoomIsTheSameEveryTime() {
        Set<String> deep = new HashSet<>();
        for (long seed = 1; seed <= 25; seed++) {
            HeadlessRun run = new HeadlessRun(seed, null);
            SectorLayout l = run.generator.generate(seed, 0, 0);
            Map<Integer, List<Spawn>> first = spawns(run);
            assertThat(spawns(new HeadlessRun(seed, null))).as("seed " + seed).isEqualTo(first);
            first.forEach((room, list) -> {
                if (l.room(room).role().equals("boss")) {
                    assertThat(list).containsExactly(new Spawn(Warden.PREFAB, 1));
                    return;
                }
                for (Spawn s : list) {
                    if (l.room(room).depth() < 3) {
                        assertThat(ARCHETYPES).contains(s.prefab());
                    } else {
                        deep.add(s.prefab());
                    }
                    assertThat(s.total()).isEqualTo(EnemyMix.nextToBoss(l, room) ? EnemyMix.LAST_WAVES : 1);
                }
            });
        }
        assertThat(deep).containsAll(ARCHETYPES).containsAll(VARIANTS);
    }

    @Test
    void theVariantsDifferAsDesigned() {
        HeadlessRun run = new HeadlessRun(3, null);
        Map<String, Integer> e = new HashMap<>();
        for (Set<String> set : List.of(ARCHETYPES, VARIANTS)) {
            for (String prefab : set) {
                e.put(prefab, run.prefabs.spawn(run.world, prefab, 0f, -50f, 0f));
            }
        }
        int chaser = e.get("prefab.chaser");
        int brute = e.get("prefab.brute");
        assertThat(run.world.get(brute, Transform.class).scale.x / run.world.get(chaser, Transform.class).scale.x)
                .isBetween(1.39f, 1.41f);
        assertThat(run.world.get(brute, Health.class).max).isEqualTo(4);
        CharacterMotor m = run.world.get(brute, CharacterMotor.class);
        assertThat(m.speed / run.world.get(chaser, CharacterMotor.class).speed).isBetween(0.69f, 0.71f);
        assertThat(m.knockbackScale).isEqualTo(0.3f);
        assertThat(run.world.get(e.get("prefab.gunner"), Weapon.class).burst)
                .isGreaterThan(run.world.get(e.get("prefab.shooter"), Weapon.class).burst);
        assertThat(run.world.get(e.get("prefab.spinner"), Weapon.class).rate)
                .isGreaterThan(run.world.get(e.get("prefab.spreader"), Weapon.class).rate);
        List<ItemStack> drop = new ArrayList<>();
        for (String v : VARIANTS) {
            run.loot.tables.roll(run.world.get(e.get(v), LootDrop.class).table, new RandomXS128(1), drop);
            assertThat(drop).as(v).containsExactly(new ItemStack(ShooterLoot.SCRAP, 3));
            drop.clear();
        }
    }

    @Test
    void aBruteWalksUpAndHitsForTwoAChaserForOne() {
        for (String prefab : new String[] {"prefab.brute", "prefab.chaser"}) {
            HeadlessRun run = new HeadlessRun(3, null);
            run.addThinkingCombat();
            List<Integer> hits = new ArrayList<>();
            run.events.on(Damaged.class, e -> hits.add(e.amount()));
            run.frame();
            Vector3 p = run.world.get(run.player, Transform.class).position;
            run.prefabs.spawn(run.world, prefab, p.x, 0f, p.z + 3f);
            for (int i = 0; i < 180 && hits.isEmpty(); i++) {
                run.frame();
            }
            assertThat(hits).as(prefab).containsExactly(prefab.equals("prefab.brute") ? 2 : 1);
        }
    }

    /** The workbench asks 10 scrap, then 15: the enemies before the Warden pay for both in every world. */
    @Test
    void aSectorPaysForAtLeastTwoUpgradesBeforeTheWarden() {
        int least = Integer.MAX_VALUE;
        int most = 0;
        long sum = 0;
        int seeds = 60;
        for (long seed = 1; seed <= seeds; seed++) {
            HeadlessRun run = new HeadlessRun(seed, null);
            RandomXS128 random = new RandomXS128(seed);
            int scrap = 0;
            for (List<Spawn> room : spawns(run).values()) {
                for (Spawn s : room) {
                    if (s.prefab().equals(Warden.PREFAB)) {
                        continue;
                    }
                    int e = run.prefabs.spawn(run.world, s.prefab(), 0f, -50f, 0f);
                    List<ItemStack> drop = new ArrayList<>();
                    for (int i = 0; i < s.total(); i++) {
                        run.loot.tables.roll(run.world.get(e, LootDrop.class).table, random, drop);
                    }
                    for (ItemStack d : drop) {
                        scrap += d.count();
                    }
                }
            }
            least = Math.min(least, scrap);
            most = Math.max(most, scrap);
            sum += scrap;
        }
        assertThat(least).as("least; average " + sum / seeds + ", most " + most).isGreaterThanOrEqualTo(25);
    }

    @Test
    void aBadTableFailsWithItsName() {
        for (String bad : new String[] {"{}", "{depths: []}", "{depths: [{from: 1}]}",
            "{depths: [{from: 1, enemies: {a: 0}}]}", "{depths: [{from: 2, enemies: {a: 1}}, {from: 1, enemies: {a: 1}}]}"}) {
            JsonValue json = new JsonReader().parse(bad);
            assertThatThrownBy(() -> EnemyMix.parse(json, "world.enemies")).as(bad)
                    .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("world.enemies");
        }
    }
}
