package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.games.shooter.ShooterUpgrades.UpgradeDef;
import dev.ember3d.kit.interaction.Interactable;
import dev.ember3d.kit.interaction.Interacted;
import dev.ember3d.kit.inventory.Container;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.Pickup;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.RoomUnloading;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Where the player gets stronger (F3-048): the workbench in every safe room (3 upgrades for scrap, 10 then +5 a
 * purchase), the treasure room's weapon rack and free upgrade cache, and lockers in 2 single-cell normal rooms a
 * sector. Stations are placed when their room loads and removed when it unloads; what was taken or opened is kept in
 * the world flags, so it stays that way after a reload.
 */
final class Stations implements Disposable {

    static final int BASE_PRICE = 10;
    static final int PRICE_STEP = 5;
    static final int LOCKERS_PER_SECTOR = 2;
    static final int OFFER = 3;
    /** A corner is clear when no prop's centre is this close (metres). */
    static final float CLEAR = 1.8f;
    /** Local spots in a 12 m single-cell room, from its centre. */
    static final float[][] WORKBENCH = {{2.2f, -2.2f, 315f}};
    static final float[][] RACK = {{-3.6f, 1.2f, 180f}};
    static final float[] RACK_WEAPON = {-3.6f, 0.3f};
    static final float[][] CACHE = {{3.6f, 1.2f, 180f}};
    static final float[][] CORNERS = {{4.3f, 4.3f, 225f}, {-4.3f, 4.3f, 135f}, {-4.3f, -4.3f, 45f},
        {4.3f, -4.3f, 315f}};

    enum Kind { WORKBENCH, CACHE, RACK, LOCKER }

    /** Opens the upgrade choice: {@code price} 0 for a free one; {@code take} returns whether it was taken. */
    interface Shop {
        void open(String title, List<UpgradeDef> offer, int price, java.util.function.Predicate<UpgradeDef> take);
    }

    private final World world;
    private final PrefabLibrary prefabs;
    private final WorldFlags flags;
    private final ShooterWeapons weapons;
    private final ShooterUpgrades upgrades;
    private final ShooterLoot loot;
    private final int player;
    private final long worldSeed;
    private final float cell;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final IntMap<Kind> kinds = new IntMap<>();
    private final IntMap<String> flagOf = new IntMap<>();
    private final Map<String, IntArray> spawned = new HashMap<>();
    private final Matrix4 placement = new Matrix4();
    private final com.badlogic.gdx.math.Quaternion rotation = new com.badlogic.gdx.math.Quaternion();
    private final Vector3 v = new Vector3();
    private final Vector3 w = new Vector3();
    private int purchases;
    private Shop shop;
    private Consumer<String> say = s -> { };

    Stations(World world, EventBus events, PrefabLibrary prefabs, WorldFlags flags, ShooterWeapons weapons,
            ShooterUpgrades upgrades, ShooterLoot loot, int player, long worldSeed, float cell) {
        this.world = world;
        this.prefabs = prefabs;
        this.flags = flags;
        this.weapons = weapons;
        this.upgrades = upgrades;
        this.loot = loot;
        this.player = player;
        this.worldSeed = worldSeed;
        this.cell = cell;
        subscriptions.add(events.on(RoomLoaded.class, this::loaded));
        subscriptions.add(events.on(RoomUnloading.class, this::unloading));
        subscriptions.add(events.on(Interacted.class, this::interacted));
    }

    Stations shop(Shop shop) {
        this.shop = shop;
        return this;
    }

    Stations say(Consumer<String> say) {
        this.say = say;
        return this;
    }

    int purchases() {
        return purchases;
    }

    void setPurchases(int purchases) {
        this.purchases = Math.max(0, purchases);
    }

    /** What the next workbench upgrade costs. */
    static int price(int purchases) {
        return BASE_PRICE + PRICE_STEP * purchases;
    }

    int price() {
        return price(purchases);
    }

    /** The workbench's offer: the same until something is bought. */
    List<UpgradeDef> workbenchOffer() {
        return upgrades.offer(new RandomXS128(worldSeed * 31L + purchases * 1_000_003L + 17L), stats(), OFFER);
    }

    /** The treasure cache's offer in a sector. */
    List<UpgradeDef> cacheOffer(SectorLayout layout) {
        return upgrades.offer(new RandomXS128(layout.hash() ^ 0x5DEECE66DL), stats(), OFFER);
    }

    /** Buys an upgrade at the workbench; false (with a message) without enough scrap or at its limit. */
    boolean buy(UpgradeDef upgrade) {
        int price = price();
        Inventory inv = world.get(player, Inventory.class);
        if (!inv.has(ShooterLoot.SCRAP, price)) {
            say.accept(String.format(Locale.ROOT, "Not enough scrap: %d needed", price));
            return false;
        }
        if (!upgrades.take(stats(), upgrade.id())) {
            return false;
        }
        inv.remove(ShooterLoot.SCRAP, price);
        purchases++;
        say.accept("Bought " + upgrade.name());
        return true;
    }

    private Stats stats() {
        return world.get(player, Stats.class);
    }

    // ---- placing ----

    private void loaded(RoomLoaded e) {
        SectorLayout layout = e.layout();
        SectorLayout.Room room = layout.room(e.room());
        RoomGrid.placement(layout.worldCellX(room), layout.worldCellZ(room), room.turns(), cell, placement);
        float roomYaw = placement.getRotation(rotation).getYaw();
        String sector = layout.sectorX() + "." + layout.sectorZ();
        IntArray made = new IntArray();
        switch (room.role()) {
            case "safe" -> made.add(place("prefab.workbench", WORKBENCH[0], roomYaw, Kind.WORKBENCH));
            case "treasure" -> {
                made.add(place("prefab.rack", RACK[0], roomYaw, Kind.RACK));
                String rackFlag = "shooter.rack." + sector;
                if (!flags.getBool(rackFlag, false)) {
                    String weapon = rackWeapon(layout);
                    int p = place("prefab.weapon." + weapon, new float[] {RACK_WEAPON[0], RACK_WEAPON[1], 90f},
                            roomYaw, null);
                    world.get(p, Transform.class).position.y = 0.9f;
                    flagOf.put(p, rackFlag);
                    made.add(p);
                }
                int cache = place("prefab.cache", CACHE[0], roomYaw, Kind.CACHE);
                String cacheFlag = "shooter.cache." + sector;
                flagOf.put(cache, cacheFlag);
                world.get(cache, Interactable.class).enabled = !flags.getBool(cacheFlag, false);
                made.add(cache);
            }
            case "normal" -> {
                if (isLockerRoom(layout, e.room())) {
                    float[] corner = clearCorner(layout, e.room(), e.entities());
                    if (corner != null) {
                        int locker = place("prefab.locker", corner, roomYaw, Kind.LOCKER);
                        String flag = "shooter.locker." + sector + "." + e.room();
                        flagOf.put(locker, flag);
                        Container c = world.get(locker, Container.class);
                        c.seed = ShooterLoot.propSeed(layout.hash(), e.room(), 1_000);
                        c.opened = flags.getBool(flag, false);
                        world.get(locker, Interactable.class).enabled = !c.opened;
                        made.add(locker);
                    }
                }
            }
            default -> {
            }
        }
        if (made.size > 0) {
            spawned.put(key(layout, e.room()), made);
        }
    }

    /** Spawns at a room-local spot {x, z, yaw}; returns the entity. */
    private int place(String prefab, float[] spot, float roomYaw, Kind kind) {
        v.set(spot[0], 0f, spot[1]).mul(placement);
        int e = prefabs.spawn(world, prefab, v.x, 0f, v.z);
        world.get(e, Transform.class).setRotation(roomYaw + spot[2], 0f, 0f);
        if (kind != null) {
            kinds.put(e, kind);
        }
        return e;
    }

    /** The rack's weapon: one the player does not hold, chosen by the sector. */
    String rackWeapon(SectorLayout layout) {
        List<String> others = new ArrayList<>();
        for (ShooterWeapons.WeaponDef d : weapons.all()) {
            if (!d.id().equals(weapons.held())) {
                others.add(d.id());
            }
        }
        return others.get(new RandomXS128(layout.hash() ^ 0x2545F4914F6CDD1DL).nextInt(others.size()));
    }

    /** The two single-cell normal rooms of a sector that have a locker, chosen by the sector's hash. */
    static boolean isLockerRoom(SectorLayout layout, int room) {
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < layout.roomCount(); i++) {
            SectorLayout.Room r = layout.room(i);
            if (r.role().equals("normal") && r.module().width() == 1 && r.module().depth() == 1) {
                candidates.add(i);
            }
        }
        RandomXS128 random = new RandomXS128(layout.hash() ^ 0x632BE59BD9B4E019L);
        for (int n = 0; n < LOCKERS_PER_SECTOR && !candidates.isEmpty(); n++) {
            if (candidates.remove(random.nextInt(candidates.size())) == room) {
                return true;
            }
        }
        return false;
    }

    /** The first corner, from one chosen by the room, with no prop (a collider that is not a wall) near it. */
    private float[] clearCorner(SectorLayout layout, int room, IntArray entities) {
        int start = new RandomXS128(layout.hash() + room).nextInt(CORNERS.length);
        for (int k = 0; k < CORNERS.length; k++) {
            float[] corner = CORNERS[(start + k) % CORNERS.length];
            v.set(corner[0], 0f, corner[1]).mul(placement);
            if (isClear(v, entities)) {
                return corner;
            }
        }
        return null;
    }

    private boolean isClear(Vector3 at, IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            if (!world.isAlive(e) || world.get(e, Collider.class) == null) {
                continue;
            }
            LevelNode node = world.get(e, LevelNode.class);
            if (node != null && node.node.startsWith("wall")) {
                continue;
            }
            world.transforms().getWorldPosition(e, w);
            float dx = w.x - at.x;
            float dz = w.z - at.z;
            if (dx * dx + dz * dz < CLEAR * CLEAR) {
                return false;
            }
        }
        return true;
    }

    private void unloading(RoomUnloading e) {
        IntArray made = spawned.remove(key(e.layout(), e.room()));
        if (made == null) {
            return;
        }
        for (int i = 0; i < made.size; i++) {
            int s = made.get(i);
            kinds.remove(s);
            flagOf.remove(s);
            if (world.isAlive(s)) {
                world.destroy(s);
            }
        }
    }

    private static String key(SectorLayout layout, int room) {
        return layout.sectorX() + "." + layout.sectorZ() + "." + room;
    }

    // ---- using ----

    private void interacted(Interacted e) {
        if (e.actor() != player || !world.isAlive(e.target())) {
            return;
        }
        Kind kind = kinds.get(e.target());
        if (kind == Kind.WORKBENCH) {
            if (shop != null) {
                shop.open("Workbench", workbenchOffer(), price(), this::buy);
            }
        } else if (kind == Kind.CACHE) {
            openCache(e.target());
        } else if (kind == Kind.LOCKER) {
            openLocker(e.target());
        } else {
            Pickup p = world.get(e.target(), Pickup.class);
            String weapon = p == null ? null : ShooterWeapons.weaponOf(p.item);
            if (weapon != null) {
                swap(e.target(), weapon);
            }
        }
    }

    private void openCache(int cache) {
        String flag = flagOf.get(cache);
        if (shop == null || flag == null || flags.getBool(flag, false)) {
            return;
        }
        SectorLayout layout = layoutOf(cache);
        if (layout == null) {
            return;
        }
        shop.open("Free upgrade", cacheOffer(layout), 0, u -> takeFree(cache, u));
    }

    /** Takes the cache's upgrade; the cache is spent. */
    boolean takeFree(int cache, UpgradeDef upgrade) {
        String flag = flagOf.get(cache);
        if (flag == null || flags.getBool(flag, false) || !upgrades.take(stats(), upgrade.id())) {
            return false;
        }
        flags.set(flag, true);
        world.get(cache, Interactable.class).enabled = false;
        say.accept("Took " + upgrade.name());
        return true;
    }

    private void openLocker(int locker) {
        if (loot.drops.open(locker)) {
            String flag = flagOf.get(locker);
            if (flag != null) {
                flags.set(flag, true);
            }
            world.get(locker, Interactable.class).enabled = false;
            say.accept("Locker opened");
        }
    }

    /** Takes a weapon from the ground: the held one is dropped where the player stands. */
    void swap(int pickup, String weapon) {
        String old = weapons.held();
        world.transforms().getWorldPosition(player, w);
        weapons.equip(world, prefabs, player, weapon);
        String flag = flagOf.remove(pickup);
        if (flag != null) {
            flags.set(flag, true);
        }
        world.destroy(pickup);
        if (!old.equals(weapon)) {
            int dropped = prefabs.spawn(world, "prefab.weapon." + old, w.x, 0.6f, w.z);
            world.get(dropped, Transform.class).setRotation(90f, 0f, 0f);
        }
        say.accept("Took the " + weapons.get(weapon).name());
    }

    private SectorLayout layoutOf(int station) {
        for (Map.Entry<String, IntArray> e : spawned.entrySet()) {
            if (e.getValue().contains(station)) {
                String[] parts = e.getKey().split("\\.");
                return layouts.apply(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            }
        }
        return null;
    }

    private java.util.function.BiFunction<Integer, Integer, SectorLayout> layouts = (x, z) -> null;

    /** Where the stations find a sector's layout (the streamer). */
    Stations layouts(java.util.function.BiFunction<Integer, Integer, SectorLayout> layouts) {
        this.layouts = layouts;
        return this;
    }

    /** The stations placed now, for tests: entity to kind. */
    IntMap<Kind> placed() {
        return kinds;
    }

    @Override
    public void dispose() {
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
    }
}
