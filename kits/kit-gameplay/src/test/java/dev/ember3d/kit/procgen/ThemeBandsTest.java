package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Themes by depth (F3-091). */
class ThemeBandsTest {

    static final long SEED = 42L;

    static JsonValue areas(String themes) {
        return new JsonReader().parse("{ \"version\": 1, \"areas\": [], \"themes\": " + themes + " }");
    }

    @Test
    void bandsAreReadAndCoverTheirDepthsOnly() {
        ThemeBands bands = ThemeBands.read(areas(
                "{ \"byDepth\": [ [\"forest\", 0, 1], [\"quarry\", 2, 3], [\"ruins\", 4, 99] ] }"), "areas.json");

        assertThat(bands.themeAt(0)).isEqualTo("forest");
        assertThat(bands.themeAt(1)).isEqualTo("forest");
        assertThat(bands.themeAt(3)).isEqualTo("quarry");
        assertThat(bands.themeAt(50)).isEqualTo("ruins");
        assertThat(bands.themeAt(100)).isNull();
        assertThat(ThemeBands.read(new JsonReader().parse("{ \"version\": 1 }"), "areas.json"))
                .isSameAs(ThemeBands.NONE);
    }

    @Test
    void mistakesAreListedWithTheFile() {
        assertThatThrownBy(() -> ThemeBands.read(areas(
                "{ \"byDepth\": [ [\"forest\", 0, 3], [\"quarry\", 2, 5], [\"ruins\", 7, 6], [1, 2] ], \"x\": 1 }"),
                "world/areas.json"))
                .isInstanceOf(ProcgenException.class)
                .hasMessageContaining("world/areas.json, themes: unknown key \"x\"")
                .hasMessageContaining("band 1: overlaps band 0")
                .hasMessageContaining("band 2: depths must have 0 <= from <= to (was 7 to 6)")
                .hasMessageContaining("band 3: must be [theme, from, to]");
    }

    @Test
    void aRuleRefusesABandOfAnUnknownTheme() {
        ThemeBands bands = ThemeBands.of(List.of(new ThemeBands.Band("swamp", 0, 9)));

        assertThatThrownBy(() -> new GroundRule(SEED, TestGround.themes(), Places.NONE, bands))
                .isInstanceOf(ProcgenException.class)
                .hasMessageContaining("theme 'swamp' is not among the themes");
    }

    @Test
    void untaggedAreasTakeTheThemeOfTheirDepthAndTaggedOnesKeepTheirTag() {
        ThemeBands bands = ThemeBands.of(List.of(new ThemeBands.Band("ruins", 0, 2),
                new ThemeBands.Band("forest", 3, 99)));
        GroundRule rule = new GroundRule(SEED, TestGround.themes(), Places.NONE, bands);
        SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);

        int banded = 0;
        for (int room = 0; room < layout.roomCount(); room++) {
            SectorLayout.Room r = layout.room(room);
            String theme = rule.plan(layout, room).theme().id();
            String tag = r.module().tags().stream().filter(t -> t.startsWith("theme:")).findFirst().orElse(null);
            if (tag != null) {
                assertThat(theme).isEqualTo(tag.substring(6));
            } else {
                assertThat(theme).isEqualTo(r.depth() <= 2 ? "ruins" : "forest");
                banded++;
            }
        }
        assertThat(banded).isPositive();
    }

    @Test
    void withoutBandsTheThemesAreAsBefore() {
        GroundRule plain = new GroundRule(SEED, TestGround.themes());
        GroundRule none = new GroundRule(SEED, TestGround.themes(), Places.NONE, ThemeBands.NONE);
        SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);

        for (int room = 0; room < layout.roomCount(); room++) {
            assertThat(none.plan(layout, room).theme().id()).isEqualTo(plain.plan(layout, room).theme().id());
        }
    }
}
