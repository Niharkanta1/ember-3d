package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.kit.procgen.DungeonBuilder;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.tiles.TileSide;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A dungeon as an ordinary map (F3-112): a tile map and objects, those of a room below a marker for it. The map has a
 * spawn point {@code player} in the first room.
 */
final class DungeonToMap {

    private final DungeonLayout layout;
    private final Assets assets;
    private final float cell;
    private final float storey;
    private final StringBuilder objects = new StringBuilder();
    private final StringBuilder tiles = new StringBuilder();
    private final Set<String> names = new HashSet<>();

    /** @param cell the tile set's, in metres; so is {@code storey} */
    DungeonToMap(DungeonLayout layout, Assets assets, float cell, float storey) {
        this.layout = layout;
        this.assets = assets;
        this.cell = cell;
        this.storey = storey;
    }

    /** What the tile map file says. */
    static TileState tiles(DungeonLayout layout) {
        TileState.Painter out = TileState.empty(layout.rules().tiles().set()).paint();
        DungeonBuilder.paint(layout, new DungeonBuilder.Painter() {
            @Override
            public void floor(int x, int z, int storey, String group) {
                out.set(new TileState.Place(TileState.CELLS, x, z, storey), group);
            }

            @Override
            public void wall(int x, int z, TileSide side, int storey, String group) {
                out.set(place(x, z, side, storey), group);
            }

            @Override
            public void piece(int x, int z, TileSide side, int storey, String piece, int turns) {
                out.fix(place(x, z, side, storey), new TileState.Fixed(piece, turns & 3));
            }
        });
        return out.done();
    }

    private static TileState.Place place(int x, int z, TileSide side, int storey) {
        if (side == null) {
            return new TileState.Place(TileState.CELLS, x, z, storey);
        }
        return side == TileSide.PLUS_Z || side == TileSide.MINUS_Z
                ? new TileState.Place(TileState.WALLS_X, x, side == TileSide.PLUS_Z ? z + 1 : z, storey)
                : new TileState.Place(TileState.WALLS_Z, side == TileSide.PLUS_X ? x + 1 : x, z, storey);
    }

    /** What the map file says. @param environment of the map, or null */
    JsonValue map(String tileMap, String environment) {
        tiles.append("{ \"name\": \"dungeon\", \"map\": ").append(PrefabFiles.quoted(tileMap)).append(" }");
        names.add("dungeon");
        for (DungeonLayout.Room room : layout.rooms()) {
            room(room);
        }
        return new JsonReader().parse("{ \"version\": 4, " + (environment == null ? "" : "\"environment\": "
                + PrefabFiles.quoted(environment) + ", ") + "\"objects\": [" + objects + "], \"tiles\": [" + tiles
                + "] }");
    }

    /** The marker of a room, which its things are below. */
    String group(DungeonLayout.Room room) {
        return "room-" + room.index() + "-" + slug(room.name() != null ? room.name() : room.role());
    }

    private static String slug(String text) {
        String out = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return out.isEmpty() ? "room" : out;
    }

    private String free(String name) {
        String out = name;
        for (int i = 2; !names.add(out); i++) {
            out = name + "-" + i;
        }
        return out;
    }

    private void room(DungeonLayout.Room room) {
        String group = free(group(room));
        Vector3 middle = floor(room.middleX(), room.middleZ(), room.storey());
        object(group, "\"position\": " + at(middle) + ", \"properties\": { \"role\": "
                + PrefabFiles.quoted(room.role()) + " }");
        if (room.index() == layout.start()) {
            child(group, middle, "start", "\"spawn\": \"player\"", new Vector3(middle).add(0f, 0.05f, 0f), 0);
        }
        DungeonRules rules = layout.rules();
        for (DungeonLayout.Door d : layout.doorsOf(room.index())) {
            String prefab = d.lock() == null ? rules.door() : rules.locked();
            if (prefab != null) {
                Vector3 at = floor(d.x(), d.z(), d.storey()).add(RoomGrid.stepX(d.side()) * cell / 2f, 0f,
                        RoomGrid.stepZ(d.side()) * cell / 2f);
                child(group, middle, "door", "\"prefab\": " + PrefabFiles.quoted(prefab) + (d.lock() == null ? ""
                        : ", \"properties\": { \"lock\": " + PrefabFiles.quoted(d.lock()) + " }"), at, d.side());
            }
        }
        for (DungeonLayout.Key k : layout.keys()) {
            if (k.room() == room.index()) {
                child(group, middle, "key", (rules.key() == null ? "" : "\"prefab\": "
                        + PrefabFiles.quoted(rules.key()) + ", ") + "\"properties\": { \"key\": "
                        + PrefabFiles.quoted(k.tag()) + " }", floor(k.x(), k.z(), room.storey()), 0);
            }
        }
        for (DungeonLayout.Content c : layout.contents()) {
            if (c.room() == room.index()) {
                String what = c.prefab() != null ? "\"prefab\": " + PrefabFiles.quoted(c.prefab())
                        : "\"properties\": { \"loot\": " + PrefabFiles.quoted(c.loot()) + " }";
                String name = c.prefab() != null ? c.prefab() : c.loot();
                child(group, middle, slug(name.substring(name.indexOf('.') + 1)), what,
                        floor(c.x(), c.z(), room.storey()), c.turns());
            }
        }
        if (room.module() != null) {
            module(group, middle, room);
        }
    }

    private Vector3 floor(int x, int z, int storey) {
        return new Vector3((x + 0.5f) * cell, storey * this.storey, (z + 0.5f) * cell);
    }

    private void child(String group, Vector3 middle, String name, String what, Vector3 at, int turns) {
        object(free(name), "\"parent\": " + PrefabFiles.quoted(group) + ", " + what + ", \"position\": "
                + at(new Vector3(at).sub(middle)) + ((turns & 3) == 0 ? "" : ", \"rotation\": [" + (turns & 3) * 90
                + ", 0, 0]"));
    }

    private void object(String name, String rest) {
        objects.append(objects.length() == 0 ? "" : ", ").append("{ \"name\": ").append(PrefabFiles.quoted(name))
                .append(", ").append(rest).append(" }");
    }

    private static String at(Vector3 p) {
        return "[" + number(p.x) + ", " + number(p.y) + ", " + number(p.z) + "]";
    }

    private static String number(float value) {
        return PrefabFiles.inline(new JsonValue((double) (Math.round(value * 1000f) / 1000f)));
    }

    // ---- Rooms made by hand ----

    /** A model stands as an object; a map's own objects and tiles are copied, without what makes it a room. */
    private void module(String group, Vector3 middle, DungeonLayout.Room room) {
        Matrix4 pose = RoomGrid.placement(room.moduleX(), room.moduleZ(), room.turns(), cell, new Matrix4());
        Vector3 origin = pose.getTranslation(new Vector3()).add(cell / 2f, room.storey() * storey, cell / 2f);
        String asset = room.module().asset();
        if (!"json".equals(assets.type(asset))) {
            child(group, middle, slug(asset.substring(asset.indexOf('.') + 1)), "\"model\": "
                    + PrefabFiles.quoted(asset) + ", \"collider\": \"mesh\"", origin, room.turns());
            return;
        }
        List<JsonValue> maps = new ArrayList<>();
        for (String id = asset; id != null; id = maps.get(maps.size() - 1).getString("base", null)) {
            if (!"json".equals(assets.type(id))) {   // a model as the base of a map
                child(group, middle, slug(id.substring(id.indexOf('.') + 1)), "\"model\": " + PrefabFiles.quoted(id)
                        + ", \"collider\": \"mesh\"", origin, room.turns());
                break;
            }
            maps.add(assets.get(id, JsonValue.class));
        }
        Collections.reverse(maps);
        String prefix = group + "-";
        for (JsonValue map : maps) {
            for (JsonValue o = map.get("objects").child; o != null; o = o.next) {
                JsonValue words = o.get("properties");
                if (words != null && (words.has("room") || words.has("socket"))) {
                    continue;
                }
                JsonValue copy = PrefabDocument.copy(o);
                copy.get("name").set(prefix + o.getString("name"));
                if (o.has("parent")) {
                    copy.get("parent").set(prefix + o.getString("parent"));
                } else {
                    place(copy, origin.cpy().sub(middle), room.turns());
                    copy.addChild("parent", new JsonValue(group));
                }
                names.add(copy.getString("name"));
                objects.append(", ").append(PrefabFiles.inline(copy));
            }
            JsonValue its = map.get("tiles");
            for (JsonValue t = its == null ? null : its.child; t != null; t = t.next) {
                Vector3 at = vector(t.get("position")).rotate(Vector3.Y, room.turns() * 90f).add(origin);
                tiles.append(", { \"name\": ").append(PrefabFiles.quoted(prefix + t.getString("name",
                        t.getString("map")))).append(", \"map\": ").append(PrefabFiles.quoted(t.getString("map")))
                        .append(", \"position\": ").append(at(at)).append(", \"rotation\": ")
                        .append(number((t.getFloat("rotation", 0f) + room.turns() * 90f) % 360f)).append(" }");
            }
        }
    }

    private static void place(JsonValue object, Vector3 origin, int turns) {
        Vector3 at = vector(object.get("position")).rotate(Vector3.Y, turns * 90f).add(origin);
        JsonValue rotation = object.get("rotation");
        float yaw = (rotation == null ? 0f : rotation.getFloat(0)) + turns * 90f;
        String rest = rotation == null ? ", 0, 0]" : ", " + number(rotation.getFloat(1)) + ", "
                + number(rotation.getFloat(2)) + "]";
        object.remove("position");
        object.remove("rotation");
        object.addChild("position", new JsonReader().parse(at(at)));
        object.addChild("rotation", new JsonReader().parse("[" + number(yaw % 360f) + rest));
    }

    private static Vector3 vector(JsonValue v) {
        return v == null ? new Vector3() : new Vector3(v.getFloat(0), v.getFloat(1), v.getFloat(2));
    }
}
