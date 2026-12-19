package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import org.junit.jupiter.api.Test;

/** Reading ground cover rules (F3-080). */
class CoverRulesTest {

    @Test
    void theFileGivesItsGrassAndTreeKindsWithTheirDefaults() {
        CoverRules rules = TestCover.forest();

        assertThat(rules.grass()).extracting(CoverRules.Grass::kind).containsExactly("tall", "short");
        CoverRules.Grass tall = rules.grass().get(0);
        assertThat(tall.meadowOnly()).isTrue();
        assertThat(tall.tints()).containsExactly(3, 4);
        assertThat(tall.sizeMin()).isEqualTo(0.8f);
        assertThat(rules.grass().get(1).meadowOnly()).isFalse();
        assertThat(rules.trees()).extracting(CoverRules.Tree::kind).containsExactly("palm", "broadleaf", "bush");
        CoverRules.Tree bush = rules.trees().get(2);
        assertThat(bush.trunk()).isNull();
        assertThat(bush.slope()).isEqualTo(30f);
        assertThat(bush.nearWater()).as("not set").isNegative();
        assertThat(rules.trees().get(0).jungle()).isNegative();
    }

    @Test
    void everyMistakeIsListedWithItsPlace() {
        String bad = """
                { "grass": [ { "kind": "a", "model": "m", "material": "x", "density": 9, "hue": 1,
                               "tints": [0, 8], "size": [1.4, 0.6] },
                             { "model": "m", "material": "x", "density": 1, "meadow": 2 } ],
                  "trees": [ { "kind": "t", "model": "m", "spacing": 1, "nearWater": 20, "canopy": -1 } ],
                  "bushes": [] }
                """;
        assertThatThrownBy(() -> CoverRules.parse(new JsonReader().parse(bad), "bad.cover.json"))
                .isInstanceOf(ProcgenException.class)
                .hasMessageContaining("bad.cover.json: unknown field \"bushes\"")
                .hasMessageContaining("grass 0: unknown field \"hue\"")
                .hasMessageContaining("grass 0: density must be over 0 and at most 6.25 tufts per m² (was 9)")
                .hasMessageContaining("grass 0: tint 1 must be 0 to 7 (was 8)")
                .hasMessageContaining("grass 0: size must be [min, max] within 0.5 to 1.5 (was [1.4, 0.6])")
                .hasMessageContaining("grass 1: needs \"kind\"")
                .hasMessageContaining("grass 1: meadow must be 0 to 1 (was 2)")
                .hasMessageContaining("tree 0: spacing must be at least 1.6 m (was 1)")
                .hasMessageContaining("tree 0: nearWater must be over 0 and at most 8 m (was 20)")
                .hasMessageContaining("tree 0: canopy must be 0 to 6 m (was -1)");
        assertThatThrownBy(() -> CoverRules.parse(new JsonReader().parse("{ \"version\": 1 }"), "empty.json"))
                .hasMessageContaining("empty.json: needs \"grass\" or \"trees\"");
    }

    @Test
    void aThemeTakesTheGrassOfOneFileAndTheTreesOfAnother() {
        CoverRules forest = TestCover.forest();
        CoverRules other = CoverRules.parse(new JsonReader().parse(
                "{ \"trees\": [ { \"kind\": \"pine\", \"model\": \"model.pine\" } ] }"), "pines.cover.json");

        CoverRules both = CoverRules.combine(forest, other);

        assertThat(both.grass()).isEqualTo(forest.grass());
        assertThat(both.trees()).extracting(CoverRules.Tree::kind).containsExactly("pine");
        assertThat(both.source()).isEqualTo("forest.cover.json + pines.cover.json");
        assertThat(CoverRules.combine(null, forest).grass()).isEmpty();
    }
}
