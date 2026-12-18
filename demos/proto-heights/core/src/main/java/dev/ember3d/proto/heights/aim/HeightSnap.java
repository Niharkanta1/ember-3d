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
 * Snaps a stick's aim to a standing target on any height: the one closest to the stick's way within a cone and a
 * range, that a ray from the gun can see. Written so it could move into {@code kit-physics} unchanged (F3-075).
 */
public final class HeightSnap {

    /** Where the shot goes on a target, above its feet, in metres. */
    public static final float CHEST = 1.2f;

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

    public HeightSnap(World world, Physics physics) {
        this.world = Objects.requireNonNull(world, "world");
        this.physics = Objects.requireNonNull(physics, "physics");
        this.targets = world.family(Transform.class, Target.class);
    }

    /**
     * The target to snap to from {@code from} for a stick pointing along ({@code aimX}, {@code aimZ}) on the ground,
     * with its chest in {@code chestOut}; {@link World#NONE} when none is in the cone, in range and in sight.
     */
    public int find(Vector3 from, float aimX, float aimZ, int ignore, Vector3 chestOut) {
        float aimLength = (float) Math.sqrt(aimX * aimX + aimZ * aimZ);
        if (aimLength < 1e-4f) {
            return World.NONE;
        }
        float minCos = MathUtils.cosDeg(cone);
        float bestCos = minCos;
        int best = World.NONE;
        IntArray all = targets.entities();
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            if (!world.get(entity, Target.class).standing()) {
                continue;
            }
            chest.set(world.get(entity, Transform.class).position).add(0f, CHEST, 0f);
            float dx = chest.x - from.x;
            float dz = chest.z - from.z;
            float flat = (float) Math.sqrt(dx * dx + dz * dz);
            if (flat > range || flat < 1e-3f) {
                continue;
            }
            float cos = (dx * aimX + dz * aimZ) / (flat * aimLength);
            if (cos < bestCos || !inSight(from, entity, ignore)) {
                continue;
            }
            bestCos = cos;
            best = entity;
            chestOut.set(chest);
        }
        return best;
    }

    /** Whether the first thing a ray from {@code from} to the target's chest meets is the target. */
    private boolean inSight(Vector3 from, int target, int ignore) {
        way.set(chest).sub(from);
        float length = way.len();
        way.scl(1f / length);
        return !physics.raycast(from, way, length, ~0, ignore, hit) || hit.entity == target;
    }
}
