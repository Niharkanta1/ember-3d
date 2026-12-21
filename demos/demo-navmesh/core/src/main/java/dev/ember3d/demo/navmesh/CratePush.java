package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collision;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/**
 * Lets the player push crates (F3-101): one that it walks into moves away from it along X or Z while nothing is behind.
 * The crates are {@code MeshObstacle}s, so the mesh opens and closes round them.
 */
final class CratePush {

    private static final float SPEED = 2.5f;
    /** Between the player's middle and the crate's; the mesh ends 0.9 m from that. */
    private static final float REACH = 1.45f;
    private static final float HALF = 0.5f;

    private final World world;
    private final Collision collision;
    private final LevelFloors floors;
    private final IntArray crates;
    private final IntArray met = new IntArray();

    CratePush(World world, Collision collision, LevelFloors floors, IntArray crates) {
        this.world = world;
        this.collision = collision;
        this.floors = floors;
        this.crates = crates;
    }

    /** Each frame, with the way the player wants to go. */
    void update(Vector3 player, float wishX, float wishZ, float delta) {
        boolean alongX = Math.abs(wishX) > Math.abs(wishZ);
        float x = alongX ? Math.signum(wishX) : 0f;
        float z = alongX ? 0f : Math.signum(wishZ);
        if (Math.max(Math.abs(wishX), Math.abs(wishZ)) < 0.3f) {
            return;
        }
        for (int i = 0; i < crates.size; i++) {
            Vector3 p = world.get(crates.get(i), Transform.class).position;
            float ahead = (p.x - player.x) * x + (p.z - player.z) * z;
            float aside = Math.abs((p.x - player.x) * z + (p.z - player.z) * x);
            if (ahead > 0f && ahead < REACH && aside < 0.7f && Math.abs(p.y - player.y) < 0.6f) {
                push(crates.get(i), x * SPEED * delta, z * SPEED * delta);
            }
        }
    }

    /** Moves a crate if there is room; false if not. */
    boolean push(int crate, float dx, float dz) {
        Vector3 p = world.get(crate, Transform.class).position;
        float aheadX = p.x + dx + Math.signum(dx) * HALF;
        float aheadZ = p.z + dz + Math.signum(dz) * HALF;
        if (Math.abs(floors.near(aheadX, aheadZ, p.y, 1f) - p.y) > 0.05f) {
            return false;   // a step, a ramp or an edge
        }
        collision.overlapCircle(p.x + dx, p.z + dz, HALF, p.y + 0.5f, 1, met);
        for (int i = 0; i < met.size; i++) {
            if (met.get(i) != crate) {
                return false;
            }
        }
        p.x += dx;
        p.z += dz;
        return true;
    }
}
