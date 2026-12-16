package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Draws the cross of a {@link PathPoint}, also when no mover uses it (F3-063). */
final class PathPointDrawing implements ComponentDrawing<PathPoint> {

    private static final float CROSS = 0.25f;
    private final Vector3 at = new Vector3();

    @Override
    public String draw(World world, int entity, PathPoint point, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "PathPoint needs a Transform";
        }
        if (point.path == null) {
            return "PathPoint.path is not set";
        }
        world.transforms().getWorldPosition(entity, at);
        debug.cross(at.x, at.y, at.z, CROSS, PathMoverDrawing.COLOR);
        return null;
    }
}
