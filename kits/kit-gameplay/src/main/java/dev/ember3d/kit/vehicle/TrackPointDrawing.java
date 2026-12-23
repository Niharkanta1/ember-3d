package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Draws a cross at each {@link TrackPoint}, and the first one of a track its edges and middle (F3-139). */
final class TrackPointDrawing implements ComponentDrawing<TrackPoint> {

    private static final Color EDGE = new Color(1f, 0.75f, 0.2f, 1f);
    private static final Color MIDDLE = new Color(1f, 1f, 1f, 0.5f);
    private static final Color LINE = new Color(0.3f, 1f, 0.4f, 1f);
    private static final float EVERY = 3f;

    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private int first;
    private long seen;
    private long drawn;
    private Track track;
    private String problem;

    @Override
    public String draw(World world, int entity, TrackPoint point, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "TrackPoint needs a Transform";
        }
        if (point.track == null) {
            return "TrackPoint.track is not set";
        }
        world.transforms().getWorldPosition(entity, a);
        debug.cross(a.x, a.y + 0.1f, a.z, 0.8f, EDGE);
        look(world, point.track);
        if (seen != drawn) {   // read it again only when a point has changed
            drawn = seen;
            problem = Track.problem(world, point.track);
            track = problem == null ? Track.read(world, point.track) : null;
        }
        if (entity == first && track != null) {
            outline(debug);
        }
        return problem;
    }

    /** Which point is the first, and a number for how all of them lie. */
    private void look(World world, String name) {
        first = World.NONE;
        seen = name.hashCode();
        int least = Integer.MAX_VALUE;
        IntArray entities = world.family(TrackPoint.class, Transform.class).entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            TrackPoint p = world.get(e, TrackPoint.class);
            if (!name.equals(p.track)) {
                continue;
            }
            world.transforms().getWorldPosition(e, b);
            seen += (long) b.hashCode() * 31 + p.order * 7919L * (b.hashCode() | 1) + Float.hashCode(p.halfWidth);
            if (p.order < least) {
                least = p.order;
                first = e;
            }
        }
    }

    private void outline(DebugOverlay debug) {
        int parts = Math.max(8, Math.round(track.length() / EVERY));
        for (int i = 0; i < parts; i++) {
            float from = track.length() * i / parts;
            float to = track.length() * (i + 1) / parts;
            for (int side = -1; side <= 1; side++) {
                track.at(from, side * track.halfWidth(from), a);
                track.at(to, side * track.halfWidth(to), b);
                debug.line(a.x, a.y + 0.1f, a.z, b.x, b.y + 0.1f, b.z, side == 0 ? MIDDLE : EDGE);
            }
        }
        track.at(0f, -track.halfWidth(0f), a);
        track.at(0f, track.halfWidth(0f), b);
        debug.line(a.x, a.y + 0.15f, a.z, b.x, b.y + 0.15f, b.z, LINE);
        track.at(4f, 0f, a);   // the way it goes
        debug.line(a.x, a.y + 0.15f, a.z, b.x, b.y + 0.15f, b.z, LINE);
        track.at(0f, -track.halfWidth(0f), b);
        debug.line(a.x, a.y + 0.15f, a.z, b.x, b.y + 0.15f, b.z, LINE);
    }
}
