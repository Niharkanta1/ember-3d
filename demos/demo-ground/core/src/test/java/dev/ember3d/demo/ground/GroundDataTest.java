package dev.ember3d.demo.ground;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.ProcgenRules;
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

    @Test
    void theDataMakesSectorsOfAllThreeThemes() throws IOException {
        Themes themes = Themes.of(
                Theme.parse("forest", read("themes/forest.theme.json"), "forest"),
                Theme.parse("quarry", read("themes/quarry.theme.json"), "quarry"),
                Theme.parse("ruins", read("themes/ruins.theme.json"), "ruins"));
        SectorGenerator generator = new SectorGenerator(ProcgenRules.parse(read("world/rules.json"), "rules"),
                AreaModules.parse(read("world/areas.json"), "areas"));
        GroundRule rule = new GroundRule(7L, themes);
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
