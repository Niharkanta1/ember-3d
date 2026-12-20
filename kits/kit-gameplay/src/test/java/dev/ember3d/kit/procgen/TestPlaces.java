package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Places for tests (F3-090): maps written in single quotes, and solids read from objects' own {@code set} keys. */
final class TestPlaces {

    private TestPlaces() {
    }

    static JsonValue json(String text) {
        return new JsonReader().parse(text.replace('\'', '"'));
    }

    /** A version 2 map with this place header and these objects (each a JSON object, comma-separated). */
    static JsonValue map(String place, String objects) {
        return json("{ 'version': 2, 'place': " + place + ", 'objects': [" + objects + "] }");
    }

    static MapFile read(String id, JsonValue map) {
        List<String> problems = new ArrayList<>();
        MapFile file = MapFile.read(id, map, problems);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(problems.toString());
        }
        return file;
    }

    static PlaceRules rules(String id, JsonValue map) {
        return PlaceRules.read(id, read(id, map));
    }

    /** A box object: its position and half extents, in the test solids' own words. */
    static String box(String name, float x, float y, float z, float hx, float hy, float hz) {
        return "{ 'name': '" + name + "', 'position': [" + x + ", " + y + ", " + z + "], 'set': { 'Box.half': [" + hx
                + ", " + hy + ", " + hz + "] } }";
    }

    /** A moving box that goes by (bx, by, bz) and back. */
    static String lift(String name, float x, float y, float z, float hx, float hy, float hz, float bx, float by,
            float bz) {
        return "{ 'name': '" + name + "', 'position': [" + x + ", " + y + ", " + z + "], 'set': { 'Box.half': [" + hx
                + ", " + hy + ", " + hz + "], 'Mover.by': [" + bx + ", " + by + ", " + bz + "] } }";
    }

    /** Solids from {@code Box.half}, {@code Mover.by}, {@code Mover.path}, {@code Point.path} and {@code Point.order}. */
    static final PlaceSolids SOLIDS = new PlaceSolids() {
        @Override
        public boolean box(MapFile.MapObject object, Vector3 offset, Vector3 halfExtents) {
            JsonValue half = value(object.set(), "Box.half");
            if (half == null) {
                return false;
            }
            offset.setZero();
            halfExtents.set(half.getFloat(0), half.getFloat(1), half.getFloat(2));
            return true;
        }

        @Override
        public boolean moves(MapFile.MapObject object, String[] path, Vector3 by) {
            JsonValue p = value(object.set(), "Mover.path");
            JsonValue b = value(object.set(), "Mover.by");
            path[0] = p == null ? null : p.asString();
            if (b != null) {
                by.set(b.getFloat(0), b.getFloat(1), b.getFloat(2));
            }
            return p != null || b != null;
        }

        @Override
        public int pointOf(MapFile.MapObject object, String path) {
            JsonValue p = value(object.set(), "Point.path");
            JsonValue o = value(object.set(), "Point.order");
            return p != null && p.asString().equals(path) && o != null ? o.asInt() : -1;
        }
    };

    private static JsonValue value(Map<String, Object> set, String key) {
        return (JsonValue) set.get(key);
    }
}
