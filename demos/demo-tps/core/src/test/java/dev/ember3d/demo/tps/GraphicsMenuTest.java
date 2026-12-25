package dev.ember3d.demo.tps;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.QualityTier;
import dev.ember3d.save.SaveData;
import org.junit.jupiter.api.Test;

/** What the graphics page changes, and that it is kept (F3-164, criterion 4). */
class GraphicsMenuTest {

    private static GraphicsSettings filled(DockGraphics g) {
        GraphicsSettings s = GraphicsSettings.of(g.level, QualityTier.SEMIREALISTIC);
        g.fill(s);
        return s;
    }

    @Test
    void everyChoiceReachesTheSettings() {
        DockGraphics g = DockGraphics.read(new SaveData(), GraphicsLevel.HIGH);
        GraphicsSettings before = filled(g);
        assertThat(before.shadowMapSize).isPositive();
        g.nextSamples();
        assertThat(filled(g).samples).isNotEqualTo(before.samples);
        g.nextShadows();
        GraphicsSettings none = filled(g);
        assertThat(none.shadowMapSize).isZero();
        assertThat(none.spotShadows).isZero();
        g.nextShadows();
        assertThat(filled(g).shadowMapSize).isBetween(1, 1024);
        g.nextOcclusion();
        assertThat(filled(g).occlusion).isNotEqualTo(before.occlusion);
        g.motionBlur = !g.motionBlur;
        assertThat(filled(g).motionBlur).isNotEqualTo(before.motionBlur);
    }

    @Test
    void aLevelSetsTheOthersAndAllIsKept() {
        DockGraphics g = DockGraphics.read(new SaveData(), GraphicsLevel.HIGH);
        g.nextLevel();
        assertThat(g.level).isNotEqualTo(GraphicsLevel.HIGH);
        g.nextSamples();
        g.brightness = -2;
        g.view = 75;
        SaveData store = new SaveData();
        g.write(store);
        DockGraphics read = DockGraphics.read(SaveData.parse(store.toJson()), GraphicsLevel.HIGH);
        assertThat(read.level).isEqualTo(g.level);
        assertThat(read.samples).isEqualTo(g.samples);
        assertThat(read.shadows).isEqualTo(g.shadows);
        assertThat(read.brightness).isEqualTo(-2);
        assertThat(read.view).isEqualTo(75);
    }

    @Test
    void nonsenseInTheFileIsLeftOut() {
        SaveData store = new SaveData().set("dock.level", "ULTRA").set("dock.samples", 3).set("dock.fieldOfView", 300);
        DockGraphics g = DockGraphics.read(store, GraphicsLevel.MEDIUM);
        assertThat(g.level).isEqualTo(GraphicsLevel.MEDIUM);
        assertThat(g.samples).isIn(1, 2, 4);
        assertThat(g.view).isEqualTo(DockGraphics.MOST_VIEW);
    }
}
