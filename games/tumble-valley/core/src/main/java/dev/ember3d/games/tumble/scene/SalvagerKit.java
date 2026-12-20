package dev.ember3d.games.tumble.scene;

import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.games.tumble.item.AreaRewards;
import dev.ember3d.games.tumble.item.ItemEffects;
import dev.ember3d.games.tumble.item.Shield;
import dev.ember3d.games.tumble.item.ShieldSystem;
import dev.ember3d.games.tumble.item.TumbleItems;
import dev.ember3d.games.tumble.player.PlayerStats;
import dev.ember3d.games.tumble.player.Upgrades;
import dev.ember3d.games.tumble.ui.UpgradeStation;
import dev.ember3d.games.tumble.ui.Workbench;
import dev.ember3d.games.tumble.weapon.Arsenal;
import dev.ember3d.games.tumble.weapon.GrenadeSystem;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.games.tumble.weapon.ValleyCombat;
import dev.ember3d.games.tumble.weapon.WeaponKind;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.input.Input;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.LootSystem;
import dev.ember3d.kit.inventory.PickupSystem;
import dev.ember3d.kit.interaction.Interacted;
import dev.ember3d.kit.interaction.InteractionSystem;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.kit.stats.StatsSystem;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * What the salvager carries and uses (F3-093), put together for the valley: the items and their pickups, the enemies'
 * drops, what each taken item does, the four weapons with their ammo and grenades, the stats and upgrades, the shield,
 * what cleared areas leave, and the upgrade station at the safe place. Make it after the {@link ValleyCombat}, before
 * the physics step.
 */
final class SalvagerKit {

    private final World world;
    private final TumbleItems items;
    private final LootSystem drops;
    private final Arsenal arsenal;
    private final Upgrades upgrades;
    private final ItemEffects effects;
    private final AreaRewards rewards;
    private final List<Subscription> subscriptions = new ArrayList<>(1);
    private int player = World.NONE;
    private UpgradeStation station;

    /** @param said shows a short line to the player (found a weapon, an upgrade bought) */
    SalvagerKit(World world, EventBus events, Input input, PrefabLibrary prefabs, TumbleItems items,
            TumbleWeapons weapons, Upgrades upgrades, ValleyCombat combat, ValleyWorld valley, WorldFlags flags,
            float gravity, long seed, Consumer<String> said) {
        this.world = Objects.requireNonNull(world, "world");
        this.items = Objects.requireNonNull(items, "items");
        this.upgrades = Objects.requireNonNull(upgrades, "upgrades");
        Objects.requireNonNull(said, "said");
        world.addSystem(PlayerStats.bind(new StatsSystem(world, events)));
        arsenal = new Arsenal(world, prefabs, combat.weapons(), weapons, gravity);
        world.addSystem(arsenal);
        world.addSystem(new GrenadeSystem(world, combat.health()));
        world.addSystem(new ShieldSystem(world));
        world.addSystem(new PickupSystem(world, events, items.catalog()));
        world.addSystem(new InteractionSystem(world, events, input).touchButton(true));
        drops = new LootSystem(world, events, prefabs, items.catalog(), items.tables(), seed);
        effects = new ItemEffects(world, events, items, combat.health(), new ItemEffects.Supplies() {
            @Override
            public void weapon(String item) {
                WeaponKind k = weapons.ofItem(item);
                if (k != null && arsenal.give(k.id())) {
                    said.accept("Found the " + k.name());
                }
            }

            @Override
            public void ammo(float share) {
                arsenal.refill(share);
            }

            @Override
            public void grenades(int count) {
                arsenal.addGrenades(count);
            }
        });
        Map<String, Integer> finds = new LinkedHashMap<>();
        for (WeaponKind k : weapons.all()) {
            if (k.foundAtDepth() > 0) {
                finds.put(k.item(), k.foundAtDepth());
            }
        }
        rewards = new AreaRewards(world, events, prefabs, flags, items, drops, valley, finds);
        subscriptions.add(events.on(Interacted.class, e -> {
            if (e.actor() == player && world.has(e.target(), Workbench.class) && station != null) {
                station.open();
            }
        }));
    }

    void setPlayer(int player) {
        this.player = player;
        arsenal.setPlayer(player);
        rewards.setPlayer(player);
    }

    /** The upgrade station's panel; set once the HUD exists. */
    void setStation(UpgradeStation station) {
        this.station = station;
    }

    Arsenal arsenal() {
        return arsenal;
    }

    TumbleItems items() {
        return items;
    }

    AreaRewards rewards() {
        return rewards;
    }

    Inventory inventory() {
        return world.get(player, Inventory.class);
    }

    Stats stats() {
        return world.get(player, Stats.class);
    }

    boolean shielded() {
        return world.has(player, Shield.class);
    }

    int count(String item) {
        return inventory().count(item);
    }

    // ---- saving ----

    void save(SaveData arsenalOut, SaveData inventoryOut, SaveData statsOut) {
        arsenal.save(arsenalOut);
        inventory().save(inventoryOut);
        stats().save(statsOut);
    }

    void load(SaveData arsenalIn, SaveData inventoryIn, SaveData statsIn) {
        inventory().load(inventoryIn, items.catalog());
        stats().load(statsIn);
        PlayerStats.prepare(stats());
        arsenal.load(arsenalIn);
    }

    // ---- the station ----

    /** What the upgrade station sells. */
    UpgradeStation.Shop shop() {
        return new UpgradeStation.Shop() {
            @Override
            public List<UpgradeStation.Offer> offers() {
                List<UpgradeStation.Offer> out = new ArrayList<>();
                for (Upgrades.Upgrade u : upgrades.all()) {
                    out.add(new UpgradeStation.Offer(u.name(), u.text(), upgrades.stacks(stats(), u.id()), u.limit(),
                            upgrades.scrapPrice(stats(), u.id()), u.chips(),
                            upgrades.affordable(stats(), inventory(), u.id())));
                }
                return out;
            }

            @Override
            public boolean buy(int index) {
                return upgrades.buy(stats(), inventory(), upgrades.all().get(index).id());
            }

            @Override
            public String purse() {
                return String.format(Locale.ROOT, "Scrap %d, chips %d", count(TumbleItems.SCRAP),
                        count(TumbleItems.CHIP));
            }
        };
    }

    void dispose() {
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
        effects.dispose();
        rewards.dispose();
        drops.dispose();
    }
}
