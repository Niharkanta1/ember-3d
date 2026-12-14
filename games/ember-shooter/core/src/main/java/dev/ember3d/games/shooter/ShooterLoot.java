package dev.ember3d.games.shooter;

import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemCatalog;
import dev.ember3d.kit.inventory.ItemTaken;
import dev.ember3d.kit.inventory.LootDrop;
import dev.ember3d.kit.inventory.LootSystem;
import dev.ember3d.kit.inventory.LootTables;
import dev.ember3d.kit.inventory.PickupSystem;
import dev.ember3d.kit.procgen.RoomLoaded;
import java.util.ArrayList;
import java.util.List;

/**
 * The game's items and loot (F3-046): scrap from enemies, crates and barrels, and dropped hearts that heal when
 * taken. A prop's drop is seeded from its sector, room and node, so it is the same after a reload; enemies' drops use
 * the run's random.
 */
final class ShooterLoot implements Disposable {

    static final String SCRAP = "scrap";
    static final String HEAL_TAG = "heal";
    /** Health a dropped heart gives back. */
    static final int HEART_HEAL = 2;

    final ItemCatalog items;
    final LootTables tables;
    final LootSystem drops;
    private final World world;
    private final HealthSystem health;
    private final List<Subscription> subscriptions = new ArrayList<>();

    ShooterLoot(World world, EventBus events, PrefabLibrary prefabs, Assets assets, HealthSystem health, long seed) {
        this.world = world;
        this.health = health;
        items = ItemCatalog.parse(assets.get("world.items", JsonValue.class), "world.items");
        tables = LootTables.parse(assets.get("world.loot", JsonValue.class), "world.loot", items);
        world.addSystem(new PickupSystem(world, events, items));
        drops = new LootSystem(world, events, prefabs, items, tables, seed);
        subscriptions.add(events.on(RoomLoaded.class, this::seedProps));
        subscriptions.add(events.on(ItemTaken.class, this::taken));
    }

    /** A room's props drop the same loot every time the room loads. */
    private void seedProps(RoomLoaded e) {
        for (int i = 0; i < e.entities().size; i++) {
            int entity = e.entities().get(i);
            LootDrop drop = world.isAlive(entity) ? world.get(entity, LootDrop.class) : null;
            if (drop != null) {
                drop.seed = propSeed(e.layout().hash(), e.room(), i);
            }
        }
    }

    static long propSeed(long sectorHash, int room, int node) {
        long s = sectorHash ^ (room + 1) * 0x9E3779B97F4A7C15L ^ (node + 1) * 0xC2B2AE3D27D4EB4FL;
        return s == 0L ? 1L : s;
    }

    /** Hearts are used at once: they heal and are not kept. */
    private void taken(ItemTaken e) {
        if (items.get(e.item()).hasTag(HEAL_TAG)) {
            health.heal(e.taker(), HEART_HEAL * e.count());
            world.get(e.taker(), Inventory.class).remove(e.item(), e.count());
        }
    }

    static int scrap(World world, int player) {
        return world.get(player, Inventory.class).count(SCRAP);
    }

    @Override
    public void dispose() {
        drops.dispose();
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
    }
}
