package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * What the sides of a greybox shape are dragged by (F3-170): a dot on each, and dots for the openings of a wall. The
 * opposite side stays where it is. Works on the map's JSON; knows nothing of ImGui or the world.
 */
final class ShapeSides {

    /** The name that the dots say instead of a component: their value is an object as {@link #apply} takes it. */
    static final String SHAPE = "shape";
    private static final float LEAST = 0.05f;

    /** How far a side can go before it meets something, in metres from the side; huge when nothing is there. */
    interface Room {
        float ahead(Vector3 at, Vector3 way);
    }

    private ShapeSides() {
    }

    /**
     * The dots of one object.
     *
     * @param place the object's matrix in the world
     * @param room null when sides do not stop at other things
     */
    static List<ShapeHandles.Dot> of(MapDocument.Item item, Matrix4 place, Room room) {
        List<ShapeHandles.Dot> out = new ArrayList<>();
        JsonValue shape = MapDocument.value(item.json(), MapDocument.SHAPE);
        if (shape == null || !shape.isObject()) {
            return out;
        }
        String kind = item.text(MapDocument.SHAPE);
        if (kind.equals("mesh")) {
            return out;
        }
        float[] size = size(shape);
        for (int side = 0; side < 6; side++) {
            int axis = side / 2;
            int way = side % 2 == 0 ? 1 : -1;
            if (kind.equals("prism") && axis != 1) {
                continue;
            }
            Vector3 from = new Vector3(0f, size[1] / 2f, 0f);
            Vector3 to = new Vector3(from);
            set(to, axis, axis == 1 ? way > 0 ? size[1] : 0f : way * size[axis] / 2f);
            set(from, axis, axis == 1 ? way > 0 ? 0f : size[1] : -way * size[axis] / 2f);
            dot(out, place, from, to, limited(place, from, to, room, length -> sided(item, axis, way, length)));
        }
        if (kind.equals("wall")) {
            openings(out, item, shape, place, size);
        }
        return out;
    }

    /** Five dots each: the middle moves it along the wall, the others move its sides. */
    private static void openings(List<ShapeHandles.Dot> out, MapDocument.Item item, JsonValue shape, Matrix4 place,
            float[] size) {
        JsonValue all = MapDocument.value(shape, "openings");
        int index = 0;
        for (JsonValue o = all == null ? null : all.child; o != null; o = o.next, index++) {
            int at = index;
            float x = o.get("at").getFloat(0);
            float y = o.get("at").getFloat(1);
            float w = o.get("size").getFloat(0);
            float h = o.get("size").getFloat(1);
            float front = size[2] / 2f;
            Vector3 left = new Vector3(-size[0] / 2f, y + h / 2f, front);
            dot(out, place, left, new Vector3(x, y + h / 2f, front), d -> opened(item, at,
                    clamp(d - size[0] / 2f, -size[0] / 2f + w / 2f, size[0] / 2f - w / 2f), y, w, h));
            for (int way : new int[] {-1, 1}) {
                Vector3 other = new Vector3(x - way * w / 2f, y + h / 2f, front);
                dot(out, place, other, new Vector3(x + way * w / 2f, y + h / 2f, front), d -> {
                    float now = clamp(d, LEAST, size[0] / 2f - way * other.x);
                    return opened(item, at, other.x + way * now / 2f, y, now, h);
                });
            }
            dot(out, place, new Vector3(x, y, front), new Vector3(x, y + h, front),
                    d -> opened(item, at, x, y, w, clamp(d, LEAST, size[1] - y)));
            if (y > 0f) {   // a window; a door stands on the ground
                float top = y + h;
                dot(out, place, new Vector3(x, top, front), new Vector3(x, y, front), d -> {
                    float now = clamp(d, LEAST, top);
                    return opened(item, at, x, top - now, w, now);
                });
            }
        }
    }

    private static float clamp(float v, float least, float most) {
        return Math.max(least, Math.min(most, v));
    }

    private static void set(Vector3 v, int axis, float value) {
        if (axis == 0) {
            v.x = value;
        } else if (axis == 1) {
            v.y = value;
        } else {
            v.z = value;
        }
    }

    /** @param value of the distance in the object's own measure */
    private static void dot(List<ShapeHandles.Dot> out, Matrix4 place, Vector3 from, Vector3 to,
            Function<Float, JsonValue> value) {
        float own = from.dst(to);
        Vector3 start = new Vector3(from).mul(place);
        Vector3 along = new Vector3(to).mul(place).sub(start);
        float length = along.len();
        if (own < 1e-4f || length < 1e-4f) {
            return;
        }
        float times = own / length;
        out.add(new ShapeHandles.Dot(SHAPE, String.valueOf(out.size()), start, along.scl(1f / length), length,
                d -> value.apply(d * times)));
    }

    /** Not farther than up to what is in the way; that is looked for once, when the side is first moved. */
    private static Function<Float, JsonValue> limited(Matrix4 place, Vector3 from, Vector3 to, Room room,
            Function<Float, JsonValue> value) {
        if (room == null) {
            return value;
        }
        float[] most = {0f};
        return length -> {
            if (most[0] == 0f) {
                Vector3 at = new Vector3(to).mul(place);
                Vector3 way = new Vector3(at).sub(new Vector3(from).mul(place));
                float world = way.len();
                float own = from.dst(to);
                most[0] = own + room.ahead(at, way.scl(1f / world)) * own / world;
            }
            return value.apply(Math.min(length, most[0]));
        };
    }

    // ---- The changes ----

    /** Width, height and depth of a shape that is no mesh; of a prism only the height. */
    static float[] size(JsonValue shape) {
        JsonValue size = MapDocument.value(shape, "size");
        if (size != null) {
            return size.asFloatArray();
        }
        float across = shape.getFloat("radius", 0f) * 2f;
        return new float[] {across, shape.getFloat("height", 0f), across};
    }

    /** The object with one side moved so that it is so long along an axis. @param way 1 or -1, which of the two */
    private static JsonValue sided(MapDocument.Item item, int axis, int way, float length) {
        float now = MapDocument.rounded(Math.max(LEAST, length));
        return whole(resized(item, axis, way, now));
    }

    /** The same object with another measure, its other side in place; its openings stay where they were, too. */
    static MapDocument.Item resized(MapDocument.Item item, int axis, int way, float now) {
        JsonValue shape = PrefabDocument.copy(MapDocument.value(item.json(), MapDocument.SHAPE));
        float[] size = size(shape);
        float longer = now - size[axis];
        if (item.text(MapDocument.SHAPE).equals("cylinder") && axis != 1) {
            shape.get("radius").set((double) MapDocument.rounded(now / 2f), null);
        } else if (MapDocument.value(shape, "size") == null) {
            shape.get("height").set((double) now, null);
        } else {
            shape.get("size").get(axis).set((double) now, null);
        }
        float shift = axis == 1 ? way > 0 ? 0f : -longer : way * longer / 2f;
        JsonValue openings = MapDocument.value(shape, "openings");
        for (JsonValue o = openings == null || axis == 2 ? null : openings.child; o != null; o = o.next) {
            JsonValue at = o.get("at").get(axis);
            at.set((double) MapDocument.rounded(at.asFloat() - shift), null);
        }
        Vector3 moved = new Vector3();
        set(moved, axis, shift);
        return moved(item.with(MapDocument.SHAPE, shape), moved);
    }

    /** The object at another place, seen in its own directions and measures. */
    private static MapDocument.Item moved(MapDocument.Item item, Vector3 by) {
        float[] at = item.numbers("position");
        float[] turn = item.numbers("rotation");
        float[] scale = item.numbers("scale");
        by.scl(scale[0], scale[1], scale[2]);
        new Quaternion().setEulerAngles(turn[0], turn[1], turn[2]).transform(by);
        return item.withNumbers("position", at[0] + by.x, at[1] + by.y, at[2] + by.z);
    }

    private static JsonValue whole(MapDocument.Item item) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild(MapDocument.SHAPE, PrefabDocument.copy(MapDocument.value(item.json(), MapDocument.SHAPE)));
        JsonValue at = MapDocument.value(item.json(), "position");
        if (at != null) {
            out.addChild("position", PrefabDocument.copy(at));
        }
        return out;
    }

    private static JsonValue opened(MapDocument.Item item, int index, float x, float y, float w, float h) {
        JsonValue shape = PrefabDocument.copy(MapDocument.value(item.json(), MapDocument.SHAPE));
        JsonValue o = shape.get("openings").get(index);
        o.get("at").get(0).set((double) MapDocument.rounded(x), null);
        o.get("at").get(1).set((double) MapDocument.rounded(y), null);
        o.get("size").get(0).set((double) MapDocument.rounded(w), null);
        o.get("size").get(1).set((double) MapDocument.rounded(h), null);
        return whole(item.with(MapDocument.SHAPE, shape));
    }

    /** An object with what a dot's value says. */
    static MapDocument.Item apply(MapDocument.Item item, JsonValue value) {
        return item.with(MapDocument.SHAPE, MapDocument.value(value, MapDocument.SHAPE))
                .with("position", MapDocument.value(value, "position"));
    }

    // ---- Openings ----

    /** Whether an opening can be made in it: a wall, or a box, which becomes one. */
    static boolean isWall(MapDocument.Item item) {
        String kind = item.text(MapDocument.SHAPE);
        return kind.equals("wall") || kind.equals("box");
    }

    /**
     * A wall with one more opening. Whether it is allowed there is for {@link dev.ember3d.shapes.LevelShape#read}.
     *
     * @param prefab what stands in it, or empty
     */
    static JsonValue opened(JsonValue wall, float x, float y, float w, float h, String prefab) {
        JsonValue out = PrefabDocument.copy(wall);
        out.get("kind").set("wall");
        JsonValue all = MapDocument.value(out, "openings");
        if (all == null) {
            all = new JsonValue(JsonValue.ValueType.array);
            out.addChild("openings", all);
        }
        JsonValue one = new JsonValue(JsonValue.ValueType.object);
        one.addChild("at", pair(x, y));
        one.addChild("size", pair(w, h));
        if (!prefab.isEmpty()) {
            one.addChild("prefab", new JsonValue(prefab));
        }
        all.addChild(one);
        return out;
    }

    /** A wall without one of its openings. */
    static JsonValue closed(JsonValue wall, int index) {
        JsonValue out = PrefabDocument.copy(wall);
        JsonValue all = out.get("openings");
        all.remove(index);
        if (all.size == 0) {
            out.remove("openings");
        }
        return out;
    }

    private static JsonValue pair(float a, float b) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        out.addChild(new JsonValue((double) MapDocument.rounded(a)));
        out.addChild(new JsonValue((double) MapDocument.rounded(b)));
        return out;
    }
}
