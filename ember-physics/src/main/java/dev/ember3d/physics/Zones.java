package dev.ember3d.physics;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.TriggerEntered;
import dev.ember3d.collision.TriggerExited;
import dev.ember3d.event.EventBus;
import dev.ember3d.physics.internal.PhysicsScene;
import dev.ember3d.physics.internal.SceneQueries;

/**
 * The triggers of a {@link Physics} (F3-061). They are no bodies of the physics library, whose own sensors must stay
 * awake to see sleeping bodies: after a step each asks what overlaps it and compares with the step before.
 */
final class Zones {

    /** One trigger. */
    static final class Zone {
        final int entity;
        final SceneQueries.Zone shape;
        final Vector3 position = new Vector3();
        final Quaternion rotation = new Quaternion();
        /** The entities in it after the last look, sorted. */
        IntArray inside = new IntArray();

        Zone(int entity, SceneQueries.Zone shape) {
            this.entity = entity;
            this.shape = shape;
        }

        void place(PhysicsScene scene, Vector3 position, Quaternion rotation) {
            this.position.set(position);
            this.rotation.set(rotation);
            scene.queries.place(shape, position, rotation);
        }
    }

    /** Null: nothing is reported. */
    private final EventBus events;
    private final Array<Zone> zones = new Array<>(false, 16);
    private IntArray now = new IntArray();
    /** Something changed that a sleeping scene would not show. */
    private boolean look;

    Zones(EventBus events) {
        this.events = events;
    }

    void add(Zone zone) {
        zones.add(zone);
        look = true;
    }

    /** Takes a zone away and frees its shape. */
    void remove(Zone zone, PhysicsScene scene) {
        zones.removeValue(zone, true);
        scene.removeZone(zone.shape);
    }

    /** Reports that everything a zone held has left it. */
    void leave(Zone zone) {
        for (int i = 0; i < zone.inside.size; i++) {
            exited(zone, zone.inside.get(i));
        }
        zone.inside.clear();
    }

    /** Looks again after the next step, even if everything sleeps. */
    void lookAgain() {
        look = true;
    }

    /** Compares every zone with the step before and queues the differences. */
    void update(PhysicsScene scene, int[] entityByIndex, boolean moved) {
        if (!moved && !look) {
            return;
        }
        look = false;
        for (int i = 0; i < zones.size; i++) {
            Zone zone = zones.get(i);
            int found = scene.queries.overlapZone(zone.shape);
            now.clear();
            for (int k = 0; k < found; k++) {
                now.add(entityByIndex[scene.queries.found(k)]);
            }
            sortOnce(now);
            compare(zone);
            IntArray before = zone.inside;
            zone.inside = now;
            now = before;
        }
    }

    private void compare(Zone zone) {
        IntArray before = zone.inside;
        int a = 0;
        int b = 0;
        while (a < before.size || b < now.size) {
            if (b == now.size || a < before.size && before.get(a) < now.get(b)) {
                exited(zone, before.get(a++));
            } else if (a == before.size || now.get(b) < before.get(a)) {
                int entity = now.get(b++);
                if (events != null) {
                    events.queue(new TriggerEntered(zone.entity, entity));
                }
            } else {
                a++;
                b++;
            }
        }
    }

    private void exited(Zone zone, int entity) {
        if (events != null) {
            events.queue(new TriggerExited(zone.entity, entity));
        }
    }

    /** Sorts and drops what is there twice. */
    private static void sortOnce(IntArray list) {
        if (list.size < 2) {
            return;
        }
        list.sort();
        int kept = 1;
        for (int i = 1; i < list.size; i++) {
            if (list.get(i) != list.get(kept - 1)) {
                list.set(kept++, list.get(i));
            }
        }
        list.size = kept;
    }

    void close(PhysicsScene scene) {
        for (int i = 0; i < zones.size; i++) {
            scene.removeZone(zones.get(i).shape);
        }
        zones.clear();
    }
}
