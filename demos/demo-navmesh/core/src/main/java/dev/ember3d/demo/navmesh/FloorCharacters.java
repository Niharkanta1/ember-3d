package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterBackend;
import dev.ember3d.kit.character.CharacterHit;
import dev.ember3d.kit.character.CharacterMove;

/**
 * Moves {@code CharacterController}s without physics (F3-101): over floors given as heights, up steps of
 * {@value #STEP} m, and along the walls of planar collision. What rises higher in front of a character is a wall, too,
 * and so is the end of all floors. Characters need a {@link Mover} and a circle {@link Collider} that begins above
 * the step.
 */
final class FloorCharacters implements CharacterBackend {

    /** The floors above and below a point. */
    interface Floors {
        /** Adds the heights of all floors at a point, in any order; none beyond their end. */
        void at(float x, float z, FloatArray out);

        /** The level of the water over a point's lowest floor; NaN without any. */
        default float waterLevel(float x, float z) {
            return Float.NaN;
        }
    }

    static final float STEP = 0.45f;
    /** Floors this far above the feet are overhead. */
    private static final float HEAD = 1.7f;
    /** How far ahead of its middle it looks for a wall, metres. */
    private static final float AHEAD = 0.3f;
    /** Deeper water is not stepped into. */
    private static final float DEEP = 0.9f;
    private static final float UNEVEN = 0.1f;

    private final World world;
    private final Collision collision;
    private final Floors floors;
    private final FloatArray found = new FloatArray();

    FloorCharacters(World world, Collision collision, Floors floors) {
        this.world = world;
        this.collision = collision;
        this.floors = floors;
    }

    /** The floor to stand on at a point, or NaN where a wall is or no floor at all. */
    static float floor(Floors floors, float x, float z, float feet, FloatArray found) {
        found.clear();
        floors.at(x, z, found);
        float best = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < found.size; i++) {
            float h = found.get(i);
            if (h > feet + STEP && h < feet + HEAD) {
                return Float.NaN;
            }
            if (h <= feet + STEP && h > best) {
                best = h;
            }
        }
        return best == Float.NEGATIVE_INFINITY ? Float.NaN : best;
    }

    private boolean blocked(float x, float z, float feet) {
        return Float.isNaN(floor(floors, x, z, feet, found));
    }

    @Override
    public Class<?> marker() {
        return Mover.class;
    }

    @Override
    public boolean move(int entity, Vector3 velocity, boolean stick, float delta, CharacterMove out) {
        Vector3 p = world.get(entity, Transform.class).position;
        float x = p.x;
        float y = p.y;
        float z = p.z;
        float dx = velocity.x * delta;
        float dz = velocity.z * delta;
        out.wall = World.NONE;
        out.wallNormal.setZero();
        // each way for itself, so that it slides along
        if (dx != 0f && blocked(x + dx + Math.signum(dx) * AHEAD, z, y)) {
            out.wallNormal.x = -Math.signum(dx);
            dx = 0f;
        }
        if (dz != 0f && blocked(x + dx, z + dz + Math.signum(dz) * AHEAD, y)) {
            out.wallNormal.z = -Math.signum(dz);
            dz = 0f;
        }
        if (dx != 0f || dz != 0f) {
            Mover mover = world.get(entity, Mover.class);
            collision.move(entity, dx, dz);
            if (mover.hit) {
                out.wall = mover.hitEntity;
                out.wallNormal.set(mover.normalX, 0f, mover.normalZ);
            }
        }
        out.wallNormal.nor();
        p.y = y + velocity.y * delta;
        float h = floor(floors, p.x, p.z, Math.max(y, p.y), found);
        if (Float.isNaN(h)) {   // pushed into a wall: it stays at its height until it is out again
            h = y;
        }
        out.grounded = p.y <= h + (stick ? STEP : 0f) && velocity.y <= 0.01f + (stick ? Math.abs(velocity.y) : 0f);
        if (out.grounded) {
            p.y = h;
        }
        out.sliding = false;
        out.ceiling = false;
        out.crushedBy = World.NONE;
        out.ground = World.NONE;
        out.groundNormal.set(0f, 1f, 0f);
        out.groundVelocity.setZero();
        out.turned = 0f;
        out.moved.set(p.x - x, p.y - y, p.z - z);
        return true;
    }

    @Override
    public float radius(int entity) {
        return world.get(entity, Collider.class).radius;
    }

    @Override
    public float height(int entity) {
        return HEAD;
    }

    @Override
    public float maxSlope(int entity) {
        return 50f;
    }

    @Override
    public float waterDepth(int entity) {
        Vector3 p = world.get(entity, Transform.class).position;
        float level = floors.waterLevel(p.x, p.z);
        return level > p.y ? level - p.y : 0f;   // false for NaN
    }

    @Override
    public boolean tooDeep(int entity, Vector3 feet) {
        float level = floors.waterLevel(feet.x, feet.z);
        if (Float.isNaN(level)) {
            return false;
        }
        float ground = floor(floors, feet.x, feet.z, feet.y, found);
        float now = level - feet.y;
        return level - ground > (now > DEEP ? now + UNEVEN : DEEP);
    }

    @Override
    public boolean hold(int body, Vector3 point, Vector3 local) {
        return false;
    }

    @Override
    public boolean follow(int body, Vector3 local, float delta, Vector3 out) {
        return false;
    }

    @Override
    public boolean fits(int entity, Vector3 feet) {
        return !blocked(feet.x, feet.z, feet.y);
    }

    @Override
    public boolean cast(int entity, Vector3 from, Vector3 to, float radius, int mask, CharacterHit out) {
        return false;
    }
}
