package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/**
 * A plain backend without physics: a plane at y = 0 that ends at x = 10 and may move along X, with walls at z = 5 and,
 * if asked for, at a lower z. Characters are points.
 */
final class FlatGround implements CharacterBackend {

    /** What it needs; any component would do. */
    public static final class Feet {
    }

    final World world;
    float carries;
    float rises;
    float turns;
    float lowWall = -Float.MAX_VALUE;
    /** Metres of water everywhere, and beyond this x it is too deep. */
    float water;
    float deepFrom = Float.MAX_VALUE;
    /** The layer of the walls. */
    int layer;

    FlatGround(World world) {
        this.world = world;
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
        p.mulAdd(velocity, delta);
        p.x += stick ? carries * delta : 0f;
        out.wall = World.NONE;
        out.wallNormal.setZero();
        if (p.z >= 5f || p.z <= lowWall) {
            out.wallNormal.set(0f, 0f, p.z >= 5f ? -1f : 1f);
            p.z = p.z >= 5f ? 5f : lowWall;
            out.wall = 99;
        }
        boolean over = p.x < 10f;
        out.grounded = over && p.y <= (stick ? 0.3f : 0f);
        if (out.grounded) {
            p.y = 0f;
        }
        out.ground = out.grounded ? 7 : World.NONE;
        out.groundVelocity.set(out.grounded ? carries : 0f, out.grounded ? rises : 0f, 0f);
        out.turned = stick ? turns : 0f;
        out.moved.set(p.x - x - (stick ? carries * delta : 0f), p.y - y, p.z - z);
        return true;
    }

    @Override
    public float waterDepth(int entity) {
        return water;
    }

    @Override
    public boolean tooDeep(int entity, Vector3 feet) {
        return feet.x > deepFrom;
    }

    @Override
    public float radius(int entity) {
        return 0.35f;
    }

    @Override
    public float height(int entity) {
        return 1.7f;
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
        boolean high = to.z > 5f;
        if ((mask & 1 << layer) == 0 || !high && to.z >= lowWall) {
            return false;
        }
        out.entity = 99;
        out.distance = Math.abs((high ? 5f : lowWall) - from.z);
        out.point.set(from.x, from.y, high ? 5f : lowWall);
        out.normal.set(0f, 0f, high ? -1f : 1f);
        return true;
    }
}
