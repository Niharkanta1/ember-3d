package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.List;

/** A character on {@link FlatGround} for the tests of the abilities, at any length of the step. */
final class Jumper {

    final World world = new World(false);
    final FlatGround flat = new FlatGround(world);
    final CharacterController c = new CharacterController();
    final List<Jumped.Kind> kinds = new ArrayList<>();
    final int hero = world.create();
    final float step;
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time;

    Jumper(int stepsPerSecond) {
        step = 1f / stepsPerSecond;
        time = new TimeState(step);
        world.add(hero, new Transform());
        world.add(hero, new FlatGround.Feet());
        world.add(hero, c);
        world.addSystem(new CharacterControllerSystem(world, events, flat));
        events.onGlobal(Jumped.class, j -> kinds.add(j.kind()));
        steps(1);
    }

    <T> T with(T component) {
        return world.add(hero, component);
    }

    Vector3 at() {
        return world.get(hero, Transform.class).position;
    }

    void press() {
        c.jumpAsked = true;
        c.jumpHeld = true;
    }

    void steps(int count) {
        for (int i = 0; i < count; i++) {
            world.runPhase(Phase.FIXED, time);
            events.beginFrame();
            events.flush();
        }
    }

    /** Steps until it falls, and returns the highest place. */
    float top() {
        float top = at().y;
        do {
            steps(1);
            top = Math.max(top, at().y);
        } while (c.velocity.y > 0f);
        return top;
    }
}
