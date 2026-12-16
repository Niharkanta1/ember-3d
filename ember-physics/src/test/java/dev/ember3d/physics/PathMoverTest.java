package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.sun.management.ThreadMXBean;
import dev.ember3d.ecs.Transform;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Platforms follow their timetable and carry what stands on them (F3-063, acceptance 7, 8 and 9). */
class PathMoverTest {

    private static int platform(Scene scene, float x, float y, float z, Consumer<PathMover> change) {
        int entity = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 1f, 0.1f, 1f), x, y, z);
        change.accept(scene.world.add(entity, new PathMover()));
        return entity;
    }

    private static void point(Scene scene, String path, int order, float x, float y, float z, float wait) {
        int entity = scene.world.create();
        scene.world.add(entity, new Transform()).teleport(x, y, z);
        PathPoint point = scene.world.add(entity, new PathPoint());
        point.path = path;
        point.order = order;
        point.wait = wait;
    }

    /** Steps for so long and returns when the mover arrived where, in steps. */
    private static List<String> arrivals(Scene scene, int entity, float seconds) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i <= Math.round(seconds * 60); i++) {
            scene.sent.clear();
            scene.steps(1);
            for (Object event : scene.sent) {
                if (event instanceof PathMoverArrived a && a.entity() == entity) {
                    out.add(a.point() + "@" + Math.round(i / 6f) / 10f);
                }
            }
        }
        return out;
    }

    @Test
    void cratesStayOnLiftsAndFerries() {
        try (Scene scene = new Scene()) {
            int lift = platform(scene, 0f, 0f, 0f, m -> {
                m.by.set(0f, 6f, 0f);
                m.speed = 4f;
                m.wait = 0.3f;
            });
            int ferry = platform(scene, 10f, 0f, 0f, m -> {
                m.by.set(8f, 0f, 0f);
                m.speed = 4f;
            });
            int onLift = scene.add(Scene.crate(), 0f, 0.4f, 0f);
            int onFerry = scene.add(Scene.crate(), 10f, 0.4f, 0f);
            for (int i = 0; i < 900; i++) {
                scene.steps(1);
                float gap = scene.at(onLift).position.y - scene.at(lift).position.y;
                assertThat(gap).as("at step " + i).isCloseTo(0.4f, within(0.05f));
                Vector3 p = scene.at(ferry).position;
                assertThat(scene.at(onFerry).position.dst(p.x, 0.4f, 0f)).as("at step " + i).isLessThan(0.05f);
            }
        }
    }

    @Test
    void itGoesThereAndBackWithWaitsAndReports() {
        try (Scene scene = Scene.withEvents()) {
            int lift = platform(scene, 0f, 1f, 0f, m -> {
                m.by.set(0f, 4f, 0f);   // 4 m at 2 m/s and 5 m/s²: 2.4 s
                m.wait = 1f;
            });
            scene.seconds(1f);
            assertThat(scene.at(lift).position.y).as("waits at the start").isEqualTo(1f);
            assertThat(arrivals(scene, lift, 9.3f)).containsExactly("1@2.4", "0@5.8", "1@9.2");
            assertThat(scene.at(lift).position.y).isCloseTo(5f, within(0.001f));
        }
    }

    @Test
    void itFollowsAPathInEveryMode() {
        try (Scene scene = Scene.withEvents()) {
            point(scene, "p", 20, 2f, 0f, 4f, -1f);   // in any order in the world
            point(scene, "p", 5, 2f, 0f, 0f, 0.5f);
            point(scene, "other", 1, 50f, 0f, 0f, -1f);
            List<int[]> made = new ArrayList<>();
            for (PathMover.Mode mode : PathMover.Mode.values()) {
                made.add(new int[] {platform(scene, 0f, 0f, 0f, m -> {
                    m.path = "p";
                    m.mode = mode;
                    m.acceleration = 1000f;   // so 2, 4 and 4.47 m take 1, 2 and 2.2 s
                })});
                scene.world.get(made.get(made.size() - 1)[0], RigidBody.class).mask = 0;
            }
            int loop = made.get(1)[0];
            assertThat(arrivals(scene, loop, 8f)).containsExactly("1@1.0", "2@3.5", "0@5.8", "1@6.8");
            int once = made.get(2)[0];
            assertThat(scene.at(once).position.dst(2f, 0f, 4f)).isLessThan(0.001f);
            assertThat(scene.world.get(once, PathMover.class).time).isCloseTo(3.5f, within(0.01f));
            int back = made.get(0)[0];
            scene.seconds(0.1f);   // after 8.1 s it waits at 1
            assertThat(arrivals(scene, back, 7f)).containsExactly("2@2.4", "1@4.4", "0@5.9", "1@6.9");
        }
    }

    @Test
    void onCallItStopsAtEveryPoint() {
        try (Scene scene = Scene.withEvents()) {
            int lift = platform(scene, 0f, 0f, 0f, m -> {
                m.by.set(0f, 3f, 0f);
                m.onCall = true;
                m.running = false;
                m.wait = 5f;   // not used
            });
            PathMover mover = scene.world.get(lift, PathMover.class);
            assertThat(arrivals(scene, lift, 2f)).isEmpty();
            assertThat(scene.at(lift).position.y).isZero();
            for (int round = 0; round < 3; round++) {
                mover.running = true;
                assertThat(arrivals(scene, lift, 5f)).containsExactly((round % 2 == 0 ? 1 : 0) + "@1.9");
                assertThat(mover.running).isFalse();
                assertThat(scene.at(lift).position.y).isCloseTo(round % 2 == 0 ? 3f : 0f, within(1e-4f));
            }
        }
    }

    @Test
    void stoppingAndGoingIsSmooth() {
        try (Scene scene = new Scene()) {
            int ferry = platform(scene, 0f, 0f, 0f, m -> {
                m.by.set(20f, 0f, 0f);
                m.speed = 4f;
            });
            PathMover mover = scene.world.get(ferry, PathMover.class);
            float last = 0f;
            float speed = 0f;
            for (int i = 0; i < 1500; i++) {
                if (i % 97 == 50) {
                    mover.running = !mover.running;
                }
                scene.steps(1);
                float now = scene.at(ferry).position.x;
                float next = (now - last) * 60f;
                assertThat(Math.abs(next - speed) * 60f).as("m/s² at step " + i).isLessThan(6f);
                last = now;
                speed = next;
            }
            mover.running = false;
            scene.seconds(1f);
            float stands = scene.at(ferry).position.x;
            scene.seconds(1f);
            assertThat(scene.at(ferry).position.x).isEqualTo(stands);
        }
    }

    @Test
    void itTurnsWithThePointsAndSpins() {
        try (Scene scene = new Scene()) {
            int entity = scene.world.create();
            scene.world.add(entity, new Transform()).teleport(0f, 0f, 4f).setRotation(90f, 0f, 0f);
            PathPoint point = scene.world.add(entity, new PathPoint());
            point.path = "gate";
            int gate = platform(scene, 0f, 0f, 0f, m -> {
                m.path = "gate";
                m.turn = true;
                m.mode = PathMover.Mode.ONCE;
            });
            int wheel = platform(scene, 9f, 0f, 0f, m -> m.spin.set(0f, 0f, 30f));
            int ship = platform(scene, 0f, 9f, 0f, m -> {
                m.spin.set(0f, 40f, 0f);
                m.by.set(0f, 0f, 2f);
            });
            for (int i = 0; i < 1200; i++) {
                scene.steps(1);
                for (int e : new int[] {wheel, ship}) {
                    PathMover m = scene.world.get(e, PathMover.class);
                    Quaternion wanted = new Quaternion(new Vector3(m.spin).nor(), m.spin.len() * m.time);
                    assertThat(Math.abs(wanted.dot(scene.at(e).rotation))).as("at " + m.time).isGreaterThan(0.99999f);
                }
            }
            assertThat(scene.at(gate).position.dst(0f, 0f, 4f)).isLessThan(0.001f);
            assertThat(scene.at(gate).getForward(new Vector3()).dst(1f, 0f, 0f)).isLessThan(0.01f);
            assertThat(scene.at(wheel).position.dst(9f, 0f, 0f)).isLessThan(1e-4f);
            assertThat(scene.world.get(wheel, PathMover.class).time).as("a wheel's time is one turn").isLessThan(12.1f);
            assertThat(scene.at(ship).position.z).isBetween(-0.001f, 2.001f);
        }
    }

    @Test
    void theTimeIsAllThatNeedsSaving() {
        try (Scene one = new Scene(); Scene two = new Scene()) {
            Consumer<PathMover> setup = m -> {
                m.by.set(7f, 1f, 0f);
                m.wait = 0.7f;
            };
            int a = platform(one, 0f, 0f, 0f, setup);
            one.seconds(13.3f);
            float saved = one.world.get(a, PathMover.class).time;
            int b = platform(two, 0f, 0f, 0f, setup.andThen(m -> m.time = saved));
            int rider = two.add(Scene.crate(), 0f, 0.4f, 0f);
            two.steps(1);
            one.steps(1);
            assertThat(two.at(b).position.dst(one.at(a).position)).isLessThan(0.05f);
            assertThat(two.velocity(rider).len()).as("nothing is flung away").isLessThan(0.5f);
            two.world.get(b, PathMover.class).time = 0f;   // and it can be set later
            two.steps(1);
            assertThat(two.at(b).position.x).isCloseTo(0f, within(0.01f));
        }
    }

    @Test
    void afterAnHourItIsWhereTheTimetableSays() {
        try (Scene scene = new Scene()) {
            int ferry = platform(scene, 0f, 0f, 0f, m -> {
                m.by.set(0f, 0f, 4f);   // 2.4 s a way
                m.wait = 0.6f;
            });
            scene.physics.step(0f);
            Movers movers = scene.physics.movers();
            for (int i = 0; i < 3600 * 60; i++) {
                movers.move(1f / 60f);
            }
            for (int i = 0; i < 60; i++) {   // 600 rounds of 6 s, then 0.4 s of going
                movers.move(1f / 60f);
            }
            float expected = 0.5f * 5f * 0.4f * 0.4f;
            assertThat(scene.at(ferry).position.z).isCloseTo(expected, within(0.01f));
        }
    }

    @Test
    void refreshKeepsStartAndTime() {
        try (Scene scene = new Scene()) {
            int lift = platform(scene, 0f, 0f, 0f, m -> m.by.set(0f, 4f, 0f));
            scene.seconds(1.2f);
            assertThat(scene.at(lift).position.y).isCloseTo(2f, within(0.05f));
            scene.world.get(lift, PathMover.class).by.set(0f, 8f, 0f);
            scene.physics.refresh(lift);
            scene.seconds(10f);
            float highest = 0f;
            float lowest = 9f;
            for (int i = 0; i < 600; i++) {
                scene.steps(1);
                highest = Math.max(highest, scene.at(lift).position.y);
                lowest = Math.min(lowest, scene.at(lift).position.y);
            }
            assertThat(highest).isCloseTo(8f, within(0.01f));
            assertThat(lowest).isCloseTo(0f, within(0.01f));
        }
    }

    @Test
    void movingAllocatesNothing() {
        try (Scene scene = new Scene()) {
            for (int i = 0; i < 50; i++) {
                platform(scene, i * 3f, 0f, 0f, m -> {
                    m.by.set(0f, 900f, 0f);
                    m.spin.set(0f, 5f, 0f);
                });
            }
            scene.steps(60);
            ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            long least = Long.MAX_VALUE;
            for (int round = 0; round < 30; round++) {
                long start = thread.getThreadAllocatedBytes(id);
                for (int i = 0; i < 100; i++) {
                    scene.physics.step(Scene.STEP);
                }
                least = Math.min(least, thread.getThreadAllocatedBytes(id) - start);
            }
            assertThat(least).as("bytes in 100 steps").isLessThan(100L);
        }
    }
}
