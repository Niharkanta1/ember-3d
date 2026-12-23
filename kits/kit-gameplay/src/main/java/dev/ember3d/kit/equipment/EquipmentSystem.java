package dev.ember3d.kit.equipment;

import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.equipment.EquipmentCatalog.Gear;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemCatalog;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.kit.stats.Stats;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Puts items of the bag on and takes them off (F3-135):
 * <pre>{@code
 * EquipmentSystem gear = new EquipmentSystem(world(), catalog, items, context.prefabs(), context.events());
 * world().addSystem(gear);          // before the StatsSystem
 * gear.equip(player, "sword");
 * }</pre>
 * What is worn leaves the {@link Inventory}, and what it replaces goes back there. {@link Stats}, if the entity has
 * them, get the item's changes with the source {@code equip:<slot>}. The item's prefab hangs on its bone as a child
 * of the entity, so it goes with it.
 */
@PublicApi
public final class EquipmentSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.equipment");

    private final EquipmentCatalog gear;
    private final ItemCatalog items;
    private final PrefabLibrary prefabs;
    private final EventBus events;

    /** @throws IllegalArgumentException if the equipment file names items or prefabs that do not exist */
    public EquipmentSystem(World world, EquipmentCatalog gear, ItemCatalog items, PrefabLibrary prefabs,
            EventBus events) {
        super(Phase.UPDATE, world.family(Equipment.class));
        this.gear = Objects.requireNonNull(gear, "gear");
        this.items = Objects.requireNonNull(items, "items");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.events = Objects.requireNonNull(events, "events");
        List<String> wrong = new ArrayList<>();
        for (String item : gear.items()) {
            if (!items.contains(item)) {
                wrong.add(gear.source() + ": there is no item \"" + item + "\"");
            }
            String prefab = gear.get(item).prefab();
            if (!prefab.isEmpty() && !prefabs.contains(prefab)) {
                wrong.add(gear.source() + ": item \"" + item + "\" shows the prefab \"" + prefab
                        + "\", which does not exist");
            }
        }
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", wrong));
        }
    }

    /**
     * Puts on an item of the entity's bag, in its slot.
     *
     * @return false, and nothing has changed: it is not carried, there is no room for what it replaces, or the entity
     *     has no {@link Equipment} or no {@link Inventory}
     * @throws IllegalArgumentException for an item that cannot be worn
     */
    public boolean equip(int entity, String item) {
        Gear next = gear.get(item);
        Equipment worn = world().get(entity, Equipment.class);
        Inventory bag = world().get(entity, Inventory.class);
        if (worn == null || bag == null || bag.count(item) == 0) {
            return false;
        }
        refresh(entity, worn);
        List<Gear> off = replaced(worn, next);
        for (int i = 0; i < off.size(); i++) {
            String old = off.get(i).item();
            int before = bag.count(old) - (old.equals(item) ? 1 : 0);
            for (int k = 0; k < i; k++) {
                before += off.get(k).item().equals(old) ? 1 : 0;
            }
            if (!fits(old, before)) {
                return false;
            }
        }
        bag.remove(item, 1);
        for (Gear each : off) {
            takeOff(entity, worn, each.slot());
            bag.add(items, each.item(), 1);
        }
        worn.items.put(next.slot(), item);
        putOn(entity, worn, next);
        for (Gear each : off) {
            if (!each.slot().equals(next.slot())) {
                events.publish(new EquipmentChanged(entity, each.slot(), ""));
            }
        }
        events.publish(new EquipmentChanged(entity, next.slot(), item));
        return true;
    }

    /**
     * Takes off what is in a slot, into the bag.
     *
     * @return false, and nothing has changed: the slot is empty, or there is no room in the bag
     * @throws IllegalArgumentException for an unknown slot
     */
    public boolean unequip(int entity, String slot) {
        gear.needSlot(slot);
        Equipment worn = world().get(entity, Equipment.class);
        Inventory bag = world().get(entity, Inventory.class);
        if (worn == null || bag == null) {
            return false;
        }
        refresh(entity, worn);
        String item = worn.item(slot);
        if (item.isEmpty() || !fits(item, bag.count(item))) {
            return false;
        }
        takeOff(entity, worn, slot);
        bag.add(items, item, 1);
        events.publish(new EquipmentChanged(entity, slot, ""));
        return true;
    }

    private boolean fits(String item, int count) {
        int limit = items.get(item).limit();
        return limit == 0 || count < limit;
    }

    /**
     * What an attribute would be with the item on, whether it is carried or not, to be compared with {@code
     * Stats.value}; NaN when the entity has no such attribute.
     *
     * @throws IllegalArgumentException for an item that cannot be worn
     */
    public float compare(int entity, String item, String attribute) {
        Gear next = gear.get(item);
        Equipment worn = world().get(entity, Equipment.class);
        Stats stats = world().get(entity, Stats.class);
        if (worn == null || stats == null) {
            return Float.NaN;
        }
        refresh(entity, worn);
        List<String> without = new ArrayList<>();
        for (Gear each : replaced(worn, next)) {
            without.add(source(each.slot()));
        }
        return stats.preview(attribute, without, next.stats());
    }

    /** The entity that shows what is in a slot, or {@link World#NONE}; for an effect on a blade, say. */
    public int shown(int entity, String slot) {
        gear.needSlot(slot);
        Equipment worn = world().get(entity, Equipment.class);
        EntityRef ref = worn == null ? null : worn.shown.get(slot);
        return ref == null ? World.NONE : ref.entity(world());
    }

    @Override
    protected void process(int entity, float delta) {
        Equipment worn = world().get(entity, Equipment.class);
        if (worn.stale) {
            refresh(entity, worn);
        }
    }

    /** What must be taken off for an item, its own slot first. */
    private List<Gear> replaced(Equipment worn, Gear next) {
        List<Gear> out = new ArrayList<>();
        for (String item : worn.items.values()) {
            Gear each = gear.get(item);
            if (each.clashes(next)) {
                out.add(each.slot().equals(next.slot()) ? 0 : out.size(), each);
            }
        }
        return out;
    }

    /** Makes stats and models of what the component says, after spawning and loading. */
    private void refresh(int entity, Equipment worn) {
        if (!worn.stale) {
            return;
        }
        worn.stale = false;
        List<String> wanted = new ArrayList<>(worn.items.values());
        if (!worn.started && worn.wears != null) {
            wanted.addAll(List.of(worn.wears));
        }
        worn.started = true;
        Stats stats = world().get(entity, Stats.class);
        for (String slot : gear.slots()) {
            hide(worn, slot);
            if (stats != null) {
                stats.remove(source(slot));   // those of a save
            }
        }
        worn.items.clear();
        for (String item : wanted) {
            if (!gear.contains(item)) {
                LOG.warn("Entity " + entity + " wears \"" + item + "\", which is not in " + gear.source()
                        + "; it is left out");
            } else if (!replaced(worn, gear.get(item)).isEmpty()) {
                giveBack(entity, item);
            } else {
                worn.items.put(gear.slot(item), item);
                putOn(entity, worn, gear.get(item));
            }
        }
    }

    /** The file has changed since the save, and two things no longer go together. */
    private void giveBack(int entity, String item) {
        Inventory bag = world().get(entity, Inventory.class);
        boolean kept = bag != null && bag.add(items, item, 1) == 1;
        LOG.warn("Entity " + entity + " cannot wear \"" + item + "\" with the rest; "
                + (kept ? "it is in the bag" : "it is left out"));
    }

    private void putOn(int entity, Equipment worn, Gear item) {
        World world = world();
        Stats stats = world.get(entity, Stats.class);
        if (stats != null) {
            for (Modifier each : item.stats()) {
                stats.add(each);
            }
        }
        if (item.prefab().isEmpty() || !world.has(entity, Transform.class)) {
            return;
        }
        int thing = prefabs.spawn(world, item.prefab(), 0f, 0f, 0f);
        world.transforms().attach(thing, entity);   // queued while a system runs
        BoneAttachment hangs = world.add(thing, new BoneAttachment(item.bone()));
        hangs.offset.set(item.offset());
        hangs.turn.set(item.turn());
        worn.shown.put(item.slot(), world.ref(thing));
    }

    private void takeOff(int entity, Equipment worn, String slot) {
        worn.items.remove(slot);
        Stats stats = world().get(entity, Stats.class);
        if (stats != null) {
            stats.remove(source(slot));
        }
        hide(worn, slot);
    }

    private void hide(Equipment worn, String slot) {
        EntityRef ref = worn.shown.remove(slot);
        if (ref != null && ref.isAlive(world())) {
            world().destroy(ref.entity(world()));
        }
    }

    private static String source(String slot) {
        return "equip:" + slot;
    }
}
