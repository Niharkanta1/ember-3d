package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.internal.EnvironmentTestSupport.Files;
import org.junit.jupiter.api.Test;

/** Which post effects of an environment run at a graphics level and in a tier (F3-124). */
class TierFilterTest {

    private final Files files = new Files().file("env.a", "{ 'version': 2, 'post': [ { 'shader': 'ember.glow' }, "
            + "{ 'shader': 'ember.vignette', 'from': 'MEDIUM' }, { 'shader': 'ember.edges', 'from': 'HIGH' }, "
            + "{ 'shader': 'ember.fade', 'from': 'SEMIREALISTIC' }, "
            + "{ 'shader': 'ember.grade', 'from': 'LOW_POLY' } ] }");

    private String at(QualityTier tier, GraphicsLevel level, boolean on) {
        files.stage.setPostShaders(files.library::postShader, tier);
        files.stage.setLevel(level, on);
        files.stage.show("env.a");
        files.frame(0f);
        return files.effects().replace("ember.", "");
    }

    @Test
    void anEntryRunsFromItsLevelOrTierUp() {
        assertThat(at(QualityTier.LOW_POLY, GraphicsLevel.LOW, true)).isEqualTo("glow grade");
        assertThat(at(QualityTier.LOW_POLY, GraphicsLevel.MEDIUM, true)).isEqualTo("glow vignette grade");
        assertThat(at(QualityTier.LOW_POLY, GraphicsLevel.HIGH, true)).isEqualTo("glow vignette edges grade");
        assertThat(at(QualityTier.SEMIREALISTIC, GraphicsLevel.LOW, true)).isEqualTo("glow fade grade");
    }

    @Test
    void thePlayersSettingsGoOverIt() {
        assertThat(at(QualityTier.SEMIREALISTIC, GraphicsLevel.HIGH, false)).isEmpty();
        assertThat(at(QualityTier.LOW_POLY, GraphicsLevel.LOW, true)).as("and back").isEqualTo("glow grade");
    }
}
