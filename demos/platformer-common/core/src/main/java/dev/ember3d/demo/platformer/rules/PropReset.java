package dev.ember3d.demo.platformer.rules;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.demo.platformer.component.CrystalGate;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.ArrayList;
import java.util.List;

/**
 * Remembers where a level's loose bodies and movers start, and puts them back, so that no crate pushed into a corner
 * ends a run. Nothing is loaded or made anew.
 */
final class PropReset {

    private record LooseBody(int entity, Vector3 position, Quaternion rotation) {
    }

    private record Mover(int entity, float time, boolean running) {
    }

    private final World world;
    private final Physics physics;
    private final List<LooseBody> looseBodies = new ArrayList<>();
    private final List<Mover> movers = new ArrayList<>();

    /** Reads the start of everything that is in {@code world} now. */
    PropReset(World world, Physics physics) {
        this.world = world;
        this.physics = physics;
        IntArray bodies = world.family(Transform.class, RigidBody.class).entities();
        for (int i = 0; i < bodies.size; i++) {
            int entity = bodies.get(i);
            if (world.get(entity, RigidBody.class).type == RigidBody.Type.DYNAMIC) {
                Transform transform = world.get(entity, Transform.class);
                looseBodies.add(new LooseBody(entity, transform.position.cpy(), transform.rotation.cpy()));
            }
        }
        IntArray moving = world.family(PathMover.class).entities();
        for (int i = 0; i < moving.size; i++) {
            if (world.has(moving.get(i), CrystalGate.class)) {
                continue;   // opened once, it stays open
            }
            PathMover mover = world.get(moving.get(i), PathMover.class);
            movers.add(new Mover(moving.get(i), mover.time, mover.running));
        }
    }

    /** Puts everything back to its start. */
    void restoreAll() {
        for (LooseBody body : looseBodies) {
            restore(body);
        }
        for (Mover start : movers) {
            PathMover mover = world.get(start.entity(), PathMover.class);
            if (mover != null) {
                mover.time = start.time();
                mover.running = start.running();
            }
        }
    }

    /** Puts the bodies back that fell below {@code height}. */
    void restoreFallen(float height) {
        for (int i = 0; i < looseBodies.size(); i++) {
            LooseBody body = looseBodies.get(i);
            Transform transform = world.get(body.entity(), Transform.class);
            if (transform != null && transform.position.y < height) {
                restore(body);
            }
        }
    }

    private void restore(LooseBody body) {
        Transform transform = world.get(body.entity(), Transform.class);
        if (transform == null) {
            return;
        }
        transform.teleport(body.position());
        transform.rotation.set(body.rotation());
        physics.setVelocity(body.entity(), 0f, 0f, 0f);
        physics.setSpin(body.entity(), 0f, 0f, 0f);
    }
}
