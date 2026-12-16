package dev.ember3d.demo.physics;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.TriggerZone;
import dev.ember3d.kit.common.TriggerZoneSystem;
import dev.ember3d.kit.common.ZoneEntered;
import dev.ember3d.kit.common.ZoneExited;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The kit's {@code TriggerZone} works with a zone of the physics (F3-061, acceptance 9). */
class KitZoneTest {

    private final World world = new World(true);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final List<Object> seen = new ArrayList<>();

    private int ball(float x, String tag) {
        int entity = world.create();
        world.add(entity, new Transform()).position.set(x, 3f, 0f);
        RigidBody body = world.add(entity, new RigidBody());
        body.type = RigidBody.Type.DYNAMIC;
        body.shape = RigidBody.Shape.SPHERE;
        body.radius = 0.2f;
        if (tag != null) {
            world.tag(entity, tag);
        }
        return entity;
    }

    /** The shapes used here need none. */
    private static Assets noAssets() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> {
                    throw new AssertionError(method.getName());
                });
    }

    @Test
    void onlyTheTaggedBodyEntersTheKitsZone() {
        Physics physics = new Physics(world, noAssets(), events);
        world.addSystem(new PhysicsSystem(world, physics));
        world.addSystem(new TriggerZoneSystem(world, events));
        events.on(ZoneEntered.class, seen::add);
        events.on(ZoneExited.class, seen::add);
        int zone = world.create();
        world.setName(zone, "pit");
        world.add(zone, new Transform());
        RigidBody body = world.add(zone, new RigidBody());
        body.halfExtents.set(2f, 1f, 1f);
        body.trigger = true;
        world.add(zone, new TriggerZone()).tag = "player";
        TimeState time = new TimeState(1f / 60f);
        int player = ball(1f, "player");
        ball(-1f, null);
        for (int i = 0; i < 120; i++) {
            world.runPhase(Phase.FIXED, time);
            events.beginFrame();
            events.flush();
        }
        assertThat(seen).containsExactly(new ZoneEntered(zone, player, "pit"), new ZoneExited(zone, player, "pit"));
        physics.dispose();
    }
}
