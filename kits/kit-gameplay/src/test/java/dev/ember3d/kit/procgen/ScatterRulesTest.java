package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import org.junit.jupiter.api.Test;

/** Reading scatter rules (F3-079). */
class ScatterRulesTest {

    static ScatterRules parse(String json) {
        return ScatterRules.parse(new JsonReader().parse(json), "test.scatter.json");
    }

    @Test
    void theExampleReadsWithEveryField() {
        ScatterRules rules = TestScatter.forest();
        assertThat(rules.entryCount()).isEqualTo(4);
        ScatterEntry barrels = rules.entry(0);
        assertThat(barrels.prefabs()).containsExactly("prefab.barrel");
        assertThat(barrels.countMin()).isEqualTo(4);
        assertThat(barrels.countMax()).isEqualTo(8);
        assertThat(barrels.perArea()).isTrue();
        assertThat(barrels.groupMin()).isEqualTo(2);
        assertThat(barrels.groupMax()).isEqualTo(4);
        assertThat(barrels.groupSpread()).isEqualTo(1.2f);
        assertThat(barrels.slope()).isEqualTo(5f);
        assertThat(barrels.near()).containsEntry(ScatterEntry.Near.CLIFF, 6f);
        assertThat(barrels.tag()).isEqualTo("barrels");
        assertThat(rules.entry(1).turn()).isEqualTo(ScatterEntry.Turn.FACE_CLIFF);
        ScatterEntry mixed = rules.entry(2);
        assertThat(mixed.prefabs()).containsExactly("prefab.crate", "prefab.ball");
        assertThat(mixed.weights()).containsExactly(3, 1);
        assertThat(mixed.perArea()).isFalse();
        assertThat(mixed.away()).containsEntry(ScatterEntry.Near.WATER, 2f);
        ScatterEntry loot = rules.entry(3);
        assertThat(loot.isLoot()).isTrue();
        assertThat(loot.layer()).isEqualTo(ScatterEntry.Layer.ITEM);
        assertThat(loot.near()).containsEntry(ScatterEntry.Near.DETOUR, 8f);
    }

    @Test
    void leftOutFieldsTakeTheirDefaults() {
        ScatterEntry e = parse("{ \"entries\": [ { \"prefab\": \"p\", \"count\": [1, 1] } ] }").entry(0);
        assertThat(e.spacing()).isEqualTo(1f);
        assertThat(e.slope()).isEqualTo(30f);
        assertThat(e.turn()).isEqualTo(ScatterEntry.Turn.RANDOM);
        assertThat(e.layer()).isEqualTo(ScatterEntry.Layer.PROP);
        assertThat(e.groupMin()).isEqualTo(1);
        assertThat(e.groupMax()).isEqualTo(1);
        assertThat(e.near()).isEmpty();
        assertThat(e.away()).isEmpty();
        assertThat(e.tag()).isNull();
    }

    @Test
    void aGroupIsNamedByItsTag() {
        ScatterEntry e = parse("{ \"entries\": [ { \"prefab\": \"p\", \"count\": [1, 1],"
                + " \"near\": { \"group:barrels\": 3 } } ] }").entry(0);
        assertThat(e.nearGroup()).containsEntry("barrels", 3f);
    }

    @Test
    void everyMistakeIsListedWithItsEntry() {
        assertThatThrownBy(() -> parse("""
                { "entries": [
                  { "prefab": "p", "count": [3, 1], "align": "slope" },
                  { "prefab": "p", "loot": "l", "count": [1, 1], "slope": 95 },
                  { "loot": "l", "count": [1, 1], "near": { "detour": 4, "sky": 2 } },
                  { "prefab": "p", "per100": [1, 2], "turn": "spin", "layer": "floor" },
                  { "prefab": "p", "count": [1, 1], "away": { "detour": 3, "group:x": 2 },
                    "groups": { "size": [0, 2], "spread": 0 } }
                ] }
                """)).isInstanceOf(ProcgenException.class)
                .hasMessageContaining("Scatter rules are invalid")
                .hasMessageContaining("test.scatter.json: entry 0: unknown field \"align\"")
                .hasMessageContaining("entry 0: count must be [min, max]")
                .hasMessageContaining("entry 1: needs exactly one of \"prefab\", \"prefabs\" and \"loot\"")
                .hasMessageContaining("entry 1: slope must be 0 to 90")
                .hasMessageContaining("entry 2: near knows cliff")
                .hasMessageContaining("entry 2: near.detour must be over 6.0 m")
                .hasMessageContaining("entry 3: turn must be")
                .hasMessageContaining("entry 3: layer must be")
                .hasMessageContaining("entry 4: away knows cliff")
                .hasMessageContaining("entry 4: away cannot name a group")
                .hasMessageContaining("entry 4: groups.size must be")
                .hasMessageContaining("entry 4: groups.spread must be over 0");
    }

    @Test
    void aFileWithoutEntriesOrOfAnotherVersionIsRefused() {
        assertThatThrownBy(() -> parse("{ \"version\": 2 }")).isInstanceOf(ProcgenException.class)
                .hasMessageContaining("version 2 is not known")
                .hasMessageContaining("needs \"entries\", a list");
    }
}
