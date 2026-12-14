package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.inventory.ItemStack;
import dev.ember3d.kit.inventory.LootDrop;
import dev.ember3d.kit.inventory.Pickup;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The game's loot (F3-046): its data parses, enemies drop scrap the player collects, props drop the same twice. */
class ShooterLootTest {

    @Test
    void theGamesItemsAndTablesParse() {
        HeadlessRun run = new HeadlessRun(3, null);
        assertThat(run.loot.items.get(ShooterLoot.SCRAP).hasTag("currency")).isTrue();
        for (String table : new String[] {"chaser", "shooter", "crate"}) {
            assertThat(run.loot.tables.contains(table)).as(table).isTrue();
        }
        for (String prefab : new String[] {"prefab.chaser", "prefab.shooter", "prefab.spreader", "prefab.crate",
            "prefab.barrel"}) {
            int e = run.prefabs.spawn(run.world, prefab, 0f, -50f, 0f);
            assertThat(run.loot.tables.contains(run.world.get(e, LootDrop.class).table)).as(prefab).isTrue();
        }
    }

    @Test
    void aKilledChaserDropsScrapThePlayerCollects() {
        HeadlessRun run = new HeadlessRun(3, null);
        run.frame();
        Transform p = run.world.get(run.player, Transform.class);
        int chaser = run.prefabs.spawn(run.world, "prefab.chaser", p.position.x + 2f, 0f, p.position.z);
        run.world.remove(chaser, dev.ember3d.kit.ai.Brain.class);
        run.health.kill(chaser, run.player);
        assertThat(scrapPickups(run)).isEqualTo(1);
        for (int i = 0; i < 60; i++) {
            run.frame();
        }
        assertThat(ShooterLoot.scrap(run.world, run.player)).isEqualTo(1);
        assertThat(scrapPickups(run)).isZero();
    }

    /** Scrap on the ground (a treasure room's rack weapon is a pickup too). */
    static int scrapPickups(HeadlessRun run) {
        int n = 0;
        var all = run.world.family(Pickup.class).entities();
        for (int i = 0; i < all.size; i++) {
            n += run.world.get(all.get(i), Pickup.class).item.equals(ShooterLoot.SCRAP) ? 1 : 0;
        }
        return n;
    }

    @Test
    void aDroppedHeartHealsAndIsNotKept() {
        HeadlessRun run = new HeadlessRun(3, null);
        run.frame();
        Health h = run.world.get(run.player, Health.class);
        h.current = 2;
        Transform p = run.world.get(run.player, Transform.class);
        int heart = run.prefabs.spawn(run.world, "prefab.heart.drop", p.position.x + 1f, 0.4f, p.position.z);
        run.world.get(heart, Pickup.class).item = "heart";
        for (int i = 0; i < 30; i++) {
            run.frame();
        }
        assertThat(h.current).isEqualTo(2 + ShooterLoot.HEART_HEAL);
        assertThat(run.inventory().count("heart")).isZero();
    }

    @Test
    void aPropsSeedGivesTheSameLootEveryTime() {
        HeadlessRun run = new HeadlessRun(3, null);
        long seed = ShooterLoot.propSeed(0x7b7f612546a9f635L, 4, 2);
        assertThat(seed).isEqualTo(ShooterLoot.propSeed(0x7b7f612546a9f635L, 4, 2))
                .isNotEqualTo(ShooterLoot.propSeed(0x7b7f612546a9f635L, 4, 3));
        List<ItemStack> a = new ArrayList<>();
        List<ItemStack> b = new ArrayList<>();
        for (int node = 0; node < 40; node++) {
            run.loot.tables.roll("crate", new RandomXS128(ShooterLoot.propSeed(1L, 0, node)), a);
            run.loot.tables.roll("crate", new RandomXS128(ShooterLoot.propSeed(1L, 0, node)), b);
        }
        assertThat(a).isEqualTo(b).isNotEmpty();
        // the props loaded with the first rooms got their seeds
        long seeded = 0;
        var drops = run.world.family(LootDrop.class).entities();
        for (int i = 0; i < drops.size; i++) {
            seeded += run.world.get(drops.get(i), LootDrop.class).seed != 0L ? 1 : 0;
        }
        assertThat(seeded).as("props in the loaded rooms").isEqualTo(drops.size);
        assertThat(World.NONE).isNotEqualTo(run.player);
    }
}
