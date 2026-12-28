package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.Beam;
import dev.ember3d.particles.BladeTrail;
import dev.ember3d.particles.Trail;
import dev.ember3d.particles.TrailStyle;
import dev.ember3d.particles.TrailSystem;
import dev.ember3d.render.internal.BillboardSource;
import dev.ember3d.render.internal.BoneLookup;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Trails, blade trails and beams (F3-121). */
class RibbonTest {

    private static final int F = BillboardSource.VERTEX_FLOATS;

    private final TestEffects fx = new TestEffects();
    private final RibbonPool ribbons = fx.pool.ribbons();
    private final World world = fx.world;
    private final TimeState time = new TimeState(1f / 60f);
    private final PerspectiveCamera camera = new PerspectiveCamera(70f, 160f, 90f);
    private float[] out = new float[1024 * 4 * F];

    RibbonTest() {
        world.addSystem(new TrailSystem(world, fx.pool));
        camera.position.set(0f, 0f, 30f);
        camera.lookAt(0f, 0f, 0f);
        camera.far = 500f;
        camera.update();
    }

    private void frame(float delta) {
        world.runPhase(Phase.FIXED, time);   // keeps where things were, so nothing is between
        world.runPhase(Phase.RENDER, time);
        fx.pool.playing().update(delta);
        ribbons.update(delta);
    }

    private int write() {
        out = new float[ribbons.capacity() * 4 * F];
        return ribbons.write(out, camera);
    }

    private Transform thing(Object component) {
        int e = world.create();
        Transform t = world.add(e, new Transform());
        world.add(e, component);
        return t;
    }

    private Vector3 corner(int quad, int corner) {
        int o = (quad * 4 + corner) * F;
        return new Vector3(out[o], out[o + 1], out[o + 2]);
    }

    private Vector3 middle(int quad, boolean end) {
        return corner(quad, end ? 1 : 0).add(corner(quad, end ? 2 : 3)).scl(0.5f);
    }

    @Test
    void aBulletHasAnEvenTrailAtAnyFrameRate() {
        for (int rate : new int[] {30, 60, 144}) {
            fx.pool.defineTrail("bullet", new TrailStyle());
            Trail trail = new Trail();
            trail.style = "bullet";
            Transform t = thing(trail);
            t.teleport(-30f, 0f, 0f);
            float seconds = 0.8f;
            for (int i = 0; i <= seconds * rate; i++) {
                t.position.x = -30f + 60f * i / rate;
                frame(1f / rate);
            }
            int n = write();
            assertThat(n).as("at " + rate).isBetween(40, RibbonPool.POINTS);
            assertThat(middle(0, false).x).as("begins at the bullet").isCloseTo(t.position.x, within(1e-2f));
            float step = middle(2, true).dst(middle(2, false));
            for (int q = 1; q < n - 1; q++) {
                assertThat(middle(q, true).dst(middle(q, false))).as("part " + q).isCloseTo(step, within(0.02f));
                assertThat(corner(q, 1)).as("no gap").isEqualTo(corner(q + 1, 0));
            }
            assertThat(middle(0, false).x - middle(n - 1, true).x).as("0.4 s long").isCloseTo(24f, within(0.1f));
            world.destroy(world.family(Trail.class).entities().first());
            for (int i = 0; i < 60; i++) {
                frame(0.02f);
            }
        }
    }

    @Test
    void aSwingIsASmoothArc() {
        BladeTrail blade = new BladeTrail();
        blade.active = true;
        blade.tip.set(2f, 0f, 0f);
        Transform t = thing(blade);
        for (int i = 0; i <= 9; i++) {   // 120 degrees in 0.15 s
            t.rotation.setFromAxis(Vector3.Z, i * 120f / 9f);
            frame(1f / 60f);
        }
        int n = write();
        assertThat(n).isGreaterThan(45);
        for (int q = 0; q < n; q++) {
            assertThat(corner(q, 2).len()).as("on the circle").isCloseTo(2f, within(0.01f));
            assertThat(corner(q, 0).len()).as("the hilt").isLessThan(1e-3f);
            Vector3 a = corner(q, 3);
            Vector3 b = corner(q, 2);
            assertThat(MathUtils.acos(Math.min(1f, a.nor().dot(b.nor()))) * MathUtils.radDeg).isLessThan(3f);
        }
        blade.active = false;
        for (int i = 0; i < 20; i++) {
            frame(1f / 60f);
        }
        assertThat(fx.pool.trails()).isZero();
    }

    @Test
    void aTrailOutlivesItsEntityAndIsGoneAfterwards() {
        Transform t = thing(new Trail());
        for (int i = 0; i < 20; i++) {
            t.position.x += 0.2f;
            frame(1f / 60f);
        }
        int before = write();
        world.destroy(world.family(Trail.class).entities().first());
        frame(1f / 60f);
        assertThat(write()).isBetween(before - 3, before + 1);
        for (int i = 0; i < 30; i++) {
            frame(1f / 60f);
        }
        assertThat(fx.pool.trails()).isZero();
        assertThat(ribbons.count()).isZero();
    }

    @Test
    void aJumpLeavesNoLine() {
        Transform t = thing(new Trail());
        for (int i = 0; i < 10; i++) {
            t.position.x += 0.2f;
            frame(1f / 60f);
        }
        t.teleport(0f, 9f, 0f);
        for (int i = 0; i < 5; i++) {
            t.position.x += 0.2f;
            frame(1f / 60f);
        }
        int n = write();
        assertThat(fx.pool.trails()).isEqualTo(2);
        for (int q = 0; q < n; q++) {
            assertThat(middle(q, false).dst(middle(q, true))).isLessThan(0.3f);
        }
    }

    @Test
    void aJumpOfTheParentLeavesNoLineEither() {
        int rocket = world.create();
        Transform t = world.add(rocket, new Transform());
        thing(new Trail());
        world.transforms().setParent(world.family(Trail.class).entities().first(), rocket);
        frame(1f / 60f);
        t.teleport(0f, 9f, 0f);
        frame(1f / 60f);
        t.position.x += 0.2f;
        frame(1f / 60f);
        int n = write();
        for (int q = 0; q < n; q++) {
            assertThat(middle(q, false).dst(middle(q, true))).isLessThan(0.3f);
        }
        assertThat(fx.pool.trails()).isEqualTo(2);
    }

    @Test
    void ribbonsFaceTheCameraOrTheSkyAndCarryTheirTexture() {
        TrailStyle s = new TrailStyle().setWidth(1f, 1f).setColors(Color.RED, Color.BLUE);
        s.texture = "texture.rope";
        s.repeat = 0.5f;
        fx.pool.defineTrail("rope", s);
        Trail rope = new Trail();
        rope.style = "rope";
        Transform t = thing(rope);
        for (int i = 0; i < 10; i++) {
            t.position.x += 0.2f;
            frame(1f / 60f);
        }
        write();
        assertThat(Math.abs(corner(0, 0).y - corner(0, 3).y)).as("upright, towards the camera").isCloseTo(1f,
                within(0.01f));
        assertThat(ribbons.groupTexture(0)).isEqualTo("texture.rope");
        float u0 = out[3];
        float u1 = out[F + 3];
        assertThat((u0 - u1) * 0.5f).as("a texture each half metre").isCloseTo(middle(0, false).dst(middle(0, true)),
                within(1e-3f));
        s.flat = true;
        fx.pool.defineTrail("road", s);
        rope.style = "road";
        for (int i = 0; i < 40; i++) {
            t.position.x += 0.05f;
            frame(1f / 60f);
        }
        camera.position.set(0f, 10f, 30f);
        camera.lookAt(0f, 0f, 0f);
        camera.update();
        write();
        assertThat(corner(0, 0).y).isCloseTo(corner(0, 3).y, within(1e-4f));
        assertThat(Math.abs(corner(0, 0).z - corner(0, 3).z)).isCloseTo(1f, within(0.01f));
    }

    @Test
    void aTrailFollowsABoneAndSaysWhenThereIsNone() {
        ribbons.bones(new BoneLookup() {
            @Override
            public boolean bone(int entity, String name, Matrix4 to) {
                to.setToTranslation(0f, 5f, 0f);
                return name.equals("hand");
            }

            @Override
            public String model(int entity) {
                return "model.knight";
            }
        });
        Trail hand = new Trail();
        hand.bone = "hand";
        thing(hand);
        frame(1f / 60f);
        assertThat(ribbons.ribbon(1 << 12).head[1]).isEqualTo(5f);
        Trail none = new Trail();
        none.bone = "tail";
        thing(none).position.y = 1f;
        frame(1f / 60f);
        assertThat(ribbons.ribbon(1 << 12 | 1).head[1]).as("the entity").isLessThanOrEqualTo(1f);
    }

    @Test
    void theSameSeedDrawsTheSameLightning() {
        float[] a = new float[33 * 3];
        float[] b = new float[33 * 3];
        RibbonPool.jagged(new RandomXS128(5), a, 0, 32, 0.1f);
        RibbonPool.jagged(new RandomXS128(5), b, 0, 32, 0.1f);
        assertThat(a).isEqualTo(b);
        assertThat(a[1]).isZero();
        assertThat(a[32 * 3 + 2]).isZero();
        float most = 0f;
        for (int i = 0; i <= 32; i++) {
            most = Math.max(most, Math.abs(a[i * 3 + 1]));
        }
        assertThat(most).isBetween(0.005f, 0.2f);
    }

    @Test
    void beamsLastTheirMomentOrAsLongAsTheirComponent() {
        assertThat(fx.pool.beam("ember.lightning", new Vector3(-3f, 0f, 0f), new Vector3(3f, 0f, 0f),
                0.1f)).isPositive();
        assertThat(fx.pool.beam("trail.nothing", Vector3.X, Vector3.Y, 1f)).isZero();
        frame(1f / 60f);
        int n = write();
        assertThat(n).isGreaterThan(64);
        assertThat(middle(0, false).x).isCloseTo(-3f, within(1e-3f));
        for (int i = 0; i < 6; i++) {
            frame(1f / 60f);
        }
        assertThat(fx.pool.trails()).isZero();

        int post = world.create();
        world.add(post, new Transform()).teleport(4f, 0f, 0f);
        Beam laser = new Beam();
        laser.style = "ember.laser";
        laser.target = world.ref(post);
        laser.end.set(0f, 1f, 0f);
        thing(laser);
        for (int i = 0; i < 100; i++) {
            frame(1f / 60f);
        }
        n = write();
        assertThat(n).isEqualTo(4);
        assertThat(middle(3, true).dst(4f, 1f, 0f)).isLessThan(1e-3f);
        world.destroy(post);
        frame(1f / 60f);
        assertThat(fx.pool.trails()).as("nothing to go to").isZero();
    }

    @Test
    void particlesLeaveTrails() {
        fx.file("effect.sparks", """
                { "bursts": [[0, 6]], "lifetime": 0.3, "speed": 8, "gravity": 9, "draw": "none",
                  "trail": { "seconds": 0.2, "width": [0.05, 0], "color": "#ffaa00" } }""");
        fx.pool.play("effect.sparks", 0f, 0f, 0f);
        for (int i = 0; i < 12; i++) {
            frame(1f / 60f);
        }
        assertThat(fx.pool.trails()).isEqualTo(6);
        assertThat(write()).isGreaterThan(30);
        for (int i = 0; i < 25; i++) {
            frame(1f / 60f);
        }
        assertThat(fx.pool.trails()).isZero();
    }

    @Test
    void mistakesInATrailFileAreNamed() {
        List<String> problems = new ArrayList<>();
        assertThat(EffectReader.readTrail(TestEffects.parse("""
                { "version": 1, "seconds": 0, "widht": 2, "width": "wide", "branches": 99 }"""), problems)).isNull();
        assertThat(problems).hasSize(4).anyMatch(p -> p.contains("\"widht\"")).anyMatch(p -> p.contains("0.01"));
        problems.clear();
        TrailData data = EffectReader.readTrail(TestEffects.parse("""
                { "version": 1, "seconds": 0.4, "pointEvery": 0.1, "width": { "curve": [[0, 0.1], [1, 0]] },
                  "color": { "gradient": [[0, "#ffd080"], [1, "#ff400000"]] }, "blend": "additive",
                          "texture": null }"""),
                problems);
        assertThat(problems).isEmpty();
        assertThat(data.width.at(0.5f)).isCloseTo(0.05f, within(1e-4f));
    }

    @Test
    @Tag("timing")
    void manyTrailsAreCheapAndLeaveNoGarbage() {
        List<Transform> things = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            BladeTrail blade = new BladeTrail();
            blade.active = true;
            things.add(thing(i < 30 ? blade : new Trail()));
        }
        Quaternion turn = new Quaternion();
        int[] n = {0};
        out = new float[16384 * 4 * F];
        Runnable frame = () -> {
            n[0]++;
            for (int i = 0; i < things.size(); i++) {
                Transform t = things.get(i);
                float a = n[0] * 0.05f + i;
                t.position.set(MathUtils.cos(a) * 6f, i * 0.05f - 5f, MathUtils.sin(a) * 6f);
                t.rotation.set(turn.setFromAxisRad(Vector3.Y, a * 3f));
            }
            frame(1f / 60f);
            ribbons.write(out, camera);
        };
        for (int i = 0; i < 1500; i++) {
            frame.run();
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long bytes = Long.MAX_VALUE;
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 8; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            long start = System.nanoTime();
            for (int i = 0; i < 200; i++) {
                frame.run();
            }
            best = Math.min(best, (System.nanoTime() - start) / 200);
            bytes = Math.min(bytes, threads.getThreadAllocatedBytes(id) - before);
        }
        System.out.printf("170 trails and 30 blades: %.3f ms a frame, %d bytes in 200 frames%n", best / 1e6, bytes);
        assertThat(bytes).isLessThan(2_000L);
        assertThat(best).as("nanoseconds").isLessThan(1_500_000L);
    }
}
