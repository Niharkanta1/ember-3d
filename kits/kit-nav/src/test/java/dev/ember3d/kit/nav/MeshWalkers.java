package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.ai.WalkerAtLink;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.character.Jumped;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavMesh;
import java.util.ArrayList;
import java.util.List;

/** Brains, walkers in and out of a crowd, and characters with a jump on a navmesh (F3-100). */
final class MeshWalkers {

    static final float STEP = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final BrainSystem brains = new BrainSystem(world);
    final NavMeshBackend nav;
    final List<WalkerAtLink> links = new ArrayList<>();
    final List<Jumped> jumps = new ArrayList<>();
    private final TimeState time = new TimeState(STEP);

    MeshWalkers(NavMesh mesh, HeightCharacters.Floors floors) {
        nav = new NavMeshBackend(mesh, 2048, new NavCrowd(mesh));
        world.addSystem(brains);
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(new CharacterControllerSystem(world, events, new HeightCharacters(world, floors)));
        events.onGlobal(WalkerAtLink.class, links::add);
        events.onGlobal(Jumped.class, jumps::add);
    }

    int walker(Vector3 at, boolean inCrowd) {
        int e = world.create();
        world.add(e, new Transform()).teleport(at.x, at.y, at.z);
        world.add(e, new HeightCharacters.Feet());
        world.add(e, new CharacterController());
        world.add(e, new Jump());
        world.add(e, new Intent());
        world.add(e, new Walker());
        if (inCrowd) {
            world.add(e, new CrowdAgent()).mode = CrowdAgent.Mode.DESIRED_VELOCITY;
        }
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
