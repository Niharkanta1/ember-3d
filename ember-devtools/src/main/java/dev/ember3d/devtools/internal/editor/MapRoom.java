package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModules;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A map as a room for the world generator (F3-059): its settings, which are the properties of one object or of the
 * base's room node, and its door sockets, which belong on outer cell edges. No ImGui and no GL.
 *
 * @param number the map's room object, or -1 when the base's room node counts
 * @param tags as written, comma-separated
 */
record MapRoom(int number, String role, int width, int depth, float weight, String tags) {

    static final MapRoom NEW = new MapRoom(-1, "normal", 1, 1, 1f, "");

    /** The map's room, or the base's, or null when the map is no room. */
    static MapRoom of(MapDocument.State state, JsonValue base) {
        for (MapDocument.Item item : state.items()) {
            JsonValue properties = MapDocument.value(item.json(), "properties");
            if (properties != null && MapDocument.value(properties, "room") != null) {
                return read(item.number(), properties);
            }
        }
        return base == null ? null : read(-1, base);
    }

    /** The properties of the base's room node among its entities' nodes, or null. */
    static JsonValue ofBase(List<LevelNode> nodes) {
        for (LevelNode node : nodes) {
            if (node.properties.contains("\"room\"")) {
                JsonValue properties = new JsonReader().parse(node.properties);
                if (properties.isObject() && MapDocument.value(properties, "room") != null) {
                    return properties;
                }
            }
        }
        return null;
    }

    private static MapRoom read(int number, JsonValue p) {
        JsonValue weight = MapDocument.value(p, "weight");
        return new MapRoom(number, text(p, "room"), whole(p, "width"), whole(p, "depth"),
                weight != null && weight.isNumber() ? weight.asFloat() : 1f, text(p, "tags"));
    }

    private static String text(JsonValue properties, String key) {
        JsonValue v = MapDocument.value(properties, key);
        return v != null && v.isString() ? v.asString() : "";
    }

    private static int whole(JsonValue properties, String key) {
        JsonValue v = MapDocument.value(properties, key);
        return v != null && v.isNumber() && v.asDouble() == Math.rint(v.asDouble()) ? v.asInt() : 0;
    }

    /** Whether the size is one a room can have, so that its edges are known. */
    boolean hasSize() {
        return width >= 1 && width <= RoomModules.MAX_CELLS && depth >= 1 && depth <= RoomModules.MAX_CELLS;
    }

    /** The given object's properties with these settings; what is at its default is left out, others are kept. */
    JsonValue properties(JsonValue others) {
        JsonValue out = others != null && others.isObject() ? others : new JsonValue(JsonValue.ValueType.object);
        out = PrefabPanel.with(out, "room", new JsonValue(role));
        out = PrefabPanel.with(out, "width", new JsonValue((long) width));
        out = PrefabPanel.with(out, "depth", new JsonValue((long) depth));
        out = PrefabPanel.with(out, "weight",
                weight == 1f ? null : new JsonValue((double) MapDocument.rounded(weight)));
        return PrefabPanel.with(out, "tags", tags.isBlank() ? null : new JsonValue(tags));
    }

    static JsonValue socket(String tag, float width) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("socket", new JsonValue(tag));
        if (width > 0f) {
            out.addChild("width", new JsonValue((double) MapDocument.rounded(width)));
        }
        return out;
    }

    static boolean isSocket(MapDocument.Item item) {
        JsonValue properties = MapDocument.value(item.json(), "properties");
        return properties != null && MapDocument.value(properties, "socket") != null;
    }

    /** The object on the middle of the nearest outer edge, pointing out of the room. */
    MapDocument.Item onEdge(MapDocument.Item item, float cell) {
        float[] at = item.numbers("position");
        int[] edge = new int[3];
        RoomGrid.nearestEdge(at[0], at[2], width, depth, cell, edge);
        return on(item, edge, cell);
    }

    /** A socket of the room when it had another size, on the same side and, as far as there are cells, in its row. */
    private MapDocument.Item resized(MapDocument.Item item, MapRoom old, float cell) {
        float[] at = item.numbers("position");
        int[] edge = new int[3];
        RoomGrid.nearestEdge(at[0], at[2], old.width, old.depth, cell, edge);
        edge[0] = edge[2] == RoomGrid.PLUS_X ? width - 1 : Math.min(edge[0], width - 1);
        edge[1] = edge[2] == RoomGrid.PLUS_Z ? depth - 1 : Math.min(edge[1], depth - 1);
        return on(item, edge, cell);
    }

    private static MapDocument.Item on(MapDocument.Item item, int[] edge, float cell) {
        float[] at = item.numbers("position");
        float yaw = edge[2] == RoomGrid.MINUS_X ? -90f : edge[2] * 90f;
        return item.withNumbers("position", edge[0] * cell + RoomGrid.stepX(edge[2]) * cell / 2f, at[1],
                edge[1] * cell + RoomGrid.stepZ(edge[2]) * cell / 2f).withNumbers("rotation", yaw, 0f, 0f);
    }

    /**
     * The state after a change, with the sockets on edges that the change concerns: those it made or changed, or all
     * when it changed the room's size, where they keep their side. Others stay as they are in the file.
     *
     * @param base the base's room settings, or null
     * @param cell the cell size in metres; 0 when the game has no rooms
     */
    static MapDocument.State snapped(MapDocument.State before, MapDocument.State after, JsonValue base, float cell) {
        MapRoom room = of(after, base);
        if (room == null || !room.hasSize() || cell <= 0f) {
            return after;
        }
        MapRoom old = of(before, base);
        boolean resized = old != null && old.hasSize() && (old.width != room.width || old.depth != room.depth);
        boolean all = old == null || !old.hasSize();
        List<MapDocument.Item> sockets = after.items().stream().filter(MapRoom::isSocket).toList();
        if (sockets.isEmpty()) {
            return after;
        }
        MapTree now = new MapTree(after);
        MapTree then = new MapTree(before);
        List<MapDocument.Item> put = new ArrayList<>();
        for (MapDocument.Item item : sockets) {
            MapDocument.Item was = then.item(item.number());
            boolean moved = all || was == null || was.json() != item.json()
                    || !Arrays.equals(then.matrix(was).val, now.matrix(item).val);   // with its group
            if (moved || resized) {
                MapDocument.Item placed = moved ? room.onEdge(now.alone(item), cell)
                        : room.resized(now.alone(item), old, cell);
                put.add(now.parent(item.number()) == null ? placed.with("parent", value(item, "parent"))
                        : inGroup(now, item, placed));
            }
        }
        return put.isEmpty() ? after : after.withAll(put);
    }

    private static JsonValue value(MapDocument.Item item, String key) {
        return MapDocument.value(item.json(), key);
    }

    /** A socket below a parent (F3-104), at the place found for it in the map. */
    private static MapDocument.Item inGroup(MapTree tree, MapDocument.Item item, MapDocument.Item placed) {
        Transform t = placed.pose(new Transform());
        return tree.at(item, t.position, t.rotation, t.scale);
    }
}
