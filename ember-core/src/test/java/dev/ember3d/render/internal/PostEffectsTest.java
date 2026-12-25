package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.QualityTier;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * The post effect chain without GL (F3-014): list order, parameter checks and messages, material and post shaders
 * kept apart, the frame's plan and target sizes. The GL side runs in {@code demo-shaders} on desktop and the phone.
 */
class PostEffectsTest {

    final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, true);
    final PostChain chain = new PostChain(library);

    @Test
    void effectsRunInListOrderAndCanBeInsertedFoundAndRemoved() {
        PostEffect glow = chain.add("ember.glow");
        PostEffect fade = chain.add("ember.fade");
        PostEffect grade = chain.insert(1, "ember.grade");
        PostEffect second = chain.add("ember.vignette");
        PostEffect vignette = chain.insert(0, "ember.vignette");

        assertThat(chain.size()).isEqualTo(5);
        assertThat(chain.get(0)).isSameAs(vignette);
        assertThat(chain.get(2)).isSameAs(grade);
        assertThat(chain.find("ember.vignette")).as("the first of that shader").isSameAs(vignette);
        assertThat(chain.find("ember.pixelate")).isNull();
        assertThat(glow.shader()).isEqualTo("ember.glow");

        assertThat(chain.remove(second)).isTrue();
        assertThat(chain.remove(second)).isFalse();
        assertThat(chain.get(3)).isSameAs(fade);
        assertThatThrownBy(() -> chain.get(4)).isInstanceOf(IndexOutOfBoundsException.class)
                .hasMessage("index 4 is outside 0 to 3 (the chain has 4 effects)");
        assertThatThrownBy(() -> chain.insert(9, "ember.fade")).isInstanceOf(IndexOutOfBoundsException.class)
                .hasMessage("index 9 is outside 0 to 4");

        chain.clear();
        assertThat(chain.size()).isZero();
    }

    @Test
    void anEffectListsItsParameters() {
        PostEffect fade = chain.add("ember.fade");

        assertThat(fade.paramCount()).isEqualTo(2);
        assertThat(fade.paramName(0)).isEqualTo("color");
        assertThat(fade.paramType(0)).isEqualTo("color");
        assertThat(fade.paramName(1)).isEqualTo("amount");
        assertThat(fade.paramType(1)).isEqualTo("float");
    }

    @Test
    void materialShadersAndPostShadersStayApart() {
        assertThatThrownBy(() -> chain.add("ember.toon")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Shader 'ember.toon' is not a post effect (its features lack \"post\"); use it in a "
                        + "material");
        assertThatThrownBy(() -> library.create("ember.glow")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Shader 'ember.glow' is a post effect; add it with renderer.postEffects()"
                        + ".add(\"ember.glow\")");
        assertThatThrownBy(() -> chain.add("ember.blom")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown built-in shader 'ember.blom'")
                .hasMessageContaining("built-in post effects: ember.glow, ember.pixelate, ember.grade, ember.vignette, "
                        + "ember.fade, ember.edges, ember.fxaa, ember.focus, ember.motion");
    }

    @Test
    void parametersAreCheckedAndFallBackToTheShadersDefaults() {
        PostEffect vignette = chain.add("ember.vignette");
        assertThat(vignette.getFloat("strength")).isEqualTo(0.35f);
        assertThat(vignette.has("strength")).isFalse();

        vignette.set("strength", 0.6f).set("color", Color.RED);
        assertThat(vignette.getFloat("strength")).isEqualTo(0.6f);
        assertThat(vignette.getColor("color", new Color())).isEqualTo(Color.RED);
        assertThat(chain.add("ember.vignette").getFloat("strength")).as("each effect has its own values")
                .isEqualTo(0.35f);

        assertThatThrownBy(() -> vignette.set("size", 1f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("PostEffect 'ember.vignette' has no parameter 'size'; parameters: color, strength, radius, "
                        + "softness");
        assertThatThrownBy(() -> vignette.set("strength", 1f, 2f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parameter 'strength' of post shader 'ember.vignette' is a float; set(name, value)");
        PostEffect pixelate = chain.add("ember.pixelate");
        assertThat(pixelate.getTexture("palette")).isNull();
        assertThat(pixelate.setTexture("palette", "texture.palette").getTexture("palette"))
                .isEqualTo("texture.palette");
    }

    @Test
    void theFramePlansOnlyEnabledEffectsAndWithoutAnyItTouchesNoGl() {
        assertThat(chain.begin(800, 600, Color.BLACK)).as("no effect: no target, no GL (none exists here)").isFalse();
        chain.finish(0.016f, 0.1f, 100f, 800, 600);
        assertThat(chain.targetCount()).isZero();

        PostEffect glow = chain.add("ember.glow");
        PostEffect fade = chain.add("ember.fade");
        glow.enabled = false;
        assertThat(chain.plan()).isEqualTo(1);
        assertThat(chain.planned()).containsExactly(fade);

        fade.enabled = false;
        assertThat(chain.begin(800, 600, Color.BLACK)).as("every effect off: straight to the window").isFalse();
    }

    @Test
    void theRenderScaleIsCheckedAndScalesTheWindow() {
        assertThat(chain.renderScale()).isEqualTo(1f);
        assertThat(PostChain.scaledSize(2408, 0.75f)).isEqualTo(1806);
        assertThat(PostChain.scaledSize(1, 0.25f)).isEqualTo(1);
        for (float bad : new float[] {0.2f, 1.01f, Float.NaN}) {
            assertThatThrownBy(() -> chain.setRenderScale(bad)).hasMessageContaining("renderScale must be from 0.25 to 1");
        }
        chain.setRenderScale(0.5f);
        assertThat(chain.renderScale()).isEqualTo(0.5f);
    }

    @Test
    void glowWorksAtAQuarterOfTheWindowOnLowPolyAndAHalfOnSemirealistic() {
        assertThat(RenderTargets.glowSize(QualityTier.LOW_POLY, 2340)).isEqualTo(585);
        assertThat(RenderTargets.glowSize(QualityTier.LOW_POLY, 1081)).isEqualTo(271);
        assertThat(RenderTargets.glowSize(QualityTier.SEMIREALISTIC, 1080)).isEqualTo(540);
        assertThat(RenderTargets.glowSize(QualityTier.LOW_POLY, 1)).isEqualTo(1);
    }

    @Test
    void pixelateMakesTheWorldAndTheEffectsBeforeItDrawAtLowResolution() {
        assertThat(PostChain.lowSize(2340, 5)).isEqualTo(468);
        assertThat(PostChain.lowSize(1081, 5)).as("rounded up: whole blocks cover the window").isEqualTo(217);
        assertThat(PostChain.lowSize(3, 8)).isEqualTo(1);

        chain.add("ember.edges");
        PostEffect pixelate = chain.add("ember.pixelate");
        chain.add("ember.vignette");
        chain.plan();
        assertThat(chain.pixelIndex()).isEqualTo(1);
        pixelate.enabled = false;
        chain.plan();
        assertThat(chain.pixelIndex()).isEqualTo(-1);
        chain.clear();
        assertThat(chain.begin(800, 600, Color.BLACK)).isFalse();
        assertThat(chain.sceneWidth()).as("no effect: the window's size").isEqualTo(800);
        assertThat(chain.sceneHeight()).isEqualTo(600);
    }

    @Test
    void planningAFrameAndSettingValuesAllocatesNothing() {
        PostEffect glow = chain.add("ember.glow");
        chain.add("ember.vignette");
        chain.add("ember.grade").enabled = false;
        chain.add("ember.fade");
        Runnable frame = () -> {
            glow.set("intensity", 1.5f).set("tint", Color.ORANGE);
            chain.plan();
        };
        for (int i = 0; i < 200; i++) {
            frame.run();
        }
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int w = 0; w < 5; w++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1000; i++) {
                frame.run();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes allocated by 1000 planned frames (fewest of five windows)").isZero();
    }
}
