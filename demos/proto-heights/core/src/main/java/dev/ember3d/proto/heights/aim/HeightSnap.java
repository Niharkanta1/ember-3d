package dev.ember3d.proto.heights.aim;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.proto.heights.component.Target;
import java.util.Objects;

/**
 * Finds the standing target on any height that a way of aiming points at: the one closest to the way within a cone
 * and a range, of which a ray from the gun can see a part (chest, head, hips or knees). Used to snap a stick and to aim
 * up and down at targets in sight. Written so it could move into {@code kit-physics} unchanged (F3-075).
 */
public final class HeightSnap {

    /** Where the shot goes on a target, above its feet, in metres. */
    public static final float CHEST = 1.2f;
    /** The parts of a target tried in turn when its chest is hidden: chest, head, hips, knees. */
    private static final float[] PARTS = {CHEST, 1.5f, 0.85f, 0.4f};

    /** Half the cone, degrees. */
    public float cone = 30f;
    /** Metres along the ground. */
    public float range = 12f;

    private final World world;
    private final Physics physics;
    private final Family targets;
    private final CastHit hit = new CastHit();
    private final Vector3 chest = new Vector3();
    private final Vector3 way = new Vector3();
    private final Vector3 seen = new Vector3();

    public HeightSnap(World world, Physics physics) {
        this.world = Objects.requireNonNull(world, "world");
        this.physics = Objects.requireNonNull(physics, "physics");
        this.targets = world.family(Transform.class, Target.class);
    }

    /**
     * The target to snap to from {@code from} for a stick pointing along ({@code aimX}, {@code aimZ}) on the ground,
     * with the part of it that is seen in {@code pointOut}; {@link World#NONE} when none is in the cone, in range and
     * in sight.
     */
    public int find(Vector3 from, float aimX, float aimZ, int ignore, Vector3 pointOut) {
        return find(from, aimX, aimZ, cone, range, ignore, pointOut);
    }

    /**
     * As {@link #find(Vector3, float, float, int, Vector3)} with a cone (half, degrees) and a range (metres along the
     * ground) of its own; the part of the target that is seen goes into {@code pointOut}.
     */
    public int find(Vector3 from, float aimX, float aimZ, float coneDegrees, float reach, int ignore, Vector3 pointOut) {
        float aimLength = (float) Math.sqrt(aimX * aimX + aimZ * aimZ);
        if (aimLength < 1e-4f) {
            return World.NONE;
        }
        float minCos = MathUtils.cosDeg(coneDegrees);
        float bestCos = minCos;
        int best = World.NONE;
        IntArray all = targets.entities();
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            if (!world.get(entity, Target.class).standing()) {
                continue;
            }
            Vector3 feet = world.get(entity, Transform.class).position;
            float dx = feet.x - from.x;
            float dz = feet.z - from.z;
            float flat = (float) Math.sqrt(dx * dx + dz * dz);
            if (flat > reach || flat < 1e-3f) {
                continue;
            }
            float cos = (dx * aimX + dz * aimZ) / (flat * aimLength);
            if (cos < bestCos || !visiblePoint(from, entity, ignore, seen)) {
                continue;
            }
            bestCos = cos;
            best = entity;
            pointOut.set(seen);
        }
        return best;
    }

    /**
     * Puts into {@code out} the first part of {@code target} (chest, head, hips, knees) that a ray from {@code from}
     * meets before anything else; false when none is in sight.
     */
    public boolean visiblePoint(Vector3 from, int target, int ignore, Vector3 out) {
        Vector3 feet = world.get(target, Transform.class).position;
        for (float part : PARTS) {
            chest.set(feet).add(0f, part, 0f);
            way.set(chest).sub(from);
            float length = way.len();
            way.scl(1f / length);
            if (!physics.raycast(from, way, length, ~0, ignore, hit) || hit.entity == target) {
                out.set(chest);
                return true;
            }
        }
        return false;
    }
}
