package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.junit.jupiter.api.Test;

/** What a dungeon's rules file may say (F3-111). */
class DungeonRulesTest {

    @Test
    void whatIsLeftOutHasADefault() {
        DungeonRules rules = TestDungeons.rules("""
                { "version": 1, "size": [30, 24], "rooms": 6, "roles": [ { "role": "in", "place": "start" } ],
                  "tiles": { "set": "tileset.a", "floor": "stone" }, "prefabs": { "door": "prefab.door" } }""");
        assertThat(rules.storeys()).isEqualTo(1);
        assertThat(rules.rooms()).isEqualTo(new DungeonRules.Range(6, 6));
        assertThat(rules.roomSize()).isEqualTo(new DungeonRules.Range(4, 8));
        assertThat(rules.corridor()).isEqualTo(2);
        assertThat(rules.border()).isEqualTo(2);
        assertThat(rules.loops()).isEqualTo(150);
        assertThat(rules.fill()).isEqualTo("normal");
        assertThat(rules.tiles().corridor()).isEqualTo("stone");
        assertThat(rules.tiles().locked()).isEqualTo("door");
        assertThat(rules.locked()).isEqualTo("prefab.door");
        assertThat(rules.key()).isNull();
        assertThat(rules.contents("in")).isEmpty();
    }

    @Test
    void everythingIsReadAsWritten() {
        DungeonRules rules = TestDungeons.rules(TestDungeons.CRYPT);
        assertThat(rules.role("boss")).isEqualTo(new DungeonRules.Role("boss", DungeonRules.Place.FAR,
                new DungeonRules.Range(1, 1), new DungeonRules.Range(8, 10), -1, "key.boss"));
        assertThat(rules.role("normal")).isNull();
        assertThat(rules.contents("normal").get(1).chance()).isEqualTo(700);
        assertThat(rules.contents("treasure").get(0).loot()).isEqualTo("loot.gold");
        assertThat(rules.prefabs()).containsExactlyInAnyOrder("prefab.gate", "prefab.key", "prefab.rat", "prefab.bat",
                "prefab.barrel");
    }

    @Test
    void everyProblemIsSaidAtOnce() {
        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> TestDungeons.rules("""
                { "version": 2, "size": [30], "rooms": [5, 3], "corridor": 2, "border": 1, "loops": 2, "sizes": 1,
                  "roles": [ { "role": "in", "place": "start", "lock": "k" }, { "role": "b", "place": "end" },
                             { "role": "b", "storey": 4 } ],
                  "contents": { "zoo": [], "b": [ { "count": 1 } ] }, "tiles": { "floor": "f" } }"""));
        assertThat(String.join("\n", e.problems())).contains("\"version\" must be 1", "\"size\" must be",
                "\"rooms\" must be a whole number or", "\"border\" must be at least", "\"loops\" must be 0 to 1",
                "unknown key \"sizes\"", "the start cannot be locked", "one of start, far, aside, near, any",
                "is there twice", "\"storey\" must be 0 to 0", "no role has this name", "needs a \"prefab\"",
                "\"set\" is required");
    }
}
