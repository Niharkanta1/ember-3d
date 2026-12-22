package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.physics.internal.PhysicsScene;

/** The {@link Water} of a {@link Physics} (F3-082): lifts and slows bodies before each step and tells who is in it. */
final class Waters {

    private static final Log LOG = Log.get("physics");
    /** A character is in water from this depth at its feet on, so it does not go in and out on wet sand. */
    private static final float WET_FEET = 0.05f;

    /** One water as it was at the last {@link #sync}. */
    private static final class Area {
        final int entity;
        Water component;
        final Vector3 least = new Vector3(Float.NaN, 0f, 0f);
        final Vector3 most = new Vector3();
        float density;
        final Vector3 flow = new Vector3();
        boolean rejected;
        boolean[] cells;
        int across;
        int stamp;

        Area(int entity) {
            this.entity = entity;
        }

        /** Whether there is water at a place that the box holds. */
        boolean wet(float x, float z) {
            if (cells == null) {
                return true;
            }
            int down = cells.length / across;
            int cx = Math.min(across - 1, Math.max(0, (int) ((x - least.x) / (most.x - least.x) * across)));
            int cz = Math.min(down - 1, Math.max(0, (int) ((z - least.z) / (most.z - least.z) * down)));
            return cells[cz * across + cx];
        }
    }

    /**
     * Times {@link Water#linearDrag}: how much of its speed up or down a body under water loses per second. The
     * library's drag grows with the square of the speed and is next to nothing for a body that bobs.
     */
    private static final float SETTLE = 5f;
    /** The same on top for a body half under: bobbing makes waves, which take its speed away. */
    private static final float WAVES = 10f;

    private final World world;
    /** Null: nothing is reported. */
    private final EventBus events;
    private final Family family;
    private final Array<Area> areas = new Array<>(false, 8);
    private int stamp;
    /** Characters and bodies that are in water. */
    private final IntSet wet = new IntSet();
    private final IntArray gone = new IntArray();
    private final Vector3 least = new Vector3();
    private final Vector3 most = new Vector3();
    private final Vector3 middle = new Vector3();
    private final Vector3 scale = new Vector3();

    Waters(World world, EventBus events) {
        this.world = world;
        this.events = events;
        family = world.family(Water.class, Transform.class);
    }

    /** Whether no step needs to look at water. */
    boolean idle() {
        return areas.size == 0 && wet.size == 0;
    }

    /** Takes over the components; wakes the bodies at a water that came, changed or went. */
    void sync(PhysicsScene scene) {
        stamp++;
        IntArray members = family.entities();
        for (int i = 0; i < members.size; i++) {
            int entity = members.get(i);
            Area area = find(entity);
            if (area == null) {
                area = new Area(entity);
                areas.add(area);
            }
            area.stamp = stamp;
            read(area, scene);
        }
        for (int i = areas.size - 1; i >= 0; i--) {
            if (areas.get(i).stamp != stamp) {
                wake(areas.get(i), scene);
                areas.removeIndex(i);
            }
        }
    }

    private Area find(int entity) {
        for (int i = 0; i < areas.size; i++) {
            if (areas.get(i).entity == entity) {
                return areas.get(i);
            }
        }
        return null;
    }

    private void read(Area area, PhysicsScene scene) {
        Water water = world.get(area.entity, Water.class);
        boolean body = world.get(area.entity, RigidBody.class) != null;
        if (body && (!area.rejected || area.component != water)) {
            LOG.error(Physics.name(world, area.entity) + " gets no water: it has a RigidBody too, and water is no body; "
                    + "put them on two entities");
        }
        area.component = water;
        if (body) {
            if (!area.rejected) {
                wake(area, scene);
                area.rejected = true;
                area.least.x = Float.NaN;
            }
            return;
        }
        area.rejected = false;
        check(area.entity, water);
        Transform t = world.get(area.entity, Transform.class);
        if (t.getParent() == World.NONE) {
            middle.set(t.position);
        } else {
            world.transforms().getWorldPosition(area.entity, middle);
        }
        Physics.worldScale(world, t, scale);
        float x = water.halfExtents.x * Math.abs(scale.x);
        float y = water.halfExtents.y * Math.abs(scale.y);
        float z = water.halfExtents.z * Math.abs(scale.z);
        least.set(middle.x - x, middle.y - y, middle.z - z);
        most.set(middle.x + x, middle.y + y, middle.z + z);
        if (least.equals(area.least) && most.equals(area.most) && area.density == water.density
                && area.flow.equals(water.flow) && area.cells == water.cells) {
            return;
        }
        wake(area, scene);   // what floated where it was
        area.least.set(least);
        area.most.set(most);
        area.density = water.density;
        area.flow.set(water.flow);
        area.cells = water.cells;
        area.across = water.across;
        wake(area, scene);
    }

    private void check(int entity, Water water) {
        Vector3 half = water.halfExtents;
        if (!(half.x > 0f && half.y > 0f && half.z > 0f) || !Physics.finite(half)) {
            throw new IllegalArgumentException(Physics.name(world, entity) + ": Water.halfExtents is " + half
                    + "; each must be above 0");
        }
        if (!(water.density > 0f) || !Float.isFinite(water.density)) {
            throw new IllegalArgumentException(Physics.name(world, entity) + ": Water.density is " + water.density
                    + " and must be above 0");
        }
        if (!(water.linearDrag >= 0f && water.angularDrag >= 0f && water.deep >= 0f)
                || !Physics.finite(water.flow)) {
            throw new IllegalArgumentException(Physics.name(world, entity) + ": Water.linearDrag (" + water.linearDrag
                    + "), angularDrag (" + water.angularDrag + ") and deep (" + water.deep
                    + ") must be 0 or more and flow (" + water.flow + ") finite");
        }
    }

    private static void wake(Area area, PhysicsScene scene) {
        if (!Float.isNaN(area.least.x)) {
            scene.wakeIn(area.least, area.most);
        }
    }

    /**
     * Gives an awake dynamic body the push of the water it is in for the coming step.
     *
     * @param at where the body is
     */
    void push(int entity, PhysicsScene.Body body, Vector3 at, float gravityX, float gravityY, float gravityZ,
            float delta, PhysicsScene scene) {
        boolean in = false;
        boolean measured = false;
        float speed = -1f;
        float dry = 1f;   // the part of it over no water yet: where two lie in one place, one counts
        for (int i = 0; i < areas.size; i++) {
            Area area = areas.get(i);
            if (area.rejected || !near(area, at, body.reach) || !area.wet(at.x, at.z)) {
                continue;
            }
            if (!measured) {
                scene.readBounds(body);
                measured = true;
                least.set(scene.x, scene.y, scene.z);
                most.set(scene.qx, scene.qy, scene.qz);
            }
            if (least.y >= area.most.y || most.y <= area.least.y) {
                continue;
            }
            // The library knows a surface and no sides: the part of the body over the water counts.
            float share = Math.min(dry, part(least.x, most.x, area.least.x, area.most.x)
                    * part(least.z, most.z, area.least.z, area.most.z));
            if (share <= 0f) {
                continue;
            }
            dry -= share;
            float under = part(least.y, most.y, area.least.y, area.most.y);
            if (!wet.contains(entity) && speed < 0f) {
                scene.readVelocity(body);
                speed = Vector3.len(scene.x, scene.y, scene.z);
            }
            in |= scene.lift(body, area.most.y, area.density * share, area.component.linearDrag * share,
                    area.component.angularDrag * share,
                    (SETTLE * under + WAVES * 4f * under * (1f - under)) * area.component.linearDrag * share,
                    area.flow, gravityX, gravityY, gravityZ, delta);
        }
        mark(entity, in, speed);
    }

    private static boolean near(Area area, Vector3 at, float reach) {
        return at.x + reach > area.least.x && at.x - reach < area.most.x
                && at.y + reach > area.least.y && at.y - reach < area.most.y
                && at.z + reach > area.least.z && at.z - reach < area.most.z;
    }

    private static float part(float from, float to, float least, float most) {
        float over = Math.min(to, most) - Math.max(from, least);
        return over <= 0f ? 0f : to - from <= 0f ? 1f : Math.min(1f, over / (to - from));
    }

    /** Notices a character with its feet at a place going in or out. */
    void feet(int entity, Vector3 feet, float speed) {
        float depth = depth(feet.x, feet.y, feet.z);
        mark(entity, depth > (wet.contains(entity) ? 0f : WET_FEET), speed);
    }

    private void mark(int entity, boolean in, float speed) {
        if (in) {
            if (!wet.contains(entity)) {
                wet.add(entity);
                if (events != null) {
                    events.queue(new EnteredWater(entity, Math.max(0f, speed)));
                }
            }
        } else if (wet.size > 0 && wet.contains(entity)) {
            wet.remove(entity);
            if (events != null) {
                events.queue(new LeftWater(entity));
            }
        }
    }

    /** Forgets an entity whose body or capsule is gone; nothing is sent. */
    void forget(int entity) {
        wet.remove(entity);
    }

    /** Forgets characters that are gone, or are none any more. */
    void forgetGone() {
        if (wet.size == 0) {
            return;
        }
        gone.clear();
        for (IntSet.IntSetIterator it = wet.iterator(); it.hasNext;) {
            int entity = it.next();
            if (!world.isAlive(entity) || !world.has(entity, RigidBody.class) && !world.has(entity, CapsuleBody.class)) {
                gone.add(entity);
            }
        }
        for (int i = 0; i < gone.size; i++) {
            wet.remove(gone.get(i));
        }
    }

    private float depth(float x, float y, float z) {
        Area area = at(x, y, y, z);
        return area == null ? 0f : area.most.y - y;
    }

    /** The water with the highest surface over a line from {@code bottom} up to {@code top}, or null. */
    private Area at(float x, float bottom, float top, float z) {
        Area best = null;
        for (int i = 0; i < areas.size; i++) {
            Area a = areas.get(i);
            if (!a.rejected && x >= a.least.x && x <= a.most.x && z >= a.least.z && z <= a.most.z
                    && a.most.y > bottom && a.least.y <= top && a.wet(x, z) && (best == null
                            || a.most.y > best.most.y)) {
                best = a;
            }
        }
        return best;
    }

    boolean find(float x, float bottom, float top, float z, WaterHit out) {
        Area area = at(x, bottom, top, z);
        if (area == null) {
            return false;
        }
        out.water = area.entity;
        out.level = area.most.y;
        out.depth = area.most.y - bottom;
        out.flow.set(area.flow);
        return true;
    }
}
