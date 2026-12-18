package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Makes the collision of a built area of generated ground (F3-078); {@code kit-physics}'s {@code PhysicsGround}
 * fulfils it with height fields (ARCHITECTURE.md rule 8). The collision is made in {@link #pieces} steps, one a frame,
 * so that no frame makes all of a large area's bodies. The streamer destroys the entities with the area.
 */
@PublicApi
public interface GroundCollision {

    /** No collision, for tools and tests that only look at the ground. */
    GroundCollision NONE = (world, ground, piece, out) -> { };

    /** How many steps the area's collision takes, at least 1 (1 by default). */
    default int pieces(AreaGround ground) {
        return 1;
    }

    /** Makes piece {@code piece} (0 to {@code pieces(ground) - 1}) of the area's collision; entities go to {@code out}. */
    void create(World world, AreaGround ground, int piece, IntArray out);
}
