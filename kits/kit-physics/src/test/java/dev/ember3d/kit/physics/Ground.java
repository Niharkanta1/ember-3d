package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** A world with physics and characters for the tests, stepped as a game steps it. */
final class Ground implements AutoCloseable {

    static final float STEP = 1f / 60f;

    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final Physics physics = new Physics(world, noAssets(), events);
    final List<Object> sent = new ArrayList<>();
    final PhysicsCharacters characters = new PhysicsCharacters(physics);
    private final TimeState time = new TimeState(STEP);

    Ground() {
        world.addSystem(new CharacterControllerSystem(world, events, characters));
        world.addSystem(new PhysicsSystem(world, physics));
        events.monitor(sent::add);
    }

    /** The shapes used here need none. */
    private static Assets noAssets() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> {
                    throw new AssertionError(method.getName());
                });
    }

    void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
    }

    void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds / STEP); i++) {
            step();
        }
    }

    int box(RigidBody.Type type, float hx, float hy, float hz, float x, float y, float z) {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(x, y, z);
        RigidBody body = world.add(entity, new RigidBody());
        body.type = type;
        body.halfExtents.set(hx, hy, hz);
        return entity;
    }

    /** A static box whose top is at y = 0. */
    int floor() {
        return box(RigidBody.Type.STATIC, 40f, 0.5f, 40f, 0f, -0.5f, 0f);
    }

    /** A ramp that starts at the floor at z = 4 and rises along +Z for 12 metres. */
    int ramp(float degrees) {
        double a = Math.toRadians(degrees);
        float cos = (float) Math.cos(a);
        float sin = (float) Math.sin(a);
        int ramp = box(RigidBody.Type.STATIC, 3f, 0.25f, 6f, 0f, 6f * sin - 0.25f * cos, 4f + 6f * cos + 0.25f * sin);
        at(ramp).setRotation(0f, -degrees, 0f);
        Vector3 front = at(ramp).getForward(new Vector3());
        if (front.y < 0f) {
            at(ramp).setRotation(0f, degrees, 0f);
        }
        return ramp;
    }

    int platform(float x, float y, float z, float byX, float byY, float byZ) {
        int entity = box(RigidBody.Type.KINEMATIC, 1.5f, 0.1f, 1.5f, x, y, z);
        world.add(entity, new PathMover()).by.set(byX, byY, byZ);
        return entity;
    }

    int crate(float mass, float x, float z) {
        int entity = box(RigidBody.Type.DYNAMIC, 0.4f, 0.4f, 0.4f, x, 0.4f, z);
        world.get(entity, RigidBody.class).mass = mass;
        return entity;
    }

    int hero(float x, float y, float z) {
        int entity = world.create();
        world.setName(entity, "hero" + entity);
        world.add(entity, new Transform()).teleport(x, y, z);
        world.add(entity, new CapsuleBody());
        world.add(entity, new CharacterController());
        return entity;
    }

    Transform at(int entity) {
        return world.get(entity, Transform.class);
    }

    Vector3 pos(int entity) {
        return at(entity).position;
    }

    CharacterController walker(int entity) {
        return world.get(entity, CharacterController.class);
    }

    void walk(int entity, float x, float z) {
        walker(entity).moveX = x;
        walker(entity).moveZ = z;
    }

    <T> List<T> sent(Class<T> type) {
        return sent.stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Override
    public void close() {
        world.clear();
    }
}
