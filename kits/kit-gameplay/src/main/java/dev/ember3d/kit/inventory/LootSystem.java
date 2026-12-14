package dev.ember3d.kit.inventory;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.Died;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Spawns loot (F3-046): rolls a {@link LootDrop}'s table when its entity dies ({@link Died}), opens
 * {@link Container}s, and drops a table's items as {@link Pickup}s from each item's prefab, split by its
 * {@code perPickup} and scattered on a ring around the point. Dispose it with the scene (it listens to {@link Died}).
 */
@PublicApi
public final class LootSystem implements Disposable {

    private static final Log LOG = Log.get("inventory");

    private final World world;
    private final EventBus events;
    private final PrefabLibrary prefabs;
    private final ItemCatalog catalog;
    private final LootTables tables;
    private final RandomXS128 random;
    private final RandomXS128 seeded = new RandomXS128();
    private final List<ItemStack> rolled = new ArrayList<>();
    private final Set<String> reported = new HashSet<>();
    private final Vector3 at = new Vector3();
    private final Subscription died;

    /** @param seed seeds the random used by drops and containers whose own seed is 0 */
    public LootSystem(World world, EventBus events, PrefabLibrary prefabs, ItemCatalog catalog, LootTables tables,
            long seed) {
        this.world = world;
        this.events = events;
        this.prefabs = prefabs;
        this.catalog = catalog;
        this.tables = tables;
        this.random = new RandomXS128(seed == 0L ? 1L : seed);
        this.died = events.on(Died.class, this::died);
    }

    private void died(Died e) {
        if (!world.isAlive(e.entity())) {
            return;
        }
        LootDrop drop = world.get(e.entity(), LootDrop.class);
        if (drop == null || drop.table.isEmpty() || !known(drop.table)) {
            return;
        }
        world.transforms().getWorldPosition(e.entity(), at);
        drop(drop.table, randomFor(drop.seed), at.x, at.y + drop.height, at.z, drop.scatter);
    }

    /**
     * Opens a container once: rolls its table and spawns the pickups around it, then publishes
     * {@link ContainerOpened}.
     *
     * @return false when it is not a container, already opened, or its table is unknown
     */
    public boolean open(int container) {
        Container c = world.isAlive(container) ? world.get(container, Container.class) : null;
        if (c == null || c.opened || !known(c.table)) {
            return false;
        }
        c.opened = true;
        world.transforms().getWorldPosition(container, at);
        drop(c.table, randomFor(c.seed), at.x, at.y + c.height, at.z, c.scatter);
        events.publish(new ContainerOpened(container));
        return true;
    }

    /**
     * Rolls {@code table} and spawns its items as pickups scattered within {@code scatter} metres of the point.
     *
     * @return the number of pickups spawned
     */
    public int drop(String table, RandomXS128 random, float x, float y, float z, float scatter) {
        rolled.clear();
        tables.roll(table, random, rolled);
        int pieces = 0;
        for (ItemStack s : rolled) {
            int per = catalog.get(s.item()).perPickup();
            pieces += per == 0 ? 1 : (s.count() + per - 1) / per;
        }
        int spawned = 0;
        float turn = random.nextFloat() * MathUtils.PI2;
        for (ItemStack s : rolled) {
            ItemDef def = catalog.get(s.item());
            int left = s.count();
            while (left > 0) {
                int count = def.perPickup() == 0 ? left : Math.min(left, def.perPickup());
                left -= count;
                float angle = turn + MathUtils.PI2 * spawned / Math.max(1, pieces);
                float r = pieces == 1 ? 0f : scatter * (0.5f + 0.5f * random.nextFloat());
                int e = prefabs.spawn(world, def.prefab(), x + MathUtils.cos(angle) * r, y,
                        z + MathUtils.sin(angle) * r);
                Pickup p = world.get(e, Pickup.class);
                if (p == null) {
                    p = world.add(e, new Pickup());
                }
                p.item = def.id();
                p.count = count;
                spawned++;
            }
        }
        return spawned;
    }

    private RandomXS128 randomFor(long seed) {
        if (seed == 0L) {
            return random;
        }
        seeded.setSeed(seed);
        return seeded;
    }

    private boolean known(String table) {
        if (tables.contains(table)) {
            return true;
        }
        if (reported.add(table)) {
            LOG.warn("Unknown loot table " + table + ": nothing drops");
        }
        return false;
    }

    @Override
    public void dispose() {
        died.cancel();
    }
}
