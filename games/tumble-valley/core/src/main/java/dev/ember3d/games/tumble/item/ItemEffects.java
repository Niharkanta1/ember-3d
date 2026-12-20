package dev.ember3d.games.tumble.item;

import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemDef;
import dev.ember3d.kit.inventory.ItemTaken;
import java.util.Objects;

/**
 * What a taken item does (F3-093): repairs heal at once, a shield cell shields, ammo boxes, grenade packs and weapons
 * go to the {@link Supplies}; none of those stays in the inventory. Scrap, the gate key and upgrade chips are kept.
 */
public final class ItemEffects {

    /** Where ammo and weapons go: the salvager's arsenal. */
    public interface Supplies {
        /** A weapon pickup ({@code weapon.<id>}) was taken. */
        void weapon(String item);

        /** Fills this share of each firing weapon's ammo. */
        void ammo(float share);

        void grenades(int count);
    }

    /** Something was taken that the HUD may tell: the item's name. */
    public interface Told {
        void taken(String name);
    }

    private final World world;
    private final TumbleItems items;
    private final HealthSystem health;
    private final Supplies supplies;
    private final Subscription subscription;
    private Told told = name -> { };

    public ItemEffects(World world, EventBus events, TumbleItems items, HealthSystem health, Supplies supplies) {
        this.world = Objects.requireNonNull(world, "world");
        this.items = Objects.requireNonNull(items, "items");
        this.health = Objects.requireNonNull(health, "health");
        this.supplies = Objects.requireNonNull(supplies, "supplies");
        subscription = events.on(ItemTaken.class, this::taken);
    }

    public ItemEffects told(Told told) {
        this.told = Objects.requireNonNull(told, "told");
        return this;
    }

    private void taken(ItemTaken e) {
        if (e.count() <= 0 || !world.isAlive(e.taker())) {
            return;
        }
        ItemDef def = items.catalog().get(e.item());
        ItemKind kind = items.kind(e.item());
        boolean used = true;
        if (def.hasTag(TumbleItems.HEAL)) {
            health.heal(e.taker(), kind.heal() * e.count());
        } else if (def.hasTag(TumbleItems.SHIELD)) {
            Shield s = world.get(e.taker(), Shield.class);
            if (s == null) {
                s = world.add(e.taker(), new Shield());
            }
            s.secondsLeft = Math.max(s.secondsLeft, kind.shieldSeconds());
            s.armour = kind.armour();
        } else if (def.hasTag(TumbleItems.AMMO)) {
            supplies.ammo(kind.ammoShare() * e.count());
        } else if (def.hasTag(TumbleItems.GRENADES)) {
            supplies.grenades(kind.grenades() * e.count());
        } else if (def.hasTag(TumbleItems.WEAPON)) {
            supplies.weapon(e.item());
        } else {
            used = false;
        }
        Inventory inventory = world.get(e.taker(), Inventory.class);
        if (used && inventory != null) {
            inventory.remove(e.item(), e.count());
        }
        told.taken(def.name());
    }

    public void dispose() {
        subscription.cancel();
    }
}
