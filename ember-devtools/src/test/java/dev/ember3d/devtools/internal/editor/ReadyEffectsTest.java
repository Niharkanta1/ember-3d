package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.ReadyEffects.Ready;
import dev.ember3d.particles.EffectPreview;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import org.junit.jupiter.api.Test;

/** The effects that new ones begin as (F3-122): the game reads them, and a phone can show them. */
class ReadyEffectsTest {

    @Test
    void theyLoadAndAreWithinThePhonesLimits() {
        assertThat(ReadyEffects.ALL).hasSize(11);
        PerspectiveCamera camera = new PerspectiveCamera(60f, 2412f, 1080f);
        camera.position.set(0f, 1.6f, 5f);
        camera.lookAt(0f, 1f, 0f);
        camera.near = 0.1f;
        camera.update();
        int limit = GraphicsSettings.of(GraphicsLevel.MEDIUM).particles;
        for (Ready r : ReadyEffects.ALL) {
            EffectRig rig = new EffectRig();
            JsonValue content = r.content();
            assertThat(rig.problem(r.trail(), content)).as(r.title()).isNull();
            ReadyEffects.pictures(content).forEach(id -> assertThat(ReadyEffects.picture(id)).as(id).isNotEmpty());
            if (r.trail()) {
                assertThat(content.getFloat("pointEvery", 0.1f)).as(r.title()).isGreaterThanOrEqualTo(0.05f);
                continue;
            }
            int handle = rig.pool.play("effect.test", 0f, 0f, 0f);
            assertThat(handle).as(r.title()).isPositive();
            float[] corners = new float[4000 * 12];
            Overdraw overdraw = new Overdraw();
            float worst = 0f;
            int most = 0;
            for (int i = 0; i < 360; i++) {
                rig.preview().advance(1f / 60f);
                EffectPreview.Cost cost = rig.preview().cost();
                most = Math.max(most, cost.particles());
                overdraw.count(corners, rig.preview().corners(corners, camera), camera);
                worst = Math.max(worst, cost.particles() * EffectEditor.PHONE_PARTICLE
                        + cost.trails() * EffectEditor.PHONE_TRAIL + overdraw.screens() * EffectEditor.PHONE_SCREEN);
            }
            assertThat(most).as(r.title() + " makes particles").isPositive();
            if (!r.desktop()) {
                assertThat(most).as(r.title()).isLessThan(limit / 4);
                assertThat(worst).as(r.title() + ", ms on a phone").isLessThan(EffectEditor.PHONE_MILLIS);
            }
        }
    }
}
