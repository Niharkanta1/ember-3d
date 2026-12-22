package dev.ember3d.demo.shaders;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.particles.EffectSource;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import java.util.Locale;

/**
 * Effects of several emitters from files (F3-120), key E from the models and back: a campfire with embers, smoke and
 * its light; a blast in waves whose sparks bounce and whose stones leave marks; a portal that draws particles in; and
 * falling leaves that stay on the ground. With {@link ShadersDemo#measure} it fills up with more and more particles
 * and tells what they cost.
 */
final class EffectsScene extends Scene {

    static final String[] EFFECTS = {"effect.campfire", "effect.portal", "effect.leaves", "effect.blast"};
    private static final float BLAST_EVERY = 4.5f;
    /** Particles of each step of the measuring. */
    private static final int[] STEPS = {0, 500, 1000, 2000, 4000, 8000};
    private static final float STEP_SECONDS = 4f;

    private final Color day = new Color();
    private Label text;
    private float time;
    private float nextBlast = 1f;
    private int step = -1;
    private int frames;
    private long cpu;
    private long begin;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().getClearColor(day);
        context.renderer().setClearColor(0.08f, 0.1f, 0.18f, 1f);   // dusk, so that fire is seen
        Lighting lighting = context.renderer().lighting();
        lighting.reset();
        lighting.ambientIntensity = 0.12f;
        int sun = world().create();
        Transform st = world().add(sun, new Transform());
        st.position.set(9f, 12f, 6f);
        st.lookAt(0f, 0f, 0f);
        DirectionalLight light = world().add(sun, new DirectionalLight());
        light.color.set(0.75f, 0.8f, 1f, 1f);
        light.intensity = 0.5f;

        box("ground", "model.crate", 0f, -1f, 0f, 26f, 1f, 26f);
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9;
            box("stone-" + i, "model.rock", -4f + (float) Math.cos(a) * 0.65f, 0f, 1f + (float) Math.sin(a) * 0.65f,
                    0.35f, 0.3f, 0.35f);
        }
        box("frame", "model.crate", 4.2f, 0f, -2f, 0.5f, 3.2f, 0.5f);
        box("frame-2", "model.crate", 7.6f, 0f, -2f, 0.5f, 3.2f, 0.5f);
        box("block", "model.crate", -0.5f, 0f, -4.6f, 1.4f, 1f, 1.4f);
        source("effect.campfire", -4f, 0.1f, 1f);
        source("effect.portal", 5.9f, 1.7f, -2f);
        source("effect.leaves", 4f, 5f, 4f);
        context.particles().wind().set(0.8f, 0f, 0.3f);
        context.renderer().postEffects().clear();
        context.renderer().postEffects().add("ember.glow");

        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.focus.set(0.5f, 1f, 0f);
        orbit.yaw = 180f;
        orbit.pitch = 20f;
        orbit.distance = 14f;
        orbit.autoRotate = ShadersDemo.measure ? 0f : 5f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
        text = new Label("", ui().skin());
        text.setAlignment(Align.center);
        ui().root().bottom().add(text).padBottom(ui().dp(12f));
        context.renderer().materials().warmUp(world());
    }

    @Override
    protected void exit() {
        context().renderer().setClearColor(day.r, day.g, day.b, day.a);
        context().renderer().postEffects().clear();
    }

    private void box(String name, String model, float x, float y, float z, float width, float height, float depth) {
        int e = world().create();
        world().setName(e, name);
        Transform t = world().add(e, new Transform());
        t.position.set(x, y, z);
        t.scale.set(width, height, depth);
        world().add(e, new Model(model));
    }

    private void source(String effect, float x, float y, float z) {
        int e = world().create();
        world().add(e, new Transform()).position.set(x, y, z);
        world().add(e, new EffectSource()).effect = effect;
    }

    @Override
    protected void update(float delta) {
        time += delta;
        Particles particles = context().particles();
        if (ShadersDemo.measure) {
            measure(particles);
            return;
        }
        if (context().input().justPressed("effects")) {
            context().scenes().replace(new ModelScene());
            return;
        }
        if (time >= nextBlast) {
            nextBlast = time + BLAST_EVERY;
            particles.play("effect.blast", 0f, 0.05f, 2.5f);
        }
        text.setText(particles.effects() + " effects, " + particles.effectParticles() + " particles  |  models (E)");
    }

    /** Every few seconds more particles, and the frames before that told. */
    private void measure(Particles particles) {
        int now = (int) (time / STEP_SECONDS);
        if (now != step && now < STEPS.length + 1) {
            if (step >= 0 && frames > 0) {
                ShadersDemo.out.accept(String.format(Locale.ROOT, "%d particles: %.2f ms a frame, %.2f ms CPU",
                        particles.effectParticles(), (System.nanoTime() - begin) / 1e6 / frames,
                        (ShadersDemo.cpuNanos.getAsLong() - cpu) / 1e6 / frames));
            }
            step = now;
            for (int n = now == 0 || now >= STEPS.length ? 0 : STEPS[now] - STEPS[now - 1]; n > 0; n -= 500) {
                particles.play("effect.many", (n / 500 % 5 - 2) * 2.5f, 1.5f, 0f);
            }
            frames = -30;   // the first ones bring the new particles
        } else if (++frames == 0) {
            begin = System.nanoTime();
            cpu = ShadersDemo.cpuNanos.getAsLong();
        }
    }
}
