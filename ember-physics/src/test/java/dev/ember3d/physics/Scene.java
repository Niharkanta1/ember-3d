package dev.ember3d.physics;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.List;

/** A world with physics for the tests, stepped the way a game steps it. */
final class Scene implements AutoCloseable {

    static final float STEP = 1f / 60f;

    final World world = new World(true);
    final Physics physics;
    /** Null without events. */
    final DefaultEventBus events;
    final List<Object> sent = new ArrayList<>();
    private final TimeState time = new TimeState(STEP);

    Scene() {
        this(new PhysicsConfig());
    }

    Scene(PhysicsConfig config) {
        this(config, null);
    }

    private Scene(PhysicsConfig config, DefaultEventBus events) {
        this(config, events, null);
    }

    Scene(PhysicsConfig config, DefaultEventBus events, Assets assets) {
        this.events = events;
        physics = new Physics(config, world, assets, events);
        world.addSystem(new PhysicsSystem(world, physics));
        if (events != null) {
            events.monitor(sent::add);
        }
    }

    /** A scene whose events are handled after each step and kept in {@link #sent}. */
    static Scene withEvents() {
        return new Scene(new PhysicsConfig(), new DefaultEventBus(true));
    }

    Scene steps(int count) {
        for (int i = 0; i < count; i++) {
            world.runPhase(Phase.FIXED, time);
            if (events != null) {
                events.beginFrame();
                events.flush();
            }
        }
        return this;
    }

    Scene seconds(float seconds) {
        return steps(Math.round(seconds / STEP));
    }

    int add(RigidBody body, float x, float y, float z) {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(x, y, z);
        world.add(entity, body);
        return entity;
    }

    /** A static box whose top is at y = 0. */
    int floor() {
        return add(box(RigidBody.Type.STATIC, 20f, 0.5f, 20f), 0f, -0.5f, 0f);
    }

    Transform at(int entity) {
        return world.get(entity, Transform.class);
    }

    Vector3 velocity(int entity) {
        return physics.getVelocity(entity, new Vector3());
    }

    @Override
    public void close() {
        world.clear();
    }

    static RigidBody box(RigidBody.Type type, float hx, float hy, float hz) {
        RigidBody body = new RigidBody();
        body.type = type;
        body.halfExtents.set(hx, hy, hz);
        return body;
    }

    static RigidBody crate() {
        return box(RigidBody.Type.DYNAMIC, 0.3f, 0.3f, 0.3f);
    }

    static RigidBody ball(float radius) {
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.DYNAMIC;
        body.shape = RigidBody.Shape.SPHERE;
        body.radius = radius;
        return body;
    }

    static RigidBody capsule() {
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.DYNAMIC;
        body.shape = RigidBody.Shape.CAPSULE;
        body.radius = 0.25f;
        body.height = 1f;
        return body;
    }

    /** A barrel-like hull: 12 corners at each end, half a metre high, 0.25 m in radius. */
    static RigidBody hull() {
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.DYNAMIC;
        body.shape = RigidBody.Shape.HULL;
        body.vertices = new float[24 * 3];
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * (i % 12) / 12;
            body.vertices[i * 3] = 0.25f * (float) Math.cos(a);
            body.vertices[i * 3 + 1] = i < 12 ? -0.25f : 0.25f;
            body.vertices[i * 3 + 2] = 0.25f * (float) Math.sin(a);
        }
        return body;
    }

    static float height(float x, float z) {
        return 0.35f * (float) StrictMath.sin(x * 0.6f) * (float) StrictMath.cos(z * 0.5f);
    }

    /** A 24 m square of 1 m cells as a mesh; waves of 35 cm unless flat. */
    static RigidBody ground(boolean flat) {
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.MESH;
        body.vertices = new float[25 * 25 * 3];
        body.indices = new int[24 * 24 * 6];
        int n = 0;
        for (int i = 0; i < 25; i++) {
            for (int j = 0; j < 25; j++) {
                body.vertices[n++] = i - 12f;
                body.vertices[n++] = flat ? 0f : height(i - 12f, j - 12f);
                body.vertices[n++] = j - 12f;
            }
        }
        n = 0;
        for (int i = 0; i < 24; i++) {
            for (int j = 0; j < 24; j++) {
                int a = i * 25 + j;
                for (int index : new int[] {a, a + 1, a + 26, a, a + 26, a + 25}) {
                    body.indices[n++] = index;
                }
            }
        }
        return body;
    }

    /** 200 bodies dropped in a column of 5 by 5; mixed boxes, balls and capsules, or boxes only. */
    int[] heap(boolean boxesOnly) {
        RandomXS128 random = new RandomXS128(302L);
        int[] out = new int[200];
        for (int i = 0; i < out.length; i++) {
            float x = (i % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            float z = (i / 5 % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            RigidBody body = boxesOnly || i % 3 == 0 ? crate() : i % 3 == 1 ? ball(0.3f) : capsule();
            out[i] = add(body, x, 2f + (i / 25) * 1.1f, z);
        }
        return out;
    }
}
