package dev.ember3d.demo.shaders;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.Beam;
import dev.ember3d.particles.BladeTrail;
import dev.ember3d.particles.Trail;
import dev.ember3d.particles.TrailSystem;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import java.util.Locale;

/**
 * Trails and beams (F3-121), key E from the effects: lightning between two poles, rockets with smoke that burst into
 * sparks with trails, a blade that swings, and a crate that leaves tracks on the ground. With
 * {@link ShadersDemo#measure} it shows more and more trails instead and tells what they cost.
 */
final class TrailsScene extends Scene {

    private static final int ROCKETS = 3;
    private static final float STEP_SECONDS = 4f;
    /** Trails of each step; of 38, eight are blades. */
    private static final int[] STEPS = {0, 1, 38, 190, 190};

    private final Color day = new Color();
    private final int[] rockets = new int[ROCKETS];
    private final float[] flown = new float[ROCKETS];
    private final Vector3 sky = new Vector3(-8f, 11f, -6f);
    private final Vector3 hit = new Vector3(-6f, 0f, -5f);
    private final int[] measured = new int[38 * 5];
    private int sword;
    private int car;
    private Label text;
    private float time;
    private float nextStroke = 2f;
    private int step = -1;
    private int frames;
    private int made;
    private long cpu;
    private long begin;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().getClearColor(day);
        context.renderer().setClearColor(0.06f, 0.08f, 0.15f, 1f);
        Lighting lighting = context.renderer().lighting();
        lighting.reset();
        lighting.ambientIntensity = 0.15f;
        int sun = world().create();
        Transform st = world().add(sun, new Transform());
        st.position.set(9f, 12f, 6f);
        st.lookAt(0f, 0f, 0f);
        DirectionalLight light = world().add(sun, new DirectionalLight());
        light.color.set(0.75f, 0.8f, 1f, 1f);
        light.intensity = 0.6f;
        box("ground", "model.crate", 0f, -1f, 0f, 26f, 1f, 26f);
        if (!ShadersDemo.measure) {
            things();
        }
        context.renderer().postEffects().clear();
        context.renderer().postEffects().add("ember.glow");

        world().addSystem(new Mover(world()));
        world().addSystem(new TrailSystem(world(), context.particles()));
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.focus.set(0f, 2.2f, 0f);
        orbit.yaw = 180f;
        orbit.pitch = 18f;
        orbit.distance = 15f;
        orbit.autoRotate = ShadersDemo.measure ? 0f : 4f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
        text = new Label("", ui().skin());
        text.setAlignment(Align.center);
        ui().root().bottom().add(text).padBottom(ui().dp(12f));
        context.renderer().materials().warmUp(world());
    }

    private void things() {
        int left = box("pole", "model.crate", -7f, 0f, -1f, 0.35f, 3f, 0.35f);
        int right = box("pole-2", "model.crate", -2.5f, 0f, -1f, 0.35f, 3f, 0.35f);
        Beam bolt = world().add(left, new Beam());
        bolt.offset.set(0f, 1f, 0f);
        bolt.target = world().ref(right);
        bolt.end.set(0f, 1f, 0f);
        for (int i = 0; i < ROCKETS; i++) {
            rockets[i] = box("rocket-" + i, "model.crate", 0f, -5f, 0f, 0.16f, 0.4f, 0.16f);
            world().add(rockets[i], new Trail()).style = "trail.smoke";
            int fire = world().create();
            Transform ft = world().add(fire, new Transform());
            world().transforms().setParent(fire, rockets[i]);
            ft.teleport(0f, 0f, 0f);
            world().add(fire, new Trail()).style = "trail.flame";
            flown[i] = -i * 1.1f;
        }
        sword = box("sword", "model.crate", 2.5f, 1.2f, 3f, 0.08f, 0.08f, 1.6f);
        BladeTrail blade = world().add(sword, new BladeTrail());
        blade.base.set(0f, 0f, 0.2f);
        blade.tip.set(0f, 0f, 1f);
        car = box("car", "model.crate", 0f, 0f, 0f, 0.7f, 0.5f, 0.5f);
        for (int side = -1; side <= 1; side += 2) {
            int wheel = world().create();
            world().add(wheel, new Transform()).position.set(0f, 0f, side * 0.5f);
            world().transforms().setParent(wheel, car);
            world().add(wheel, new Trail()).style = "trail.skid";
        }
    }

    @Override
    protected void exit() {
        context().renderer().setClearColor(day.r, day.g, day.b, day.a);
        context().renderer().postEffects().clear();
    }

    private int box(String name, String model, float x, float y, float z, float width, float height, float depth) {
        int e = world().create();
        world().setName(e, name);
        Transform t = world().add(e, new Transform());
        t.teleport(x, y, z);
        t.scale.set(width, height, depth);
        world().add(e, new Model(model));
        return e;
    }

    private void move(float delta) {
        time += delta;
        if (ShadersDemo.measure) {
            for (int i = 0; i < made; i++) {
                Transform t = world().get(measured[i], Transform.class);
                float a = time * 2.4f + i * 0.7f;
                t.position.set(MathUtils.cos(a) * (2f + i % 5), 0.5f + i % 9 * 0.5f, MathUtils.sin(a) * (2f + i % 5));
                t.rotation.setFromAxisRad(Vector3.Y, a * 4f);
            }
            return;
        }
        for (int i = 0; i < ROCKETS; i++) {
            float before = flown[i];
            flown[i] += delta;
            Transform t = world().get(rockets[i], Transform.class);
            if (before <= 0f && flown[i] > 0f) {
                t.teleport(5f + i, 0.2f, -5f + i * 2f);
            } else if (flown[i] > 1.3f) {
                context().particles().play("effect.firework", t.position.x, t.position.y, t.position.z);
                t.teleport(0f, -5f, 0f);
                flown[i] = -2f;
            } else if (flown[i] > 0f) {
                t.position.add(MathUtils.sin(flown[i] * 9f + i) * 1.5f * delta, 5f * delta, 0f);
            }
        }
        float swing = time % 1.2f;
        BladeTrail blade = world().get(sword, BladeTrail.class);
        blade.active = swing < 0.18f;
        world().get(sword, Transform.class).rotation.setEulerAngles(
                -70f + 150f * MathUtils.clamp(swing < 0.18f ? swing / 0.18f : 1f - (swing - 0.5f) / 0.5f, 0f, 1f),
                        12f, 0f);
        float a = time * 0.9f;
        Transform c = world().get(car, Transform.class);
        c.position.set(-2f + MathUtils.cos(a) * 3.2f, 0f, 5f + MathUtils.sin(a * 2f) * 1.8f);
        c.rotation.setFromAxisRad(Vector3.Y, MathUtils.atan2(-MathUtils.cos(a * 2f) * 3.6f, -MathUtils.sin(a) * 3.2f));
    }

    @Override
    protected void update(float delta) {
        if (ShadersDemo.measure) {
            measure();
            return;
        }
        if (context().input().justPressed("effects")) {
            context().scenes().replace(new GraphsScene());
            return;
        }
        if (time > nextStroke) {   // from the sky
            nextStroke = time + 3f;
            context().particles().beam("ember.lightning", sky, hit, 0.35f);
        }
        text.setText(context().particles().trails() + " trails and beams  |  shader graphs (E)");
    }

    /** Moves things in fixed steps, so that they are drawn between two of them. */
    private final class Mover extends EntitySystem {

        Mover(World world) {
            super(Phase.FIXED, world.family(Transform.class));
        }

        @Override
        protected void begin() {
            move(context().time().fixedDelta());
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    private void measure() {
        int now = (int) (time / STEP_SECONDS);
        if (now != step && now <= STEPS.length) {
            if (step >= 0 && frames > 0) {
                ShadersDemo.out.accept(String.format(Locale.ROOT, "%d trails: %.2f ms a frame, %.2f ms CPU",
                        context().particles().trails(), (System.nanoTime() - begin) / 1e6 / frames,
                        (ShadersDemo.cpuNanos.getAsLong() - cpu) / 1e6 / frames));
            }
            step = now;
            while (now < STEPS.length && made < STEPS[now]) {
                int e = world().create();
                world().add(e, new Transform());
                if (made % 38 < 30) {
                    world().add(e, new Trail());
                } else {
                    world().add(e, new BladeTrail()).active = true;
                }
                measured[made++] = e;
            }
            frames = -30;
        } else if (++frames == 0) {
            begin = System.nanoTime();
            cpu = ShadersDemo.cpuNanos.getAsLong();
        }
    }
}
