package dev.ember3d.games.tumble.item;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.inventory.ItemTaken;
import dev.ember3d.kit.inventory.LootSystem;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What clearing an area leaves at the salvager's feet (F3-093): the {@link #CLEARED_TABLE} loot, each weapon not yet
 * found whose depth the area reaches, and the gate key once {@link ItemKind#afterClears()} areas are cleared. A weapon
 * or the key counts as found when it is taken (the flag {@code valley.found.<item>}, saved with the world), so one
 * left behind comes again with the next cleared area.
 */
public final class AreaRewards {

    public static final String CLEARED_TABLE = "loot.area-cleared";
    public static final String FOUND_PREFIX = "valley.found.";
    /** How far from the salvager the found things lie, metres. */
    private static final float SPREAD = 1.6f;

    private final World world;
    private final PrefabLibrary prefabs;
    private final WorldFlags flags;
    private final TumbleItems items;
    private final LootSystem loot;
    private final ValleyWorld valley;
    private final Map<String, Integer> finds;
    private final List<Subscription> subscriptions = new ArrayList<>(2);
    private final RandomXS128 random = new RandomXS128(7L);
    private final Vector3 at = new Vector3();
    private int player = World.NONE;
    private int rewards;

    /**
     * @param finds the weapons' items and the area depth from which each is found, in the order they are given
     */
    public AreaRewards(World world, EventBus events, PrefabLibrary prefabs, WorldFlags flags, TumbleItems items,
            LootSystem loot, ValleyWorld valley, Map<String, Integer> finds) {
        this.world = Objects.requireNonNull(world, "world");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.flags = Objects.requireNonNull(flags, "flags");
        this.items = Objects.requireNonNull(items, "items");
        this.loot = Objects.requireNonNull(loot, "loot");
        this.valley = Objects.requireNonNull(valley, "valley");
        this.finds = new LinkedHashMap<>(finds);
        subscriptions.add(events.on(RoomCleared.class, this::cleared));
        subscriptions.add(events.on(ItemTaken.class, this::taken));
    }

    public void setPlayer(int player) {
        this.player = player;
    }

    /** Whether the weapon or the key was taken once. */
    public boolean found(String item) {
        return flags.getBool(FOUND_PREFIX + item, false);
    }

    /** The cleared areas of the valley. */
    public int clearedAreas() {
        SectorLayout layout = valley.layout();
        int n = 0;
        for (int r = 0; r < layout.roomCount(); r++) {
            if (valley.state().isCleared(layout, r)) {
                n++;
            }
        }
        return n;
    }

    /** Things left so far (tests). */
    public int rewards() {
        return rewards;
    }

    private void cleared(RoomCleared e) {
        if (!valley.isHome(e.layout()) || player == World.NONE || !world.isAlive(player)) {
            return;
        }
        world.transforms().getWorldPosition(player, at);
        loot.drop(CLEARED_TABLE, random, at.x, at.y + 0.5f, at.z, SPREAD);
        int depth = e.layout().room(e.room()).depth();
        int placed = 0;
        for (Map.Entry<String, Integer> f : finds.entrySet()) {
            if (depth >= f.getValue() && !found(f.getKey())) {
                place(f.getKey(), placed++);
            }
        }
        if (!found(TumbleItems.GATE_KEY) && clearedAreas() >= items.kind(TumbleItems.GATE_KEY).afterClears()) {
            place(TumbleItems.GATE_KEY, placed);
        }
        rewards++;
    }

    private void place(String item, int index) {
        float angle = MathUtils.PI2 * (index + 0.5f) / 4f;
        prefabs.spawn(world, items.catalog().get(item).prefab(), at.x + MathUtils.cos(angle) * SPREAD, at.y + 0.5f,
                at.z + MathUtils.sin(angle) * SPREAD);
    }

    private void taken(ItemTaken e) {
        if (e.taker() == player && (finds.containsKey(e.item()) || TumbleItems.GATE_KEY.equals(e.item()))) {
            flags.set(FOUND_PREFIX + e.item(), true);
        }
    }

    public void dispose() {
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
    }
}
