package dev.ember3d.kit.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.save.SaveData;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The inventory kit (F3-046): items, inventories, loot tables, pickups, drops and containers. */
class InventoryKitTest {

    static final float DT = 1f / 60f;

    static final String ITEMS = """
            {"items": [
              {"id": "scrap", "name": "Scrap", "prefab": "prefab.scrap", "perPickup": 1, "tags": ["currency"]},
              {"id": "heart", "prefab": "prefab.heart", "tags": ["heal"]},
              {"id": "key", "prefab": "prefab.heart", "limit": 1}
            ]}""";

    static final String LOOT = """
            {"tables": {
              "one":   {"entries": [{"item": "scrap"}]},
              "crate": {"rolls": 1, "entries": [{"weight": 3, "item": "scrap", "min": 1, "max": 2},
                                                {"weight": 1, "item": "heart"}, {"weight": 2}]},
              "boss":  {"rolls": 2, "entries": [{"table": "crate"}, {"item": "scrap", "min": 5, "max": 5}]}
            }}""";

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new HashMap<>();

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }
    }

    final ItemCatalog items = ItemCatalog.parse(new JsonReader().parse(ITEMS), "items");
    final LootTables loot = LootTables.parse(new JsonReader().parse(LOOT), "loot", items);
    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final FakeAssets assets = new FakeAssets();
    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibrary prefabs;
    final HealthSystem health = new HealthSystem(world, events);
    final List<ItemTaken> taken = new ArrayList<>();
    final List<ContainerOpened> opened = new ArrayList<>();
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);
    final LootSystem drops;

    InventoryKitTest() {
        CommonKit.register(registry);
        InventoryKit.register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        String pickup = "{\"version\": 1, \"components\": {\"Transform\": {}, \"Pickup\": {}}}";
        assets.files.put("prefab.scrap", new JsonReader().parse(pickup));
        assets.files.put("prefab.heart", new JsonReader().parse(pickup));
        world.addSystem(health);
        world.addSystem(new PickupSystem(world, events, items));
        drops = new LootSystem(world, events, prefabs, items, loot, 42L);
        events.onGlobal(ItemTaken.class, taken::add);
        events.onGlobal(ContainerOpened.class, opened::add);
    }

    int collector(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Collector());
        world.add(e, new Inventory());
        return e;
    }

    int pickups() {
        return world.family(Pickup.class).size();
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    // ---- items and inventories ----

    @Test
    void theCatalogReadsItsDefaults() {
        assertThat(items.get("scrap").hasTag("currency")).isTrue();
        assertThat(items.get("heart").name()).isEqualTo("heart");
        assertThat(items.get("heart").perPickup()).isZero();
        assertThat(items.all()).hasSize(3);
        assertThatThrownBy(() -> items.get("gem")).hasMessageContaining("Unknown item gem");
        assertThatThrownBy(() -> ItemCatalog.parse(new JsonReader().parse("{\"items\": [{\"id\": \"a\"},"
                + "{\"id\": \"a\"}]}"), "x")).hasMessageContaining("x: item a is defined twice");
        assertThatThrownBy(() -> ItemCatalog.parse(new JsonReader().parse("{}"), "x")).hasMessageContaining("x:");
    }

    @Test
    void anInventoryAddsClampsRemovesAndSaves() {
        Inventory inv = new Inventory();
        assertThat(inv.add(items, "scrap", 7)).isEqualTo(7);
        assertThat(inv.add(items, "key", 3)).as("limit 1").isEqualTo(1);
        assertThat(inv.add(items, "key", 1)).isZero();
        assertThat(inv.remove("scrap", 3)).isEqualTo(3);
        assertThat(inv.has("scrap", 4)).isTrue();
        assertThat(inv.has("scrap", 5)).isFalse();
        assertThat(inv.remove("heart", 1)).isZero();
        assertThat(inv.remove("key", 5)).isEqualTo(1);
        assertThat(inv.size()).isEqualTo(1);
        assertThatThrownBy(() -> inv.add(items, "scrap", -1)).isInstanceOf(IllegalArgumentException.class);

        inv.add(items, "heart", 2);
        SaveData data = new SaveData();
        inv.save(data.child("inv"));
        SaveData read = SaveData.parse(data.toJson());
        read.child("inv").list("items").add(new SaveData().set("i", "gone").set("n", 1));
        Inventory back = new Inventory();
        back.load(read.child("inv"), items);
        assertThat(back.count("scrap")).isEqualTo(4);
        assertThat(back.count("heart")).isEqualTo(2);
        assertThat(back.size()).as("the unknown item is skipped").isEqualTo(2);
    }

    // ---- loot tables ----

    @Test
    void theSameSeedRollsTheSameLoot() {
        List<ItemStack> a = new ArrayList<>();
        List<ItemStack> b = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            loot.roll("boss", new RandomXS128(i), a);
            loot.roll("boss", new RandomXS128(i), b);
        }
        assertThat(a).isEqualTo(b).isNotEmpty();
    }

    @Test
    void weightsHoldOverManyRolls() {
        RandomXS128 random = new RandomXS128(7);
        List<ItemStack> out = new ArrayList<>();
        int scrap = 0;
        int heart = 0;
        int nothing = 0;
        int n = 10_000;
        for (int i = 0; i < n; i++) {
            out.clear();
            loot.roll("crate", random, out);
            if (out.isEmpty()) {
                nothing++;
            } else if (out.get(0).item().equals("scrap")) {
                scrap++;
                assertThat(out.get(0).count()).isBetween(1, 2);
            } else {
                heart++;
            }
        }
        assertThat(scrap / (float) n).isCloseTo(0.5f, within(0.03f));
        assertThat(heart / (float) n).isCloseTo(1f / 6f, within(0.03f));
        assertThat(nothing / (float) n).isCloseTo(1f / 3f, within(0.03f));
    }

    @Test
    void badTablesAreRefused() {
        assertThatThrownBy(() -> tables("{\"tables\": {\"a\": {\"entries\": [{\"item\": \"gem\"}]}}}"))
                .hasMessageContaining("t: table a: unknown item gem");
        assertThatThrownBy(() -> tables("{\"tables\": {\"a\": {\"entries\": [{\"table\": \"b\"}]}}}"))
                .hasMessageContaining("unknown table b");
        assertThatThrownBy(() -> tables("{\"tables\": {\"a\": {\"entries\": [{\"table\": \"b\"}]},"
                + "\"b\": {\"entries\": [{\"table\": \"a\"}]}}}")).hasMessageContaining("rolls itself");
        assertThatThrownBy(() -> tables("{\"tables\": {\"a\": {\"entries\": [{\"min\": 3, \"max\": 1}]}}}"))
                .hasMessageContaining("min <= max");
        assertThatThrownBy(() -> tables("{\"tables\": {\"a\": {\"entries\": []}}}"))
                .hasMessageContaining("has no entries");
        assertThatThrownBy(() -> loot.roll("none", new RandomXS128(1), new ArrayList<>()))
                .hasMessageContaining("Unknown loot table none");
    }

    LootTables tables(String json) {
        return LootTables.parse(new JsonReader().parse(json), "t", items);
    }

    // ---- pickups, drops, containers ----

    @Test
    void pickupsFlyToTheCollectorAndAreTaken() {
        int player = collector(0f, 0f);
        assertThat(drops.drop("one", new RandomXS128(1), 2.5f, 0f, 0f, 1f)).isEqualTo(1);
        drops.drop("one", new RandomXS128(1), 10f, 0f, 0f, 1f);   // out of magnet range
        frames(30);
        assertThat(world.get(player, Inventory.class).count("scrap")).isEqualTo(1);
        assertThat(taken).containsExactly(new ItemTaken(player, "scrap", 1));
        assertThat(pickups()).isEqualTo(1);
    }

    @Test
    void aPickupWithRadiusZeroIsLeftToTheGame() {
        collector(0f, 0f);
        int e = prefabs.spawn(world, "prefab.heart", 0f, 0f, 0f);
        Pickup p = world.get(e, Pickup.class);
        p.item = "heart";
        p.radius = 0f;
        p.magnetRadius = 0f;
        frames(5);
        assertThat(world.isAlive(e)).isTrue();
        assertThat(taken).isEmpty();
    }

    @Test
    void whatDoesNotFitStaysOnTheGround() {
        int player = collector(0f, 0f);
        world.get(player, Inventory.class).add(items, "key", 1);
        int e = prefabs.spawn(world, "prefab.heart", 0.2f, 0f, 0f);
        Pickup p = world.get(e, Pickup.class);
        p.item = "key";
        frames(5);
        assertThat(world.isAlive(e)).isTrue();
        assertThat(taken).isEmpty();
    }

    @Test
    void deathsDropTheirLootSplitIntoPieces() {
        int player = collector(50f, 0f);
        int enemy = world.create();
        world.add(enemy, new Transform()).teleport(0f, 0f, 0f);
        world.add(enemy, new Health()).max = 1;
        LootDrop drop = world.add(enemy, new LootDrop());
        drop.table = "boss";
        drop.seed = 99L;
        health.kill(enemy, World.NONE);
        int first = pickups();
        assertThat(first).as("at least the 5 scrap of one roll, one pickup each").isGreaterThanOrEqualTo(5);

        int again = world.create();
        world.add(again, new Transform()).teleport(20f, 0f, 0f);
        world.add(again, new Health()).max = 1;
        world.add(again, new LootDrop()).table = "boss";
        world.get(again, LootDrop.class).seed = 99L;
        health.kill(again, World.NONE);
        assertThat(pickups()).as("the same seed drops the same").isEqualTo(2 * first);

        world.get(player, Transform.class).teleport(0f, 0f, 0f);
        frames(60);
        assertThat(world.get(player, Inventory.class).count("scrap")).isGreaterThanOrEqualTo(5);
    }

    @Test
    void containersOpenOnce() {
        int locker = world.create();
        world.add(locker, new Transform()).teleport(3f, 0f, 3f);
        Container c = world.add(locker, new Container());
        c.table = "one";
        assertThat(drops.open(locker)).isTrue();
        assertThat(drops.open(locker)).isFalse();
        assertThat(opened).containsExactly(new ContainerOpened(locker));
        assertThat(pickups()).isEqualTo(1);
        c.opened = false;
        c.table = "missing";
        assertThat(drops.open(locker)).as("an unknown table drops nothing").isFalse();
        drops.dispose();
    }

    @Test
    void thePickupSystemDoesNotAllocateOnceWarm() {
        collector(0f, 0f);
        for (int i = 0; i < 40; i++) {
            int e = prefabs.spawn(world, "prefab.scrap", 20f + i, 0f, 20f);
            world.get(e, Pickup.class).item = "scrap";
        }
        frames(120);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 2_000; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            world.runPhase(Phase.UPDATE, time);
            if (i >= 1_000) {
                allocated += threads.getThreadAllocatedBytes(id) - before;
            }
        }
        // under a byte per update: no per-frame allocation (a one-off 64 bytes from the JVM is measurement noise,
        // as in the other allocation tests)
        assertThat(allocated).as("bytes over 1000 updates of 40 pickups").isLessThan(1_000L);
    }
}
