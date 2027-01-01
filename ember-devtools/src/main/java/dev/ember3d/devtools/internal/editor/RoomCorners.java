package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Keeps the corners of a room together when one of its walls is moved (F3-170): boxes and walls beside it, below the
 * same parent, whose side lies in the wall get longer or shorter with it. That is the walls that meet it, the floor and
 * the ceiling.
 */
final class RoomCorners {

    private static final float NEAR = 0.02f;   // metres

    private RoomCorners() {
    }

    /** @param moved what was moved; only a single one that stands square to its neighbours takes them with it */
    static MapDocument.State follow(MapDocument.State before, MapDocument.State after, Collection<Integer> moved) {
        if (moved.size() != 1) {
            return after;
        }
        MapTree old = new MapTree(before);
        MapDocument.Item was = old.item(moved.iterator().next());
        MapDocument.Item now = was == null ? null : new MapTree(after).item(was.number());
        if (now == null || was.parent().isEmpty() || !was.text(MapDocument.SHAPE).equals("wall")) {
            return after;
        }
        Matrix4 pose = pose(was);
        float[] size = ShapeSides.size(MapDocument.value(was.json(), MapDocument.SHAPE));
        Vector3 out = new Vector3(0f, 0f, 1f).rot(pose).nor();   // the way it is thin
        Vector3 along = new Vector3(1f, 0f, 0f).rot(pose).nor();
        Vector3 at = pose.getTranslation(new Vector3());
        float by = new Vector3(pose(now).getTranslation(new Vector3())).sub(at).dot(out);
        if (Math.abs(by) < 1e-4f) {
            return after;
        }
        float half = size[2] * pose.getScaleZ() / 2f + NEAR;
        float reach = size[0] * pose.getScaleX() / 2f + NEAR;
        List<MapDocument.Item> changed = new ArrayList<>();
        for (MapDocument.Item each : after.items()) {
            if (each.number() == was.number() || !each.parent().equals(was.parent()) || !ShapeSides.isWall(each)) {
                continue;
            }
            Matrix4 its = pose(each);
            float[] sizes = ShapeSides.size(MapDocument.value(each.json(), MapDocument.SHAPE));
            for (int axis = 0; axis < 3; axis += 2) {
                Vector3 way = (axis == 0 ? new Vector3(1f, 0f, 0f) : new Vector3(0f, 0f, 1f)).rot(its);
                float scale = way.len();
                way.nor();
                float facing = way.dot(out);
                if (Math.abs(facing) < 0.999f || scale == 0f) {
                    continue;
                }
                for (int side : new int[] {1, -1}) {
                    Vector3 end = its.getTranslation(new Vector3()).mulAdd(way, side * sizes[axis] * scale / 2f)
                            .sub(at);
                    float across = Math.abs(end.dot(along));
                    float width = sizes[axis == 0 ? 2 : 0] * (axis == 0 ? its.getScaleZ() : its.getScaleX()) / 2f;
                    float longer = side * Math.signum(facing) * by / scale;
                    if (Math.abs(end.dot(out)) <= half && across - width <= reach
                            && sizes[axis] + longer > 0.05f && thin(each, axis, sizes)) {
                        changed.add(ShapeSides.resized(each, axis, side, MapDocument.rounded(sizes[axis] + longer)));
                        break;
                    }
                }
            }
        }
        return changed.isEmpty() ? after : after.withAll(changed);
    }

    /** A wall is not made thicker: only its length follows. */
    private static boolean thin(MapDocument.Item item, int axis, float[] size) {
        return axis == 0 || !item.text(MapDocument.SHAPE).equals("wall") || size[2] >= size[0];
    }

    /** Seen from the parent, which both have. */
    private static Matrix4 pose(MapDocument.Item item) {
        Transform t = item.pose(new Transform());
        return new Matrix4(t.position, t.rotation, t.scale);
    }
}
