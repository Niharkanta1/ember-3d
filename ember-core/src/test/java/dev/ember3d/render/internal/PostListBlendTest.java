package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.internal.EnvironmentTestSupport.Files;
import dev.ember3d.testing.Timing;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Post effects of environments that blend, and where they run (F3-124). */
class PostListBlendTest {

    private final Files files = new Files()
            .shader("shader.lines", "'width': { 'type': 'float', 'default': 2 }")
            .file("env.a", "{ 'version': 2, 'post': [ { 'shader': 'ember.glow', 'intensity': 1, 'radius': 1 }, "
                    + "{ 'shader': 'ember.vignette', 'strength': 0.4 }, { 'shader': 'shader.lines' } ] }")
            .file("env.b", "{ 'version': 2, 'post': [ { 'shader': 'ember.fade', 'amount': 0.8 }, "
                    + "{ 'shader': 'ember.glow', 'intensity': 2, 'radius': 3 } ] }")
            .file("env.none", "{ 'version': 2, 'post': [] }")
            .file("env.fog", "{ 'version': 1, 'fog': { 'color': '#000000', 'start': 2, 'end': 9 } }");

    @Test
    void whatBothHaveGoesOverAndTheRestFadesByItsStrength() {
        files.stage.show("env.a");
        files.stage.show("env.b", 4f);

        files.frame(1f);
        assertThat(files.effects()).as("the new order, at once").isEqualTo(
                "ember.fade ember.vignette shader.lines ember.glow");
        assertThat(files.value(0, "amount")).isEqualTo(0.2f, within(1e-5f));
        assertThat(files.value(1, "strength")).isEqualTo(0.3f, within(1e-5f));
        assertThat(files.value(3, "intensity")).isEqualTo(1.25f);
        assertThat(files.value(3, "radius")).isEqualTo(1.5f);

        files.frame(1.5f);
        assertThat(files.effects()).as("what has no strength is gone from the middle on")
                .isEqualTo("ember.fade ember.vignette ember.glow");
        files.frame(2f);
        assertThat(files.effects()).isEqualTo("ember.fade ember.glow");
        assertThat(files.value(0, "amount")).isEqualTo(0.8f);
    }

    @Test
    void aBlendThatIsLeftOnTheWayGoesOnFromWhereItWas() {
        files.stage.show("env.a");
        files.stage.show("env.none", 2f);
        files.frame(1f);
        assertThat(files.value(0, "intensity")).isEqualTo(0.5f);

        files.stage.show("env.a", 2f);
        files.frame(0f);
        assertThat(files.value(0, "intensity")).isEqualTo(0.5f);
        files.frame(1f);
        assertThat(files.value(0, "intensity")).isEqualTo(0.75f);
        files.stage.show(null, 0f);
        files.frame(0f);
        assertThat(files.effects()).isEmpty();
    }

    @Test
    void theyRunBeforeTheGamesOwnWhichDoesNotTouchThem() {
        PostChain chain = new PostChain(files.library);
        chain.setEnvironment(files.stage);
        PostEffect own = chain.add("ember.pixelate");
        files.stage.show("env.b");

        assertThat(chain.plan()).isEqualTo(3);
        assertThat(chain.planned().get(0).shader()).isEqualTo("ember.fade");
        assertThat(chain.planned().get(2)).isSameAs(own);
        chain.clear();
        assertThat(chain.size()).isZero();
        assertThat(chain.plan()).as("the environment's stay").isEqualTo(2);
        files.stage.show(null);
        assertThat(chain.begin(80, 60, Color.BLACK)).as("no effects: straight to the window").isFalse();
        assertThat(chain.shaders()).contains("ember.glow", "shader.lines").doesNotContain("ember.pbr");
    }

    @Test
    void anotherEnvironmentLiesOverTheShownOneByItsShare() {
        files.stage.show("env.a");
        files.lighting.fogStart = 10f;
        files.lighting.fog = true;

        files.stage.over("env.fog", 0.5f);
        assertThat(files.fogStart()).isEqualTo(6f);
        assertThat(files.effects()).as("its file says nothing about effects")
                .isEqualTo("ember.glow ember.vignette shader.lines");
        files.stage.over("env.none", 0.25f);
        files.frame(0f);
        assertThat(files.value(0, "intensity")).isEqualTo(0.75f);

        files.stage.clearOver();
        assertThat(files.fogStart()).isEqualTo(10f);
        assertThat(files.value(0, "intensity")).isEqualTo(1f);
        assertThat(files.stage.current()).isEqualTo("env.a");
    }

    @Test
    @Tag("timing")
    void blendingMakesNoObjectsAndTakesLittleTime() {
        files.stage.show("env.a");
        files.stage.show("env.b", 1e6f);
        run(20_000);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();

        long before = threads.getThreadAllocatedBytes(id);
        run(10_000);
        long bytes = threads.getThreadAllocatedBytes(id) - before;

        assertThat(bytes).isLessThan(2_000);
        assertThat(Timing.best(5, 1, () -> run(5_000)) * 1e3 / 5_000).as("microseconds a frame").isLessThan(50.0);
    }

    private void run(int frames) {
        for (int i = 0; i < frames; i++) {
            files.stage.clearOver();
            files.stage.over("env.fog", 0.3f);
            files.stage.advance(0.01f);
            files.stage.resolve(null, null);
            files.stage.endFrame();
        }
    }
}
