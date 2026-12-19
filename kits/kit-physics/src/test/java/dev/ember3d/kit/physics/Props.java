package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsComponents;
import dev.ember3d.physics.PhysicsSystem;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * A world with physics, prefabs from JSON, health, the break system (F3-087) and explosions (F3-088), stepped as a game
 * steps it.
 */
final class Props implements AutoCloseable {

    static final float STEP = 1f / 60f;

    final PhysicsFootprintsTest.JsonAssets assets = new PhysicsFootprintsTest.JsonAssets();
    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final PrefabLibrary prefabs;
    final Physics physics = new Physics(world, assets, events);
    final HealthSystem health = new HealthSystem(world, events);
    final PieceSettings settings = new PieceSettings();
    final PropBreakSystem breaks;
    final Explosions explosions;
    /** What the explosions showed: "burst id", "sound id", "shake strength". */
    final List<String> shown = new ArrayList<>();
    final List<Object> sent = new ArrayList<>();
    private final TimeState time = new TimeState(STEP);
    /** The time with a frame of one step ({@code TimeState} advances frames only inside the engine). */
    private final Time frame = (Time) Proxy.newProxyInstance(Time.class.getClassLoader(), new Class<?>[] {Time.class},
            (proxy, method, args) -> method.getName().equals("delta") || method.getName().equals("unscaledDelta")
                    ? STEP : method.invoke(time, args));

    Props() {
        ComponentRegistry registry = new ComponentRegistry();
        new PhysicsComponents().register(registry);
        CommonKit.register(registry);
        PhysicsKit.register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        world.addSystem(health);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        explosions = new Explosions(world, physics, events, health, new Effects() {
            @Override
            public void burst(String effect, float x, float y, float z) {
                shown.add("burst " + effect);
            }

            @Override
            public void sound(String sound, float x, float y, float z) {
                shown.add("sound " + sound);
            }

            @Override
            public void shake(float strength, float x, float y, float z, float radius) {
                shown.add("shake " + strength);
            }
        }, 4);
        world.addSystem(explosions);
        breaks = new PropBreakSystem(world, physics, prefabs, events, health, settings);
        world.addSystem(breaks);
        events.monitor(sent::add);
        floor();
        piece("plank", "[0.3, 0.05, 0.1]");
        piece("chip", "[0.1, 0.05, 0.1]");
    }

    /** One frame: a fixed step, then the update, each followed by a flush. */
    void step() {
        events.beginFrame();
        world.runPhase(Phase.FIXED, time);
        events.flush();
        world.runPhase(Phase.UPDATE, frame);
        events.flush();
    }

    void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds / STEP); i++) {
            step();
        }
    }

    void floor() {
        assets.put("floor", "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": { \"type\": "
                + "\"STATIC\", \"shape\": \"BOX\", \"halfExtents\": [40, 0.5, 40] } } }");
        prefabs.spawn(world, "floor", 0f, -0.5f, 0f);
    }

    void piece(String id, String halfExtents) {
        assets.put(id, "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": { \"type\": "
                + "\"DYNAMIC\", \"shape\": \"BOX\", \"halfExtents\": " + halfExtents + ", \"density\": 400 } } }");
    }

    /** A crate prefab of 0.8 m with {@code health} (0 for none) and the extra fields of its {@code Breakable}. */
    void crate(String id, int health, String breakable, String body) {
        assets.put(id, "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": { \"type\": \"DYNAMIC\","
                + " \"shape\": \"BOX\", \"halfExtents\": [0.4, 0.4, 0.4], \"mass\": 40" + body + " },"
                + (health > 0 ? " \"Health\": { \"max\": " + health + ", \"invulnerableSeconds\": 0 }," : "")
                + " \"Breakable\": { \"pieces\": [\"plank\", \"plank\", \"chip\"], \"pieceOffsets\": [0.2, 0.1, 0,"
                + " -0.2, 0.1, 0, 0, 0.3, 0.2]" + breakable + " } } }");
    }

    /** A plain dynamic box prefab of 0.8 m and {@code mass} kg, with {@code extra} components. */
    void box(String id, float mass, String extra) {
        assets.put(id, "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": { \"type\": \"DYNAMIC\","
                + " \"shape\": \"BOX\", \"halfExtents\": [0.4, 0.4, 0.4], \"mass\": " + mass + " }" + extra + " } }");
    }

    /** A static wall of 0.2 by 2 by 2 m. */
    int wall(float x, float z) {
        if (!assets.files.containsKey("wall")) {
            assets.put("wall", "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": { \"type\": "
                    + "\"STATIC\", \"shape\": \"BOX\", \"halfExtents\": [0.1, 1, 1] } } }");
        }
        return prefabs.spawn(world, "wall", x, 1f, z);
    }

    int spawn(String id, float x, float y, float z) {
        return prefabs.spawn(world, id, x, y, z);
    }

    int hero(float x, float z) {
        int entity = world.create();
        world.setName(entity, "hero");
        world.add(entity, new Transform()).teleport(x, 0f, z);
        world.add(entity, new CapsuleBody()).mask = PieceSettings.withoutDebris(~0);
        world.add(entity, new CharacterController());
        return entity;
    }

    Vector3 pos(int entity) {
        return world.get(entity, Transform.class).position;
    }

    /** The pieces in use: entities with the system's debris marker that are active. */
    List<Integer> pieces() {
        List<Integer> out = new ArrayList<>();
        var family = world.family(PropBreakSystem.Debris.class).entities();
        for (int i = 0; i < family.size; i++) {
            if (world.get(family.get(i), PropBreakSystem.Debris.class).active) {
                out.add(family.get(i));
            }
        }
        return out;
    }

    <T> List<T> sent(Class<T> type) {
        return sent.stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Override
    public void close() {
        breaks.dispose();
        explosions.dispose();
        world.clear();
    }
}
