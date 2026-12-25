package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.render.internal.MaterialLibrary;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Materials made in code and per-entity overrides (F3-011): values, defaults, render state and misuse. */
class MaterialTest {

    private final MaterialLibrary materials = new MaterialLibrary(QualityTier.LOW_POLY, false);

    @Test
    void aCodeMadeMaterialStartsWithTheShaderDefaults() {
        Material toon = materials.create("ember.toon");

        assertThat(toon.id()).isNull();
        assertThat(toon.shader()).isEqualTo("ember.toon");
        assertThat(toon.getFloat("bands")).isEqualTo(3f);
        assertThat(toon.has("bands")).isFalse();
        assertThat(toon.getColor("rimColor", new Color())).isEqualTo(Color.WHITE);
        assertThat(toon.blend()).isEqualTo(Material.Blend.OPAQUE);
        assertThat(toon.cull()).isEqualTo(Material.Cull.BACK);
        assertThat(toon.depthTest()).isTrue();
        assertThat(toon.depthWrite()).isTrue();
        assertThat(toon.queue()).isZero();
        assertThat(toon.occlusion()).isTrue();
        assertThat(toon.setOcclusion(false).occlusion()).isFalse();

        toon.set("bands", 5f).set("rimColor", Color.RED).setBlend(Material.Blend.ADDITIVE).setCull(Material.Cull.NONE)
                .setDepthWrite(false).setQueue(3);

        assertThat(toon.getFloat("bands")).isEqualTo(5f);
        assertThat(toon.has("bands")).isTrue();
        assertThat(toon.getColor("rimColor", new Color())).isEqualTo(Color.RED);
        assertThat(toon.blend()).isEqualTo(Material.Blend.ADDITIVE);
        assertThat(toon.cull()).isEqualTo(Material.Cull.NONE);
        assertThat(toon.depthWrite()).isFalse();
        assertThat(toon.queue()).isEqualTo(3);
        assertThat(materials.createdCount()).isEqualTo(1);
    }

    @Test
    void parametersAreListedInDeclarationOrderWithTheirTypes() {
        Material toon = materials.create("ember.toon");

        assertThat(toon.paramCount()).isEqualTo(10);
        assertThat(toon.paramName(0)).isEqualTo("bands");
        assertThat(toon.paramType(0)).isEqualTo("float");
        assertThat(toon.paramName(5)).isEqualTo("rimColor");
        assertThat(toon.paramType(5)).isEqualTo("color");
    }

    @Test
    void misuseExplainsItself() {
        Material toon = materials.create("ember.toon");

        assertThatThrownBy(() -> toon.set("band", 4f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Material (made in code) (shader 'ember.toon') has no parameter 'band'; parameters: "
                        + "bands, bandSoftness, highlightThreshold, highlightStrength, shadowBrightness, rimColor, "
                        + "rimWidth, rimStrength, seeThrough, tinted");
        assertThatThrownBy(() -> toon.set("rimColor", 1f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parameter 'rimColor' of shader 'ember.toon' is a color; set(name, Color) or "
                        + "set(name, r, g, b, a)");
        assertThatThrownBy(() -> toon.setTexture("bands", "tex.a")).hasMessageContaining("is a float; set(name, value)");
        assertThatThrownBy(() -> materials.create("ember.glass")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown built-in shader 'ember.glass'; built-in shaders: ember.pbr, ember.toon, "
                        + "ember.unlit, ember.emissive, ember.water, ember.dissolve, ember.scroll, ember.rim, "
                        + "ember.hologram, ember.grass, ember.ground, ember.greybox, ember.terrain, "
                        + "ember.terrain_pbr, ember.surface, ember.surface_worn, "
                        + "ember.sight, ember.scope; built-in post effects: ember.glow, ember.pixelate, "
                        + "ember.grade, ember.vignette, ember.fade, ember.edges, ember.fxaa, "
                        + "ember.focus, ember.motion");

        materials.destroy(toon);

        assertThat(materials.createdCount()).isZero();
        assertThatThrownBy(() -> toon.set("bands", 2f)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Material (made in code, shader 'ember.toon') was destroyed");
    }

    @Test
    void overridesKeepTheirTypesAndCanBeRemoved() {
        MaterialParams p = new MaterialParams().set("flash", 1f).set("offset", 1f, 2f).set("dir", 0f, 1f, 0f)
                .set("tint", Color.GREEN).setTexture("mask", "tex.mask");

        assertThat(p.size()).isEqualTo(5);
        assertThat(p.getFloat("flash")).isEqualTo(1f);
        assertThat(p.getColor("dir", new Color())).isEqualTo(new Color(0f, 1f, 0f, 0f));
        assertThat(p.getColor("tint", new Color())).isEqualTo(Color.GREEN);
        assertThat(p.getTexture("mask")).isEqualTo("tex.mask");
        assertThat(p.getFloat("missing")).isZero();
        assertThat(p.getColor("missing", new Color(Color.BLUE))).as("unchanged").isEqualTo(Color.BLUE);

        p.remove("offset");

        assertThat(p.has("offset")).isFalse();
        assertThat(p.getFloat("dir")).as("later values keep their names after a removal").isZero();
        assertThat(p.getColor("tint", new Color())).isEqualTo(Color.GREEN);
        assertThat(new MaterialParams().set(p).getTexture("mask")).isEqualTo("tex.mask");
        assertThat(p.clear().size()).isZero();
        assertThatThrownBy(() -> p.set(" ", 1f)).hasMessage("Parameter name must not be blank");
        assertThatThrownBy(() -> p.setTexture("mask", "")).hasMessage("Texture ID for parameter 'mask' must not be blank");
    }

    @Test
    void settingAndReadingExistingValuesDoesNotAllocate() {
        MaterialParams p = new MaterialParams().set("flash", 0f).set("tint", Color.WHITE);
        Material m = materials.create("ember.toon").set("bands", 3f);
        Color color = new Color();
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        threads.getThreadAllocatedBytes(id);
        long allocated = Long.MAX_VALUE;
        for (int window = 0; window < 5; window++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 10_000; i++) {
                p.set("flash", Math.max(0f, p.getFloat("flash") - 0.01f));
                p.set("tint", color.set(1f, 0f, 0f, 1f));
                p.getColor("tint", color);
                m.set("bands", 3f + (i & 1));
                m.getFloat("rimWidth");
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes allocated by 10000 frames of updates (fewest of five windows)").isZero();
    }
}
