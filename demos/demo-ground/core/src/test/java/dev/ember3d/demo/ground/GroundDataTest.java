package dev.ember3d.demo.ground;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.Places;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.Theme;
import dev.ember3d.kit.procgen.Themes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The demo's areas, rules and themes read and make ground (F3-078). */
class GroundDataTest {

    static JsonValue read(String path) throws IOException {
        return new JsonReader().parse(Files.readString(Path.of("assets", path)));
    }

    /** A JSON asset by its ID in the manifest. */
    static JsonValue asset(String id) {
        try {
            for (JsonValue v = read("manifest.json").get("assets").child; v != null; v = v.next) {
                if (v.getString("id").equals(id)) {
                    return read(v.getString("path"));
                }
            }
            return null;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void theDataMakesSectorsOfAllThreeThemes() throws IOException {
        Themes themes = Themes.of(
                Theme.parse("forest", read("themes/forest.theme.json"), "forest"),
                Theme.parse("quarry", read("themes/quarry.theme.json"), "quarry"),
                Theme.parse("ruins", read("themes/ruins.theme.json"), "ruins"));
        Places places = GroundWorldData.places(GroundDataTest::asset);
        SectorGenerator generator = GroundWorldData.generator(GroundDataTest::asset, places);
        GroundRule rule = new GroundRule(7L, themes, places);
        Set<String> seen = new HashSet<>();
        int areas = 0;
        for (int sx = -1; sx <= 1; sx++) {
            for (int sz = -1; sz <= 1; sz++) {
                SectorLayout layout = generator.generate(7L, sx, sz);
                for (int r = 0; r < layout.roomCount(); r++) {
                    AreaPlan plan = rule.plan(layout, r);
                    seen.add(plan.theme().id());
                    assertThat(plan.gates()).isNotEmpty();
                    areas++;
                }
            }
        }
        assertThat(seen).containsExactlyInAnyOrder("forest", "quarry", "ruins");
        assertThat(areas).isGreaterThan(80);
        SectorLayout home = generator.generate(7L, 0, 0);
        assertThat(rule.plan(home, home.safeRoom()).theme().id()).isEqualTo("forest");
    }
}
