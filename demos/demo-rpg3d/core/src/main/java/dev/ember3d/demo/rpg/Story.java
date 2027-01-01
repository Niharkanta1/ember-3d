package dev.ember3d.demo.rpg;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.dialogue.TalkEnded;
import dev.ember3d.kit.dialogue.Talker;
import dev.ember3d.kit.dialogue.Talks;
import dev.ember3d.kit.equipment.Equipment;
import dev.ember3d.kit.equipment.EquipmentCatalog;
import dev.ember3d.kit.equipment.EquipmentChanged;
import dev.ember3d.kit.equipment.EquipmentSystem;
import dev.ember3d.kit.interaction.Interacted;
import dev.ember3d.kit.interaction.InteractionSystem;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemCatalog;
import dev.ember3d.kit.inventory.ItemTaken;
import dev.ember3d.kit.inventory.PickupSystem;
import dev.ember3d.kit.quests.QuestBook;
import dev.ember3d.kit.quests.QuestFinished;
import dev.ember3d.kit.quests.QuestLog;
import dev.ember3d.kit.quests.QuestStarted;
import dev.ember3d.kit.quests.StageReached;
import dev.ember3d.kit.stats.StatBinding;
import dev.ember3d.kit.stats.StatChanged;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.kit.stats.StatsSystem;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelNode;
import java.util.List;
import java.util.function.Consumer;

/**
 * What the player has, has heard and has promised, and the things of a map one can use. Such things say what they are
 * by properties: {@code pick} (an item to pick), {@code chest} (items in it), {@code door} (the item that opens it),
 * and {@code if} or {@code unless} (a flag with which they are there).
 */
final class Story {

    static final String MAIN = "lantern";
    private static final float MORNING = 7f;
    private static final int STEW = 10;
    /** Things that are not there wait below the ground. */
    private static final float GONE = -200f;

    final ItemCatalog items;
    final EquipmentCatalog wearable;
    final EquipmentSystem gear;
    final QuestLog quests;
    final Talks talks;
    final HealthSystem health;
    final Shop smith;
    /** Told when something is worth a line on the screen. */
    Consumer<String> say = line -> { };
    /** Asked for by the smith. */
    Runnable trade = () -> { };
    private final Engine engine;
    private final World world;
    private final WorldFlags flags;
    private final Place place;
    private final IntMap<JsonValue> things = new IntMap<>();
    private final IntMap<Float> heights = new IntMap<>();
    private Runnable afterTalk;

    Story(Engine engine, Place place) {
        this.engine = engine;
        this.world = engine.world();
        this.flags = engine.flags();
        this.place = place;
        items = ItemCatalog.parse(json("items.items"), "items.items");
        wearable = EquipmentCatalog.parse(json("items.gear"), "items.gear");
        health = place.health;
        gear = new EquipmentSystem(world, wearable, items, engine.prefabs(), engine.events());
        quests = new QuestLog(world, QuestBook.parse(json("quests.hollow"), "quests.hollow"), flags, engine.events())
                .source("item", this::count);
        talks = new Talks(world, engine.assets(), engine.events(), engine.strings(), engine.input(), flags);
        smith = new Shop(json("shop.smith"), this);
        bind();
        world.addSystem(new InteractionSystem(world, engine.events(), engine.input()));
        world.addSystem(new PickupSystem(world, engine.events(), items));
        world.addSystem(gear);
        world.addSystem(new StatsSystem(world, engine.events()).bind("speed", new Speed()));
        world.addSystem(talks);
        world.addSystem(quests);
        engine.events().on(EquipmentChanged.class, e -> arm());
        engine.events().on(StatChanged.class, e -> arm());
        place.fights.hasArrow = who -> who != place.player || bag().count("arrow") > 0 || without();
        place.fights.takesArrow = who -> who != place.player || bag().remove("arrow", 1) == 1;
        place.foes.fell = this::fell;
        engine.events().on(Interacted.class, i -> use(i.target()));
        engine.events().on(ItemTaken.class, i -> got(i.item(), i.count()));
        engine.events().on(TalkEnded.class, e -> talked());
        engine.events().on(QuestStarted.class, e -> tell("questNew", quests.quest(e.quest()).title()));
        engine.events().on(StageReached.class, e -> tell("questNext", quests.quest(e.quest()).text()));
        engine.events().on(QuestFinished.class, this::finished);
    }

    private JsonValue json(String id) {
        return engine.assets().get(id, JsonValue.class);
    }

    private void bind() {
        talks.bind("count", args -> count((String) args[0]))
                .bind("give", args -> give((String) args[0], number(args[1])))
                .bind("take", args -> take((String) args[0], number(args[1])))
                .bind("quest", args -> quests.state((String) args[0]).name())
                .bind("startQuest", args -> quests.start((String) args[0]))
                .bind("advance", args -> quests.advance((String) args[0], (String) args[1]))
                .bind("trade", args -> later(() -> trade.run()))
                .bind("sleep", args -> later(this::sleep));
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private Object later(Runnable what) {
        afterTalk = what;
        return true;
    }

    private void talked() {
        Runnable next = afterTalk;
        afterTalk = null;
        if (next != null) {
            next.run();
        }
    }

    private boolean without() {
        say.accept(engine.strings().get("noArrows"));
        return false;
    }

    private void arm() {
        if (place.player != World.NONE && world.get(place.player, Stats.class).has("damage")) {
            Arms.ready(world, place.player, stat("damage"));
            place.fights.armour = Math.round(stat("armour"));
        }
    }

    private void fell(int foe) {
        flags.set(fallen(foe), true);
        flags.remove(hurt(foe));
        quests.tell("bones", 1);
    }

    private String fallen(int foe) {
        return "fell." + place.map + "." + world.name(foe);
    }

    private String hurt(int foe) {
        return "hurt." + place.map + "." + world.name(foe);
    }

    /** Whoever is wounded and stands is so after loading too, as the player is. */
    private void noteWounds() {
        for (int i = 0; i < place.foes.alive.size; i++) {
            int foe = place.foes.alive.get(i);
            Health h = world.get(foe, Health.class);
            if (h != null && !h.dead && h.current < h.max) {
                flags.set(hurt(foe), h.current);
            }
        }
    }

    private void sleep() {
        place.waitUntil(MORNING);
        health.heal(place.player, world.get(place.player, Health.class).max);
    }

    // ---- The bag -------------------------------------------------------------------------------------------------

    Inventory bag() {
        return world.get(place.player, Inventory.class);
    }

    Equipment worn() {
        return world.get(place.player, Equipment.class);
    }

    /** How many there are in the bag and in use. */
    int count(String item) {
        return place.player == World.NONE ? 0 : bag().count(item) + (worn().wears(item) ? 1 : 0);
    }

    int give(String item, int count) {
        int added = bag().add(items, item, count);
        if (added > 0) {
            got(item, added);
        }
        return added;
    }

    /** Takes from the bag, and off if need be. */
    int take(String item, int count) {
        if (bag().count(item) < count && worn().wears(item)) {
            gear.unequip(place.player, wearable.slot(item));
        }
        return bag().remove(item, count);
    }

    /** Eats a bowl of stew. */
    boolean eat() {
        Health h = world.get(place.player, Health.class);
        if (h.dead || h.current >= h.max || bag().remove("stew", 1) == 0) {
            return false;
        }
        health.heal(place.player, STEW);
        return true;
    }

    /** Also right after a change and while the game stands still, when no system has worked it out yet. */
    float stat(String attribute) {
        return world.get(place.player, Stats.class).preview(attribute, List.of(), List.of());
    }

    // ---- Things of the map ---------------------------------------------------------------------------------------

    /** Reads what the map's things say of themselves, once. */
    void look(IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            if (world.has(entity, Fighter.class)) {
                if (flags.getBool(fallen(entity), false)) {
                    world.destroy(entity);
                } else {
                    place.foes.add(entity);
                    Health h = world.get(entity, Health.class);
                    h.current = Math.min(h.max, flags.getInt(hurt(entity), h.current));
                }
                continue;
            }
            LevelNode node = world.get(entity, LevelNode.class);
            JsonValue words = node == null || node.properties == null ? null : new JsonReader().parse(node.properties);
            if (words != null && words.isObject() && world.has(entity, Transform.class)
                    && (words.has("lock") || words.has("key") || words.has("pick") || words.has("chest")
                    || words.has("door") || words.has("if") || words.has("unless"))) {
                if (words.has("lock")) {        // as the dungeon builder names them
                    words.addChild("door", new JsonValue("key"));
                } else if (words.has("key")) {
                    words.addChild("pick", new JsonValue("key"));
                }
                things.put(entity, words);
                heights.put(entity, place.at(entity).y);
            }
        }
        show();
    }

    /** The flag that says a thing has been used. */
    private String used(int entity) {
        return "used." + place.map + "." + world.name(entity);
    }

    boolean isUsed(int entity) {
        return flags.getBool(used(entity), false);
    }

    private void show() {
        for (IntMap.Entry<JsonValue> each : things) {
            JsonValue words = each.value;
            boolean there = !(isUsed(each.key) && (words.has("pick") || words.has("door")))
                    && flags.getBool(words.getString("if", ""), !words.has("if"))
                    && !(words.has("unless") && flags.getBool(words.getString("unless"), false));
            Transform t = world.get(each.key, Transform.class);
            float y = there ? heights.get(each.key) : GONE;
            if (t.position.y != y) {
                t.teleport(t.position.x, y, t.position.z);
            }
        }
    }

    /** Talks to somebody or uses something. */
    boolean use(int target) {
        if (world.has(target, Talker.class)) {
            return talks.start(place.player, target);
        }
        JsonValue words = things.get(target);
        if (words == null || isUsed(target)) {
            return false;
        }
        if (words.has("door") && take(words.getString("door"), 1) == 0) {
            say.accept(engine.strings().get("locked"));
            return false;
        }
        flags.set(used(target), true);
        if (words.has("door")) {
            say.accept(engine.strings().get("unlocked"));
        } else if (words.has("pick")) {
            give(words.getString("pick"), 1);
        } else {
            for (String each : words.getString("chest").split(",")) {
                String[] part = each.split(":");
                give(part[0].trim(), part.length > 1 ? Integer.parseInt(part[1].trim()) : 1);
            }
        }
        show();
        return true;
    }

    // ---- What is told --------------------------------------------------------------------------------------------

    private void got(String item, int count) {
        say.accept(engine.strings().format("got", engine.strings().get(items.get(item).name()), count));
    }

    private void tell(String key, String text) {
        if (!text.isEmpty()) {
            say.accept(engine.strings().format(key, engine.strings().get(text)));
        }
    }

    private void finished(QuestFinished e) {
        tell(e.failed() ? "questOver" : "questDone", quests.quest(e.quest()).title());
        if (!e.failed()) {
            quests.quest(e.quest()).rewards().forEach(this::give);
        }
        show();   // the mill's lantern
    }

    // ---- Keeping it ----------------------------------------------------------------------------------------------

    /** What everybody is without anything on. */
    private void bare() {
        Stats stats = world.get(place.player, Stats.class);
        stats.setBase("damage", 1f);
        stats.setBase("armour", 0f);
    }

    void begin() {
        bare();
        bag().add(items, "knife", 1);
        bag().add(items, "stew", 1);
        gear.equip(place.player, "knife");
    }

    void save(SaveData into) {
        noteWounds();
        flags.save(into.child("flags"));
        bag().save(into.child("bag"));
        worn().save(into.child("worn"));
        Health h = world.get(place.player, Health.class);
        into.set("health", h.current);
        quests.save(into.child("quests"));
        talks.save(into.child("talks"));
    }

    void load(SaveData from) {
        bare();
        flags.load(from.child("flags"));
        bag().load(from.child("bag"), items);
        worn().load(from.child("worn"));
        Health h = world.get(place.player, Health.class);
        h.current = Math.max(1, from.getInt("health", h.max));
        quests.load(from.child("quests"));
        talks.load(from.child("talks"));
    }

    /** What the player wears changes how fast they are. */
    private static final class Speed implements StatBinding {

        @Override
        public float read(World world, int entity) {
            CharacterController c = world.get(entity, CharacterController.class);
            return c == null ? Float.NaN : c.speed;
        }

        @Override
        public void write(World world, int entity, float value) {
            world.get(entity, CharacterController.class).speed = value;
        }
    }
}
