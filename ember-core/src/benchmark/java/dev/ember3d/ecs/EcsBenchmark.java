package dev.ember3d.ecs;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import java.util.Arrays;
import java.util.Locale;

/**
 * F-003 performance target: 5,000 entities with 3 systems at 60 fps. Simulates 60 Hz frames through the real
 * game loop (one fixed step per frame) and reports the time the ECS needs per frame. Run with
 * {@code gradlew :ember-core:benchmarkEcs}; numbers are recorded in F3-001.
 *
 * <p>F3-001 adds 3D transforms and the render-matrix pass: 1,000 of the entities are children, in chains 4 levels
 * deep under moving roots, and the pass runs at the start of every RENDER phase. The pass is also timed alone.
 */
public final class EcsBenchmark {

    static final class Velocity {
        final Vector3 value = new Vector3();
    }

    static final class Lifetime {
        float seconds;
    }

    private static final int ENTITIES = 5_000;
    private static final int CHILDREN = 1_000;
    private static final int WARMUP_FRAMES = 2_000;
    private static final int MEASURED_FRAMES = 6_000;
    private static final float BOUNDS = 1_000f;

    private static float checksum;

    private EcsBenchmark() {
    }

    public static void main(String[] args) {
        World world = new World(false);
        world.registerComponent(Velocity.class, Velocity::new);
        world.registerComponent(Lifetime.class, Lifetime::new);
        Family moving = world.family(Transform.class, Velocity.class);

        world.addSystem(new EntitySystem(Phase.FIXED, moving) {
            @Override
            protected void process(int entity, float delta) {
                world().get(entity, Transform.class).position.mulAdd(world().get(entity, Velocity.class).value, delta);
            }
        });
        world.addSystem(new EntitySystem(Phase.UPDATE, moving) {
            @Override
            protected void process(int entity, float delta) {
                Transform t = world().get(entity, Transform.class);
                Velocity v = world().get(entity, Velocity.class);
                if (t.position.x < 0 || t.position.x > BOUNDS) {
                    v.value.x = -v.value.x;
                }
                if (t.position.z < 0 || t.position.z > BOUNDS) {
                    v.value.z = -v.value.z;
                }
            }
        });
        Vector3 scratch = new Vector3();
        world.addSystem(new EntitySystem(Phase.LATE, world.family(Transform.class, Lifetime.class)) {
            @Override
            protected void process(int entity, float delta) {
                Lifetime life = world().get(entity, Lifetime.class);
                life.seconds -= delta;
                checksum += world().get(entity, Transform.class).getInterpolatedPosition(0.5f, scratch).x;
                if (life.seconds <= 0f) {
                    world().destroy(entity);   // churn: about 1% of entities are replaced per second
                }
            }
        });

        for (int i = 0; i < ENTITIES - CHILDREN - CHILDREN / 4; i++) {
            spawn(world, i);
        }
        spawnChains(world);

        TimeState time = new TimeState(1f / 60f);
        int[] spawned = {ENTITIES};
        GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
            world.runPhase(phase, time);
            if (phase == Phase.RENDER) {
                while (world.entityCount() < ENTITIES) {
                    spawn(world, spawned[0]++);
                }
                checksum += world.get(lastChild, Transform.class).renderMatrix().val[12];
            }
        }, 5);

        for (int i = 0; i < WARMUP_FRAMES; i++) {
            loop.frame();
        }
        long[] frameNanos = new long[MEASURED_FRAMES];
        for (int i = 0; i < MEASURED_FRAMES; i++) {
            long start = System.nanoTime();
            loop.frame();
            frameNanos[i] = System.nanoTime() - start;
        }

        Arrays.sort(frameNanos);
        double mean = Arrays.stream(frameNanos).average().orElse(0) / 1e6;
        System.out.printf(Locale.ROOT, "ECS benchmark: %d entities, 3 systems, %d measured frames (after %d warm-up)%n",
                ENTITIES, MEASURED_FRAMES, WARMUP_FRAMES);
        System.out.printf(Locale.ROOT, "  mean %.3f ms | median %.3f ms | p99 %.3f ms | max %.3f ms per frame%n",
                mean, frameNanos[MEASURED_FRAMES / 2] / 1e6, frameNanos[(int) (MEASURED_FRAMES * 0.99)] / 1e6,
                frameNanos[MEASURED_FRAMES - 1] / 1e6);
        System.out.printf(Locale.ROOT, "  budget at 60 fps: 16.667 ms; entities replaced: %d; checksum %.1f%n",
                spawned[0] - ENTITIES, checksum);
        IntArray live = new IntArray(world.entityCount());
        world.entities(live);
        long[] passNanos = new long[MEASURED_FRAMES];
        for (int i = 0; i < MEASURED_FRAMES; i++) {
            long start = System.nanoTime();
            world.transforms().updateRenderMatrices(0.5f, live);
            passNanos[i] = System.nanoTime() - start;
        }
        Arrays.sort(passNanos);
        System.out.printf(Locale.ROOT, "  render-matrix pass alone: %d transforms (%d children, 4 deep): "
                        + "median %.3f ms | p99 %.3f ms%n", live.size, CHILDREN,
                passNanos[MEASURED_FRAMES / 2] / 1e6, passNanos[(int) (MEASURED_FRAMES * 0.99)] / 1e6);
        System.out.printf(Locale.ROOT, "  JVM: %s %s, %s (%s)%n", System.getProperty("java.vendor"),
                System.getProperty("java.version"), System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    private static int lastChild = World.NONE;

    /** CHILDREN / 4 moving roots (no Lifetime, so they never expire), each with a chain of 4 children. */
    private static void spawnChains(World world) {
        for (int chain = 0; chain < CHILDREN / 4; chain++) {
            int root = world.create();
            world.add(root, Transform.class).teleport(chain * 3f, 0f, chain * 2f);
            world.add(root, Velocity.class).value.set(5f, 0f, 3f);
            int parent = root;
            for (int depth = 0; depth < 4; depth++) {
                int child = world.create();
                Transform ct = world.add(child, Transform.class);
                ct.position.set(0f, 1f, 0.5f);
                ct.setRotation(15f * depth, 0f, 0f);
                world.transforms().setParent(child, parent, false);
                parent = child;
            }
            lastChild = parent;
        }
    }

    private static void spawn(World world, int seed) {
        int e = world.create();
        Transform t = world.add(e, Transform.class);
        t.teleport((seed * 37) % BOUNDS, 0f, (seed * 91) % BOUNDS);
        t.setRotation(seed % 360, 0f, 0f);
        world.add(e, Velocity.class).value.set((seed % 13) - 6, 0f, (seed % 7) - 3).scl(20f);
        world.add(e, Lifetime.class).seconds = 10f + (seed % 900) / 10f;
    }
}
