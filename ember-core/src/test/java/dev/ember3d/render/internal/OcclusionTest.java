package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Occlusion;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What can be said about darker corners (F3-157) without a graphics card; runOcclusionChecks has the pictures. */
class OcclusionTest {

    private final List<String> problems = new ArrayList<>();

    private EnvironmentFile read(String json) {
        return EnvironmentFile.read(new JsonReader().parse(json.replace('\'', '"')), problems);
    }

    @Test
    void anEnvironmentFileCanHaveItsOwn() {
        EnvironmentFile f = read("{ 'version': 2, 'occlusion': { 'radius': 1.5 } }");
        assertThat(problems).isEmpty();
        assertThat(f.occlusion.radius()).isEqualTo(1.5f);
        assertThat(f.occlusion.strength()).isEqualTo(1f);
        assertThat(read("{ 'version': 2 }").occlusion).isNull();

        read("{ 'version': 2, 'occlusion': { 'radius': 0, 'strength': 2, 'size': 1 } }");
        assertThat(problems).containsExactlyInAnyOrder("occlusion: unknown key \"size\" (known: radius, strength)",
                "occlusion: \"radius\" must be from 0.01 to 10 (was 0)",
                "occlusion: \"strength\" must be from 0 to 1 (was 2)");
    }

    @Test
    void lowHasNoneAndTheOthersMoreAndMore() {
        assertThat(GraphicsSettings.of(GraphicsLevel.LOW).occlusion).isZero();
        assertThat(GraphicsSettings.of(GraphicsLevel.MEDIUM).occlusion).isEqualTo(1);
        assertThat(GraphicsSettings.of(GraphicsLevel.HIGH).occlusion).isEqualTo(2);
    }

    @Test
    void theStandardValuesComeBack() {
        Occlusion o = new Occlusion();
        o.enabled = false;
        o.radius = 3f;
        o.strength = 0f;
        o.reset();
        assertThat(o.enabled).isTrue();
        assertThat(o.radius).isEqualTo(0.6f);
        assertThat(o.strength).isEqualTo(1f);

        Lighting l = new Lighting();
        l.contactShadows = 0f;
        assertThat(l.reset().contactShadows).isEqualTo(0.2f);
    }
}
