package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.junit.jupiter.api.Test;

/** Reading generation rules (F3-038). */
class ProcgenRulesTest {

    @Test
    void rulesAreReadWithDefaults() {
        ProcgenRules rules = TestModules.rules("""
                { "version": 1, "rooms": [5, 9], "modules": ["room.a", "room.b"],
                  "specials": [ { "role": "boss", "place": "Deepest", "lock": "key.boss" }, { "role": "shop" } ] }""");

        assertThat(rules.grid()).isEqualTo(8);
        assertThat(rules.minRooms()).isEqualTo(5);
        assertThat(rules.maxRooms()).isEqualTo(9);
        assertThat(rules.modules()).containsExactly("room.a", "room.b");
        assertThat(rules.safeRole()).isEqualTo("safe");
        assertThat(rules.fillRole()).isEqualTo("normal");
        assertThat(rules.edgeTag()).isEqualTo("door");
        assertThat(rules.specials()).containsExactly(
                new ProcgenRules.Special("boss", ProcgenRules.Placement.DEEPEST, "key.boss"),
                new ProcgenRules.Special("shop", ProcgenRules.Placement.RANDOM, null));
    }

    @Test
    void everyProblemIsReportedTogether() {
        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> TestModules.rules("""
                { "version": 2, "grid": 40, "rooms": [2, 1], "modules": ["room.a", "room.a", 3],
                  "safe": "", "colour": "red",
                  "specials": [ { "place": "middle", "size": 2 }, 7 ] }"""));

        assertThat(e.getMessage()).startsWith("Rules 'test rules' are invalid");
        assertThat(e.problems()).containsExactly(
                "test rules: unknown key \"colour\"",
                "test rules: \"version\" must be 1",
                "test rules: \"grid\" must be 3 to 32 cells (was 40)",
                "test rules: \"rooms\" must have 1 <= min <= max (was [2, 1])",
                "test rules: module \"room.a\" is listed twice",
                "test rules: \"modules\" entries must be asset IDs",
                "test rules: \"safe\" must be text",
                "test rules, special 0: unknown key \"size\"",
                "test rules, special 0: \"role\" is required",
                "test rules, special 0: \"place\" must be deepest, random or leaf (was \"middle\")",
                "test rules, special 1: must be an object");
    }

    @Test
    void theRoomRangeMustHoldTheSafeRoomAndSpecials() {
        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> TestModules.rules("""
                { "version": 1, "rooms": [2, 4], "modules": ["room.a"],
                  "specials": [ { "role": "boss" }, { "role": "shop" } ] }"""));

        assertThat(e.problems()).containsExactly(
                "test rules: \"rooms\" min must be at least 1 + the number of specials (3)");
    }
}
