package dev.ember3d.collision;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;

/** A world with a {@link Collision} and helpers to add colliders (F3-023 tests). */
final class CollisionWorld {

    final World world = new World(true);
    final DefaultEventBus bus = new DefaultEventBus(false);
    final Collision collision = new Collision(world, bus);
    final Array<Object> events = new Array<>();

    CollisionWorld() {
        bus.onGlobal(TriggerEntered.class, events::add);
        bus.onGlobal(TriggerExited.class, events::add);
    }

    int box(float x, float z, float halfX, float halfZ, float yaw) {
        int e = entity(x, 0f, z, yaw);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
        return e;
    }

    int circle(float x, float z, float radius) {
        int e = entity(x, 0f, z, 0f);
        world.add(e, new Collider()).radius = radius;
        return e;
    }

    int polygon(float x, float z, float... points) {
        int e = entity(x, 0f, z, 0f);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.POLYGON;
        c.points = points;
        return e;
    }

    int mover(float x, float z, float radius) {
        int e = circle(x, z, radius);
        world.add(e, new Mover());
        return e;
    }

    int entity(float x, float y, float z, float yaw) {
        int e = world.create();
        Transform t = new Transform();
        t.position.set(x, y, z);
        t.setRotation(yaw, 0f, 0f);
        world.add(e, t);
        return e;
    }

    Transform t(int e) {
        return world.get(e, Transform.class);
    }

    Collider c(int e) {
        return world.get(e, Collider.class);
    }

    void step() {
        collision.step();
        bus.flush();
    }
}
