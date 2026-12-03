package dev.ember3d.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.junit.jupiter.api.Test;

class EngineConfigTest {

    @Test
    void defaultsAreValid() {
        assertThatCode(() -> new EngineConfig().validate()).doesNotThrowAnyException();
    }

    @Test
    void reportsEveryInvalidFieldAtOnce() {
        EngineConfig config = new EngineConfig();
        config.qualityTier = null;
        config.fixedStep = 0.5f;
        config.maxCatchUpSteps = 0;
        config.assetManifest = " ";

        EngineConfigException e = catchThrowableOfType(EngineConfigException.class, config::validate);

        assertThat(e.problems()).containsExactly(
                "fixedStep must be > 0 and <= 0.25 seconds (was 0.5)",
                "maxCatchUpSteps must be between 1 and 60 (was 0)",
                "qualityTier must be set (was null)",
                "assetManifest must be a non-empty path (was \" \")");
        assertThat(e.getMessage()).startsWith("Invalid EngineConfig:").contains("qualityTier").contains("assetManifest");
    }

    @Test
    void boundaryValuesAreAccepted() {
        EngineConfig config = new EngineConfig();
        config.fixedStep = EngineConfig.MAX_FIXED_STEP;
        config.maxCatchUpSteps = EngineConfig.MAX_CATCH_UP_LIMIT;

        assertThatCode(config::validate).doesNotThrowAnyException();
    }

    @Test
    void uiReferenceSizeAndNullManifestAreRejected() {
        EngineConfig config = new EngineConfig();
        config.uiWidth = 0;
        config.assetManifest = null;

        assertThat(catchThrowableOfType(EngineConfigException.class, config::validate).problems()).containsExactly(
                "assetManifest must be a non-empty path (was null)",
                "uiWidth and uiHeight must be > 0 (was 0x360)");
    }

    @Test
    void hotReloadNeedsTheFolderItWatches() {
        EngineConfig config = new EngineConfig();
        config.devMode = true;
        config.assetWatcher = new dev.ember3d.assets.AssetWatcher() {
            @Override
            public void drainChanges(java.util.function.Consumer<String> changedPath) {
            }

            @Override
            public void close() {
            }
        };
        config.assetsDir = " ";
        EngineConfigException e = catchThrowableOfType(EngineConfigException.class, config::validate);
        assertThat(e.problems()).containsExactly("assetsDir must be null or an absolute folder (was \" \")");

        config.assetsDir = null;
        e = catchThrowableOfType(EngineConfigException.class, config::validate);
        assertThat(e.problems()).singleElement().asString().startsWith("assetWatcher needs assetsDir");

        config.devMode = false;
        assertThatCode(config::validate).as("ignored outside dev builds").doesNotThrowAnyException();
    }

    @Test
    void defaultsForThreeD() {
        EngineConfig config = new EngineConfig();
        assertThat(config.qualityTier).isEqualTo(dev.ember3d.render.QualityTier.LOW_POLY);
        assertThat(config.uiMode).isEqualTo(dev.ember3d.ui.UiMode.SCREEN);
        assertThat(new int[] {config.uiWidth, config.uiHeight}).containsExactly(640, 360);
        assertThat(config.toString()).contains("qualityTier=LOW_POLY");
    }
}
