package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.RoomModule;
import java.util.List;

/** Three rule files for the dungeon tests (F3-111): small and plain, large with everything, and tight with modules. */
final class TestDungeons {

    static final String CELLAR = """
            { "version": 1, "size": [30, 24], "rooms": [6, 8], "roomSize": [3, 6], "corridor": 1,
              "roles": [ { "role": "start", "place": "start" }, { "role": "boss", "place": "far" } ],
              "tiles": { "set": "tileset.test" } }
            """;

    static final String CRYPT = """
            { "version": 1, "size": [64, 64], "storeys": 2, "rooms": [38, 44], "roomSize": [4, 8],
              "corridor": 2, "loops": 0.25, "stairs": { "count": [1, 3], "length": 3 },
              "roles": [
                { "role": "start", "place": "start", "storey": 0 },
                { "role": "boss", "place": "far", "size": [8, 10], "lock": "key.boss" },
                { "role": "treasure", "place": "aside", "count": [2, 3], "lock": "key.gold" },
                { "role": "shop", "place": "near" },
                { "role": "shrine", "count": [0, 2] } ],
              "contents": {
                "normal": [ { "prefab": ["prefab.rat", "prefab.bat"], "count": [0, 2], "every": 20 },
                            { "prefab": "prefab.barrel", "count": [1, 3], "chance": 0.7, "at": "wall" } ],
                "treasure": [ { "loot": "loot.gold", "at": "middle" } ] },
              "tiles": { "set": "tileset.test" }, "prefabs": { "locked": "prefab.gate", "key": "prefab.key" } }
            """;

    static final String VAULTS = """
            { "version": 1, "size": [48, 40], "storeys": 3, "rooms": [15, 20], "roomSize": [3, 7],
              "corridor": 2, "border": 3, "loops": 0.1,
              "roles": [
                { "role": "start", "place": "start" },
                { "role": "boss", "place": "far", "lock": "key.a" },
                { "role": "vault", "place": "aside", "count": 2, "lock": "key.b" } ],
              "modules": ["room.den", "room.vault", "room.hall"], "moduleShare": 0.3,
              "tiles": { "set": "tileset.test" } }
            """;

    static final List<RoomModule> MODULES = List.of(
            TestModules.module("room.den", "boss", 6, 5, 1f, TestModules.s(2, 4, 0)),
            TestModules.module("room.vault", "vault", 3, 4, 1f, TestModules.s(1, 0, 2), TestModules.s(2, 2, 1)),
            TestModules.module("room.hall", "normal", 7, 4, 1f, TestModules.s(3, 0, 2), TestModules.s(3, 3, 0),
                    TestModules.s(0, 1, 3)));

    private TestDungeons() {
    }

    static DungeonRules rules(String json) {
        return DungeonRules.parse(new JsonReader().parse(json), "test dungeon");
    }

    static DungeonGenerator generator(String json) {
        return new DungeonGenerator(rules(json), MODULES);
    }
}
