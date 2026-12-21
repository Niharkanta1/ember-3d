package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterBackend;
import dev.ember3d.kit.character.CharacterHit;
import dev.ember3d.kit.character.CharacterMove;

/**
 * Moves characters over floors given as heights, without physics (F3-100): they are points, step up 0.45 m, and
 * anything higher that begins below their heads is a wall.
 */
final class HeightCharacters implements CharacterBackend {

    /** What it needs; any component would do. */
    public static final class Feet {
    }

    /** Every surface above or below a point, in any order. */
    interface Floors {
        void at(float x, float z, FloatArray out);
    }

    private static final float STEP = 0.45f;
    private static final float HEAD = 1.7f;

    private final World world;
    private final Floors floors;
    private final FloatArray found = new FloatArray();

    HeightCharacters(World world, Floors floors) {
        this.world = world;
        this.floors = floors;
    }

    /** The highest surface to stand on, NaN where a wall is, -100 over nothing. */
    private float ground(float x, float z, float feet) {
        found.clear();
        floors.at(x, z, found);
        float best = -100f;
        for (int i = 0; i < found.size; i++) {
            float h = found.get(i);
            if (h > feet + STEP && h < feet + HEAD) {
                return Float.NaN;
            }
            if (h <= feet + STEP && h > best) {
                best = h;
            }
        }
        return best;
    }

    @Override
    public Class<?> marker() {
        return Feet.class;
    }

    @Override
    public boolean move(int entity, Vector3 velocity, boolean stick, float delta, CharacterMove out) {
        Vector3 p = world.get(entity, Transform.class).position;
        float x = p.x;
        float y = p.y;
        float z = p.z;
        out.wall = World.NONE;
        out.wallNormal.setZero();
        if (Float.isNaN(ground(x + velocity.x * delta, z, y))) {
            out.wall = 99;
            out.wallNormal.set(-Math.signum(velocity.x), 0f, 0f);
        } else {
            p.x += velocity.x * delta;
        }
        if (Float.isNaN(ground(p.x, z + velocity.z * delta, y))) {
            out.wall = 99;
            out.wallNormal.set(0f, 0f, -Math.signum(velocity.z));
        } else {
            p.z += velocity.z * delta;
        }
        p.y += velocity.y * delta;
        float h = ground(p.x, p.z, Math.max(y, p.y));
        out.grounded = p.y <= h + (stick ? STEP : 0f) && velocity.y <= 0.01f;
        if (out.grounded) {
            p.y = h;
        }
        out.ground = out.grounded ? 7 : World.NONE;
        out.groundVelocity.setZero();
        out.turned = 0f;
        out.moved.set(p.x - x, p.y - y, p.z - z);
        return true;
    }

    @Override
    public float radius(int entity) {
        return 0.35f;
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
    public boolean hold(int body, Vector3 point, Vector3 local) {
        return false;
    }

    @Override
    public boolean follow(int body, Vector3 local, float delta, Vector3 out) {
        return false;
    }

    @Override
    public boolean fits(int entity, Vector3 feet) {
        return true;
    }

    @Override
    public boolean cast(int entity, Vector3 from, Vector3 to, float radius, int mask, CharacterHit out) {
        return false;
    }
}
