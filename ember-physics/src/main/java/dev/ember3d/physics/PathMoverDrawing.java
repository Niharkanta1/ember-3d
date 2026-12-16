package dev.ember3d.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Draws the way of a {@link PathMover} with its stops, and the axis of one that turns (F3-063). */
final class PathMoverDrawing implements ComponentDrawing<PathMover> {

    static final Color COLOR = new Color(0.3f, 0.9f, 0.9f, 1f);
    private static final float CROSS = 0.15f;

    private final Array<Movers.Stop> stops = new Array<>();
    private final Vector3 axis = new Vector3();

    @Override
    public String draw(World world, int entity, PathMover mover, Assets assets, DebugOverlay debug) {
        Array<Movers.Stop> way = stops;
        if (mover.route != null) {
            if (mover.route.problem != null) {
                return mover.route.problem;
            }
            way = mover.route.stops;
        } else {
            if (world.get(entity, Transform.class) == null) {
                return "PathMover needs a Transform";
            }
            stops.clear();
            Movers.Stop start = new Movers.Stop();
            Movers.start(world, entity, start);
            stops.add(start);
            String problem = Movers.read(world, world.family(PathPoint.class, Transform.class), null, entity, mover,
                    stops);
            if (problem != null) {
                return problem;
            }
        }
        for (int i = 0; i < way.size; i++) {
            Vector3 at = way.get(i).position;
            debug.cross(at.x, at.y, at.z, CROSS, COLOR);
            if (i > 0) {
                line(debug, way.get(i - 1).position, at);
            }
        }
        if (mover.mode == PathMover.Mode.LOOP && way.size > 2) {
            line(debug, way.peek().position, way.first().position);
        }
        if (!mover.spin.isZero()) {
            Movers.Stop start = way.first();
            start.rotation.transform(axis.set(mover.spin)).nor();
            Vector3 p = start.position;
            debug.line(p.x - axis.x, p.y - axis.y, p.z - axis.z, p.x + axis.x, p.y + axis.y, p.z + axis.z, COLOR);
        }
        return null;
    }

    private static void line(DebugOverlay debug, Vector3 a, Vector3 b) {
        debug.line(a.x, a.y, a.z, b.x, b.y, b.z, COLOR);
    }
}
