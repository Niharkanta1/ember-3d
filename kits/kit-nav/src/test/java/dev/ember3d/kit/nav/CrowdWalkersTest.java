package dev.ember3d.kit.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavMesh;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 24 walkers in a crowd, moved by planar collision, after a target that runs for two minutes (F3-100, criterion 2). */
class CrowdWalkersTest {

    private static final float STEP = 1f / 60f;
    private static final int COUNT = 24;
    /** x0, z0, x1, z1 of the walls inside the hall of 32 x 32 m. */
    private static final float[][] WALLS = {{10f, 6f, 11f, 26f}, {21f, 6f, 22f, 14f}, {21f, 18f, 22f, 26f},
            {14f, 15f, 18f, 17f}};

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final Collision collision = new Collision(world, events);

    @Test
    void whoIsBusyStandsAndGoesOnAfterwards() {
        NavMesh mesh = new MeshLevel().floor(0f, 0f, 0f, 32f, 32f).build();
        NavKitBridge.addSystems(world, events, new NavMeshBackend(mesh, 2048, new NavCrowd(mesh)));
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new CollisionSystem(world, collision));
        int e = world.create();
        Vector3 at = world.add(e, new Transform()).position.set(2f, 0f, 16f);
        world.add(e, new Collider()).radius = 0.4f;
        world.add(e, new Mover());
        world.add(e, new Intent());
        world.add(e, new CharacterMotor()).speed = 4f;
        world.add(e, new CrowdAgent()).mode = CrowdAgent.Mode.DESIRED_VELOCITY;
        world.add(e, new Walker()).goTo(new Vector3(30f, 0f, 16f));
        run(60);
        float gone = at.x;
        assertThat(gone).isGreaterThan(3f);
        world.add(e, new Busy());
        run(30);   // it slows down
        float held = at.x;
        run(60);
        assertThat(at.x).isCloseTo(held, within(0.01f));
        world.remove(e, Busy.class);
        run(60);
        assertThat(at.x).isGreaterThan(held + 2f);
    }

    private void run(int steps) {
        TimeState time = new TimeState(STEP);
        for (int i = 0; i < steps; i++) {
            world.runPhase(Phase.FIXED, time);
            events.beginFrame();
            events.flush();
        }
    }

    private void wall(MeshLevel level, float x0, float z0, float x1, float z1) {
        level.box(x0, 0f, z0, x1, 3f, z1);
        int e = world.create();
        world.add(e, new Transform()).teleport((x0 + x1) / 2f, 0f, (z0 + z1) / 2f);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = (x1 - x0) / 2f;
        c.halfZ = (z1 - z0) / 2f;
    }

    /** Round the walls and through the door at x 21.5, a corner every few seconds. */
    private static void run(float seconds, Vector3 out) {
        float[] way = {4f, 16f, 4f, 3f, 26f, 3f, 28f, 16f, 16f, 20f, 16f, 29f, 4f, 29f};
        int corners = way.length / 2;
        float at = seconds / 5f;
        int i = (int) at % corners;
        int j = (i + 1) % corners;
        float part = at - (int) at;
        out.set(way[i * 2] + (way[j * 2] - way[i * 2]) * part, 0f, way[i * 2 + 1]
                + (way[j * 2 + 1] - way[i * 2 + 1]) * part);
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L})
    void noneIsStuckBehindARunningTarget(long seed) {
        RandomXS128 random = new RandomXS128(seed);
        MeshLevel level = new MeshLevel().floor(0f, 0f, 0f, 32f, 32f);
        for (float[] w : WALLS) {
            wall(level, w[0], w[1], w[2], w[3]);
        }
        NavMesh mesh = level.build();
        NavMeshBackend nav = new NavMeshBackend(mesh, 2048, new NavCrowd(mesh));
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new CollisionSystem(world, collision));
        int target = world.create();
        Vector3 prey = world.add(target, new Transform()).position;
        run(0f, prey);
        int[] all = new int[COUNT];
        for (int i = 0; i < COUNT; i++) {
            int e = world.create();
            all[i] = e;
            world.add(e, new Transform()).teleport(24f + i % 4 * 1.3f + random.nextFloat() * 0.3f, 0f,
                    20f + i / 4 * 1.3f + random.nextFloat() * 0.3f);
            world.add(e, new Collider()).radius = 0.4f;
            world.add(e, new Mover());
            world.add(e, new Intent());
            world.add(e, new CharacterMotor()).speed = 5f;
            CrowdAgent agent = world.add(e, new CrowdAgent());
            agent.mode = CrowdAgent.Mode.DESIRED_VELOCITY;
            agent.maxAcceleration = 20f;
            Walker w = world.add(e, new Walker());
            w.arrivalDistance = 2.5f;
            w.follow(target);
        }
        collision.step();

        TimeState time = new TimeState(STEP);
        Vector3[] from = new Vector3[COUNT];
        float[] since = new float[COUNT];
        float longest = 0f;
        float farthest = 0f;
        for (int i = 0; i < 120 * 60; i++) {
            run(i * STEP, prey);
            world.runPhase(Phase.FIXED, time);
            events.beginFrame();
            events.flush();
            for (int k = 0; k < COUNT; k++) {
                Vector3 p = world.get(all[k], Transform.class).position;
                float away = p.dst(prey);
                // Stuck: not a half metre from where it was, though far from the target.
                if (from[k] == null || away < 6f || p.dst(from[k]) > 0.5f) {
                    from[k] = p.cpy();
                    since[k] = 0f;
                }
                since[k] += STEP;
                longest = Math.max(longest, since[k]);
                farthest = i > 40 * 60 ? Math.max(farthest, away) : 0f;
            }
        }
        assertThat(longest).as("seconds stuck").isLessThan(3f);
        assertThat(farthest).as("metres behind").isLessThan(20f);
        for (int e : all) {
            Vector3 p = world.get(e, Transform.class).position;
            for (float[] w : WALLS) {
                assertThat(p.x > w[0] && p.x < w[2] && p.z > w[1] && p.z < w[3]).as("in a wall").isFalse();
            }
        }
    }
}
