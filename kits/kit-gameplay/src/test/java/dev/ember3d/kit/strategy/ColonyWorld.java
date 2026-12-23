package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.WorldClock;

/** A village that lives by itself, for tests (F3-149). A day is six minutes. */
final class ColonyWorld {

    static final String BUILDINGS = """
            { "version": 1, "resources": ["wood", "wheat", "bread", "plank"], "buildings": {
              "store": { "prefab": "store", "size": [3, 3], "stores": ["wood", "wheat", "bread", "plank"] },
              "hut": { "prefab": "hut", "size": [2, 2], "price": { "wood": 10 }, "seconds": 12 },
              "field": { "prefab": "field", "size": [3, 3], "price": { "wood": 5 }, "seconds": 8 },
              "bakery": { "prefab": "bakery", "size": [2, 2], "price": { "wood": 20 }, "seconds": 15 },
              "mill": { "prefab": "mill", "size": [2, 2], "price": { "wood": 5 }, "seconds": 8 },
              "fire": { "prefab": "fire", "size": [1, 1] } } }""";
    static final String WORK = """
            { "version": 1, "food": { "bread": 0.5 }, "recipes": {
              "wheat": { "kind": "farm", "out": { "wheat": 4 }, "seconds": 12 },
              "bread": { "kind": "cook", "in": { "wheat": 2 }, "out": { "bread": 2 }, "seconds": 6 },
              "plank": { "kind": "craft", "in": { "wood": 1 }, "out": { "plank": 1 }, "seconds": 8 } } }""";

    final EconomyWorld e = new EconomyWorld(BUILDINGS, "{ \"version\": 1, \"units\": {} }");
    final StrategyWorld w = e.w;
    final WorldClock clock = new WorldClock(w.world, w.time, w.events);
    final JobBoard board = new JobBoard(w.world, w.events, 1, e.buildings, e.stocks,
            WorkTypes.parse(new JsonReader().parse(WORK), "work.json", e.types.resources()));
    final ColonistSystem colonists = new ColonistSystem(w.world, board, e.buildings, w.moving, clock, w.events);
    final IntArray people = new IntArray();

    ColonyWorld() {
        clock.minutesPerSecond = 4f;
        clock.set(1, 7f);
        w.world.addSystem(clock);
        w.world.addSystem(board);
        w.world.addSystem(colonists);
        e.addSystems();
        place("store", 28, 28);
    }

    int place(String type, int x, int z) {
        return e.buildings.place(e.types.building(type), x, z, 0, 1);
    }

    /** Fields, a bakery, beds and a fire for so many. */
    ColonyWorld village(int people) {
        for (int i = 0; i < 4; i++) {
            place("field", 14 + 5 * i, 20);
        }
        place("bakery", 24, 26);
        place("bakery", 24, 32);
        for (int i = 0; i < people; i += 2) {
            place("hut", 34 + 3 * (i / 2 % 4), 24 + 4 * (i / 8));
        }
        place("fire", 30, 36);
        e.stocks.of(1).add("bread", people);
        for (int i = 0; i < people; i++) {
            person(30f + i % 5, 33f + i / 5);
        }
        return this;
    }

    int person(float x, float z) {
        int p = e.prefabs.spawn(w.world, "colonist", x, 0f, z);
        people.add(p);
        Colonist c = c(p);
        c.food = 0.6f + 0.04f * (people.size % 10);
        c.rest = 0.6f + 0.05f * (people.size % 8);
        return p;
    }

    Colonist c(int e) {
        return w.world.get(e, Colonist.class);
    }

    float x(int p) {
        return w.world.get(p, Transform.class).position.x;
    }

    /** Hours of the game. */
    void hours(float hours) {
        w.ticks(Math.round(hours * 60f / clock.minutesPerSecond * 60f));
    }

    boolean notice(Notice.Kind kind) {
        for (Notice n : colonists.notices()) {
            if (n.kind() == kind) {
                return true;
            }
        }
        return false;
    }
}
