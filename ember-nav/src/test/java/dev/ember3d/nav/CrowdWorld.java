package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.List;

/** A world with a crowd in it, stepped 60 times a second, and what the crowd reported. */
final class CrowdWorld {

    static final float STEP = 1f / 60f;
    /** What {@link CrowdTurnsTest} runs the other tests with. */
    static int planEvery = 1;

    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final NavCrowd crowd;
    final CrowdSystem system;
    final List<CrowdArrived> arrived = new ArrayList<>();
    final List<CrowdNoWay> noWay = new ArrayList<>();
    final List<CrowdLinkReached> links = new ArrayList<>();
    private final TimeState time = new TimeState(STEP);

    CrowdWorld(NavMesh mesh) {
        this(mesh, 64);
    }

    CrowdWorld(NavMesh mesh, int maxAgents) {
        crowd = new NavCrowd(mesh, maxAgents, 0.6f);
        crowd.setPlanEvery(planEvery);
        system = new CrowdSystem(world, crowd, events);
        world.addSystem(system);
        events.onGlobal(CrowdArrived.class, arrived::add);
        events.onGlobal(CrowdNoWay.class, noWay::add);
        events.onGlobal(CrowdLinkReached.class, links::add);
    }

    int agent(float x, float y, float z) {
        return agent(x, y, z, new CrowdAgent());
    }

    int agent(float x, float y, float z, CrowdAgent agent) {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(x, y, z);
        world.add(entity, agent);
        return entity;
    }

    Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    void step() {
        world.runPhase(Phase.FIXED, time);
        events.flush();
    }

    void run(float seconds) {
        for (int i = Math.round(seconds / STEP); i > 0; i--) {
            step();
        }
    }

    /** Steps until an agent is in a state; the seconds that took, or -1 if it never was in {@code atMost}. */
    float until(int entity, CrowdState state, float atMost) {
        for (int i = 0; i <= atMost / STEP; i++) {
            if (crowd.state(entity) == state) {
                return i * STEP;
            }
            step();
        }
        return -1f;
    }
}
