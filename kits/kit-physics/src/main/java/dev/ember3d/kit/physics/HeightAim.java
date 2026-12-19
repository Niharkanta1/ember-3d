package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import java.util.Objects;

/**
 * Aims up and down for a game seen from above (F3-084, judged in the prototype of F3-075): at what is under the
 * pointer, or where the stick goes, and in every {@link AimMode} at a target the gun can see near that way. Targets are
 * entities with a {@link Team} other than the shooter's that are not dead.
 *
 * <pre>{@code
 * gun.set(feet).add(0f, 1.2f, 0f);
 * int target = aim.aim(player, gun, input.pointerRay(ray), 0f, 0f, AimMode.UNDER_POINTER_AND_SNAP, point);
 * if (firing) {
 *     weapons.fireAt(player, gun, point);
 * }
 * }</pre>
 *
 * A target counts as seen when a ray from the gun meets one of its parts: give such weapons a {@code radius} of 0, as a
 * thicker shot catches on the edge the ray just passes.
 */
@PublicApi
public final class HeightAim {

    /** Half the angle around the way in which a target in sight is aimed at in every mode, degrees. */
    public float cone = 12f;
    /** How far away along the ground such a target may be, in metres. */
    public float range = 20f;
    /** The same for a stick in {@link AimMode#UNDER_POINTER_AND_SNAP}, which looks wider but not as far. */
    public float snapCone = 30f;
    public float snapRange = 12f;

    /** How far the pointer's ray looks, in metres. */
    private static final float REACH = 200f;
    /** Chest, head, hips and knees as parts of a character's height, in the order they are tried. */
    private static final float[] PARTS = {0.7f, 0.88f, 0.5f, 0.24f};
    /** The height of a target without a capsule, in metres. */
    private static final float HEIGHT = 1.7f;

    private final World world;
    private final Physics physics;
    private final Family targets;
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();
    private final Vector3 to = new Vector3();
    private final Vector3 seen = new Vector3();
    private final Vector3 flat = new Vector3();

    public HeightAim(World world, Physics physics) {
        this.world = Objects.requireNonNull(world, "world");
        this.physics = Objects.requireNonNull(physics, "physics");
        targets = world.family(Transform.class, Team.class);
    }

    /**
     * Writes where a shooter aims into {@code outPoint}, which is never at the gun. A stick that is pushed goes before
     * the pointer; with neither it aims where the shooter faces.
     *
     * @param gun where its shots start: over the shooter's feet, or a little ahead
     * @param pointer the camera's ray through the pointer ({@code input.pointerRay}), or null
     * @param stickX the stick's way in the world, of any length; 0, 0 when it is not pushed
     * @return the target it aims at, or {@link World#NONE}
     */
    public int aim(int shooter, Vector3 gun, Ray pointer, float stickX, float stickZ, AimMode mode,
            Vector3 outPoint) {
        int team = teamOf(shooter);
        if (stickX != 0f || stickZ != 0f) {
            flat.set(stickX, 0f, stickZ);
            if (mode == AimMode.UNDER_POINTER_AND_SNAP) {
                int target = find(shooter, team, gun, snapCone, snapRange, outPoint);
                if (target != World.NONE) {
                    return target;
                }
            }
            outPoint.set(flat).nor().scl(range).add(gun);
        } else if (pointer == null) {
            world.get(shooter, Transform.class).getForward(flat);
            flat.y = 0f;
            if (flat.isZero(1e-6f)) {
                flat.set(0f, 0f, 1f);
            }
            outPoint.set(flat).nor().scl(range).add(gun);
        } else {
            int target = underPointer(shooter, team, gun, pointer, mode, outPoint);
            if (target != World.NONE) {
                return target;
            }
            flat.set(outPoint.x - gun.x, 0f, outPoint.z - gun.z);
        }
        int target = find(shooter, team, gun, cone, range, seen);
        if (target != World.NONE) {
            outPoint.set(seen);
        }
        return target;
    }

    private int underPointer(int shooter, int team, Vector3 gun, Ray pointer, AimMode mode, Vector3 out) {
        boolean any = physics.raycast(pointer.origin, pointer.direction, REACH, ~0, shooter, hit);
        if (any && isTarget(hit.entity, shooter, team)) {
            int target = hit.entity;
            // The camera's ray meets a target at the top of its head, which a shot from below only grazes.
            if (!visiblePart(gun, target, shooter, out)) {
                part(target, PARTS[0], out);
            }
            return target;
        }
        if (any && mode != AimMode.LEVEL) {
            out.set(hit.point);
        } else {
            float down = pointer.direction.y;
            float along = down == 0f ? -1f : (gun.y - pointer.origin.y) / down;
            out.set(pointer.direction).scl(along > 0f ? Math.min(along, REACH) : REACH).add(pointer.origin);
            out.y = gun.y;
        }
        if (out.epsilonEquals(gun, 0.01f)) {
            out.y = gun.y - 1f;
        }
        return World.NONE;
    }

    /** The target nearest to the way {@link #flat} in a cone and a range of which the gun sees a part. */
    private int find(int shooter, int team, Vector3 gun, float coneDegrees, float reach, Vector3 out) {
        float length = flat.len();
        if (!(length > 1e-4f)) {
            return World.NONE;
        }
        float bestCos = MathUtils.cosDeg(coneDegrees);
        int best = World.NONE;
        IntArray all = targets.entities();
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            Vector3 feet = world.get(entity, Transform.class).position;
            float dx = feet.x - gun.x;
            float dz = feet.z - gun.z;
            float distance = (float) Math.sqrt(dx * dx + dz * dz);
            if (distance > reach || distance < 1e-3f) {
                continue;
            }
            float cos = (dx * flat.x + dz * flat.z) / (distance * length);
            if (cos < bestCos || !isTarget(entity, shooter, team) || !visiblePart(gun, entity, shooter, to)) {
                continue;
            }
            bestCos = cos;
            best = entity;
            out.set(to);
        }
        return best;
    }

    private boolean isTarget(int entity, int shooter, int team) {
        if (entity == shooter || !world.has(entity, Team.class) || teamOf(entity) == team) {
            return false;
        }
        Health health = world.get(entity, Health.class);
        return health == null || !health.dead;
    }

    /** Writes the first part of a target that a ray from the gun meets before anything else. */
    private boolean visiblePart(Vector3 gun, int target, int shooter, Vector3 out) {
        for (float share : PARTS) {
            part(target, share, out);
            way.set(out).sub(gun);
            if (!physics.raycast(gun, way, way.len(), ~0, shooter, hit) || hit.entity == target) {
                return true;
            }
        }
        return false;
    }

    private void part(int target, float share, Vector3 out) {
        float height = physics.hasCapsule(target) ? physics.capsuleHeight(target) : HEIGHT;
        out.set(world.get(target, Transform.class).position).add(0f, height * share, 0f);
    }

    private int teamOf(int entity) {
        Team team = world.get(entity, Team.class);
        return team == null ? 0 : team.id;
    }
}
