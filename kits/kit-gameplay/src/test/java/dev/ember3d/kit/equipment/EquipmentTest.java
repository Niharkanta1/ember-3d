package dev.ember3d.kit.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemCatalog;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.kit.stats.StatsSystem;
import dev.ember3d.save.SaveData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Putting on and taking off (F3-135, criteria 2 to 4). */
class EquipmentTest {

    private static final String GEAR = """
            { "version": 1, "slots": ["hand", "off-hand", "head"], "items": [
              { "item": "sword", "slot": "hand", "stats": [ { "attribute": "damage", "add": 6 } ],
                "prefab": "prefab.thing", "bone": "handslot.r", "offset": [0, 0.1, 0], "turn": [0, 90, 0] },
              { "item": "axe", "slot": "hand", "also": ["off-hand"], "stats": [ { "attribute": "damage", "add": 11 },
                { "attribute": "speed", "multiply": -0.1 } ], "prefab": "prefab.thing", "bone": "handslot.r" },
              { "item": "shield", "slot": "off-hand", "stats": [ { "attribute": "armour", "add": 3 } ],
                "prefab": "prefab.thing", "bone": "handslot.l" },
              { "item": "crown", "slot": "head", "stats": [ { "attribute": "damage", "multiply": 0.5 } ] } ] }
            """;
    private static final List<String> WORN = List.of("sword", "axe", "shield", "crown");

    private final ItemCatalog items = ItemCatalog.parse(json("""
            { "items": [ { "id": "sword", "limit": 1 }, { "id": "axe" }, { "id": "shield", "limit": 2 },
                         { "id": "crown" }, { "id": "apple" } ] }"""), "items");
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final List<String> told = new ArrayList<>();
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "contains", "isLoaded" -> args[0].equals("prefab.thing");
                case "type" -> "json";
                case "path" -> args[0] + ".json";
                case "generation" -> 0;
                case "get" -> json("{ \"version\": 1, \"components\": { \"Transform\": {} } }");
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private World world;
    private EquipmentSystem gear;
    private int hero;
    private Inventory bag;
    private Stats stats;

    EquipmentTest() {
        events.on(EquipmentChanged.class, e -> told.add(e.slot() + "=" + e.item()));
        begin(GEAR);
    }

    private static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    private void begin(String file) {
        world = new World(true);
        gear = new EquipmentSystem(world, EquipmentCatalog.parse(json(file), "gear"), items,
                new PrefabLibrary(new ComponentRegistry(), assets, events), events);
        world.addSystem(gear);
        world.addSystem(new StatsSystem(world, events));
        hero = world.create();
        world.add(hero, new Transform());
        world.add(hero, new Equipment());
        bag = world.add(hero, new Inventory());
        stats = world.add(hero, new Stats());
        stats.setBase("damage", 10f);
        stats.setBase("speed", 5f);
        stats.setBase("armour", 0f);
    }

    private void step() {
        world.runPhase(Phase.UPDATE, new TimeState(1f / 60f));
    }

    private Equipment worn() {
        return world.get(hero, Equipment.class);
    }

    private int entities() {
        IntArray all = new IntArray();
        world.entities(all);
        return all.size;
    }

    @Test
    void aSwordIsInTheHandAndMakesStronger() {
        assertThat(gear.equip(hero, "sword")).as("not carried").isFalse();
        bag.add(items, "sword", 1);
        assertThat(gear.compare(hero, "sword", "damage")).isEqualTo(16f);
        assertThat(gear.equip(hero, "sword")).isTrue();
        step();
        assertThat(stats.value("damage")).isEqualTo(16f);
        assertThat(bag.count("sword")).isZero();
        int shown = gear.shown(hero, "hand");
        assertThat(world.transforms().getParent(shown)).isEqualTo(hero);
        BoneAttachment on = world.get(shown, BoneAttachment.class);
        assertThat(on.bone).isEqualTo("handslot.r");
        assertThat(on.offset.y).isEqualTo(0.1f);
        assertThat(on.turn.y).isEqualTo(90f);
        assertThat(gear.unequip(hero, "hand")).isTrue();
        assertThat(gear.unequip(hero, "hand")).isFalse();
        step();
        assertThat(stats.value("damage")).isEqualTo(10f);
        assertThat(bag.count("sword")).isOne();
        assertThat(world.isAlive(shown)).isFalse();
        assertThat(told).containsExactly("hand=sword", "hand=");
    }

    @Test
    void anAxeNeedsBothHands() {
        for (String each : WORN) {
            bag.add(items, each, 1);
        }
        gear.equip(hero, "sword");
        gear.equip(hero, "shield");
        gear.equip(hero, "crown");
        step();
        assertThat(gear.compare(hero, "axe", "damage")).isEqualTo(31.5f);
        assertThat(gear.compare(hero, "axe", "armour")).isZero();
        assertThat(gear.compare(hero, "axe", "nothing")).isNaN();
        told.clear();
        assertThat(gear.equip(hero, "axe")).isTrue();
        step();
        assertThat(told).containsExactly("off-hand=", "hand=axe");
        assertThat(stats.value("damage")).isEqualTo(31.5f);
        assertThat(stats.value("speed")).isEqualTo(4.5f);
        assertThat(stats.value("armour")).isZero();
        assertThat(bag.count("sword") + bag.count("shield")).isEqualTo(2);
        told.clear();
        gear.equip(hero, "shield");
        assertThat(told).containsExactly("hand=", "off-hand=shield");
        assertThat(bag.count("axe")).isOne();
    }

    @Test
    void withoutRoomNothingChanges() {
        bag.add(items, "sword", 1);
        bag.add(items, "axe", 1);
        gear.equip(hero, "sword");
        bag.add(items, "sword", 1);   // the bag holds one
        told.clear();
        assertThat(gear.equip(hero, "axe")).isFalse();
        assertThat(gear.unequip(hero, "hand")).isFalse();
        assertThat(worn().item("hand")).isEqualTo("sword");
        assertThat(bag.count("axe")).isOne();
        assertThat(told).isEmpty();
        assertThat(gear.equip(hero, "sword")).as("one for the other").isTrue();
        assertThat(bag.count("sword")).isOne();
    }

    @Test
    void aThousandChangesLoseNothing() {
        Random random = new Random(7);
        stats.add(Modifier.add("damage", 1f, "shrine"));
        bag.add(items, "sword", 1);
        bag.add(items, "axe", 3);
        bag.add(items, "shield", 2);
        bag.add(items, "crown", 1);
        int changed = 0;
        for (int i = 0; i < 1000; i++) {
            if (random.nextInt(3) > 0) {
                String item = WORN.get(random.nextInt(4));
                float expected = gear.compare(hero, item, "damage");
                if (gear.equip(hero, item)) {
                    changed++;
                    step();
                    assertThat(stats.value("damage")).isCloseTo(expected, within(0.001f));
                }
            } else {
                changed += gear.unequip(hero, List.of("hand", "off-hand", "head").get(random.nextInt(3))) ? 1 : 0;
            }
            assertThat(bag.count("sword") + (worn().wears("sword") ? 1 : 0)).isEqualTo(1);
            assertThat(bag.count("axe") + (worn().wears("axe") ? 1 : 0)).isEqualTo(3);
            assertThat(bag.count("shield") + (worn().wears("shield") ? 1 : 0)).isEqualTo(2);
            assertThat(bag.count("crown") + (worn().wears("crown") ? 1 : 0)).isEqualTo(1);
            assertThat(worn().wears("axe") && worn().wears("shield")).isFalse();
        }
        assertThat(changed).isGreaterThan(500);
        for (String slot : List.of("hand", "off-hand", "head")) {
            gear.unequip(hero, slot);
        }
        step();
        assertThat(stats.value("damage")).isEqualTo(11f);
        assertThat(stats.value("speed")).isEqualTo(5f);
        assertThat(stats.modifierCount()).isOne();
        assertThat(entities()).as("no model is left").isOne();
    }

    @Test
    void savedAndLoadedItIsTheSame() {
        bag.add(items, "axe", 1);
        bag.add(items, "crown", 1);
        gear.equip(hero, "axe");
        gear.equip(hero, "crown");
        step();
        SaveData slot = new SaveData();
        worn().save(slot);
        bag.save(slot);
        stats.save(slot);
        SaveData read = SaveData.parse(slot.toJson());

        begin(GEAR.replace("\"add\": 11", "\"add\": 21"));   // the game was changed since
        bag.load(read, items);
        stats.load(read);
        worn().load(read);
        step();
        assertThat(worn().item("hand")).isEqualTo("axe");
        assertThat(stats.value("damage")).as("(10 + 21) * 1.5").isEqualTo(46.5f);
        assertThat(stats.modifierCount()).isEqualTo(3);
        assertThat(world.get(gear.shown(hero, "hand"), BoneAttachment.class).bone).isEqualTo("handslot.r");
        assertThat(bag.count("axe")).isZero();

        worn().load(new SaveData());
        step();
        assertThat(stats.value("damage")).isEqualTo(10f);
        assertThat(entities()).isOne();
    }

    @Test
    void whatNoLongerGoesTogetherIsKeptInTheBag() {
        bag.add(items, "sword", 1);
        bag.add(items, "shield", 1);
        gear.equip(hero, "sword");
        gear.equip(hero, "shield");
        SaveData slot = new SaveData();
        worn().save(slot);
        begin(GEAR.replace("\"slot\": \"hand\", \"stats\"", "\"slot\": \"hand\", \"also\": [\"off-hand\"], \"stats\""));
        worn().load(slot);
        step();
        assertThat(worn().item("hand")).isEqualTo("sword");
        assertThat(worn().item("off-hand")).isEmpty();
        assertThat(bag.count("shield")).isOne();
    }

    @Test
    void aPrefabCanWearFromTheStart() {
        worn().wears = new String[] {"sword", "hat"};
        step();
        assertThat(worn().item("hand")).isEqualTo("sword");
        assertThat(stats.value("damage")).isEqualTo(16f);
        assertThat(gear.shown(hero, "hand")).isNotEqualTo(World.NONE);
        assertThat(told).as("it did not change").isEmpty();
        world.destroy(hero);
        assertThat(entities()).as("the sword goes with its owner").isZero();
    }

    @Test
    void mistakesAreNamed() {
        assertThatThrownBy(() -> EquipmentCatalog.parse(json("""
                { "version": 1, "slots": ["hand"], "items": [
                  { "item": "a", "slot": "hadn" }, { "item": "b", "slot": "hand", "also": ["hand"] },
                  { "item": "c", "slot": "hand", "stats": [ { "attribute": "x", "plus": 1 } ] },
                  { "item": "d", "slot": "hand", "prefab": "p" }, { "item": "d", "slot": "hand", "turn": [1] } ] }
                """), "gear")).hasMessage("""
                gear: item "a": unknown slot "hadn" (known: [hand])
                gear: item "b": also must name other slots (was "hand", known: [hand])
                gear: item "c": each of stats needs an attribute and one number: add, multiply or override
                gear: item "d": prefab and bone belong together
                gear: item "d": turn must be three numbers
                gear: item "d" is there twice""");
        assertThatThrownBy(() -> begin(GEAR.replace("\"crown\"", "\"hat\"").replace("prefab.thing", "prefab.none")))
                .hasMessageContaining("there is no item \"hat\"").hasMessageContaining("\"prefab.none\"");
        assertThatThrownBy(() -> gear.equip(hero, "apple")).hasMessageContaining("[sword, axe, shield, crown]");
        assertThatThrownBy(() -> gear.unequip(hero, "foot")).hasMessageContaining("[hand, off-hand, head]");
    }
}
