package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.common.Intent;
import java.util.ArrayList;
import java.util.List;

/** Brains, walkers and characters with a jump over floors given as heights (F3-100). */
final class WalkerWorld {

    static final float STEP = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final BrainSystem brains = new BrainSystem(world);
    final WalkerSystem walkers;
    final List<WalkerAtLink> links = new ArrayList<>();
    private final TimeState time = new TimeState(STEP);

    WalkerWorld(NavBackend backend, HeightCharacters.Floors floors) {
        walkers = new WalkerSystem(world, backend, events);
        world.addSystem(brains);
        world.addSystem(walkers);
        world.addSystem(new CharacterControllerSystem(world, events, new HeightCharacters(world, floors)));
        events.onGlobal(WalkerAtLink.class, links::add);
    }

    int walker(float x, float y, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y, z);
        world.add(e, new HeightCharacters.Feet());
        world.add(e, new CharacterController());
        world.add(e, new Jump());
        world.add(e, new Intent());
        world.add(e, new Walker());
        return e;
    }

    Walker of(int e) {
        return world.get(e, Walker.class);
    }

    Vector3 at(int e) {
        return world.get(e, Transform.class).position;
    }

    void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
    }

    /** Steps until the walker is in a state; the seconds it took, or -1. */
    float until(int e, Walker.State state, float seconds) {
        for (int i = 1; i * STEP <= seconds; i++) {
            step();
            if (of(e).state == state) {
                return i * STEP;
            }
        }
        return -1f;
    }
}
