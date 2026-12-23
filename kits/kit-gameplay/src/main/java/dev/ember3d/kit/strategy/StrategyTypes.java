package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectIntMap;
import com.badlogic.gdx.utils.OrderedMap;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The buildings, units and resources of a game (F3-148), read from two files and checked against each other.
 *
 * <pre>{@code
 * buildings.json: { "version": 1, "resources": ["wood", "gold"], "buildings": {
 *     "barracks": { "prefab": "prefab.barracks", "size": [3, 3], "price": { "wood": 150 }, "seconds": 20,
 *                   "needs": ["keep"], "makes": ["soldier"], "near": 20 },
 *     "store": { "prefab": "prefab.store", "size": [2, 2], "stores": ["wood"], "limits": { "wood": 200 } } } }
 * units.json: { "version": 1, "units": {
 *     "soldier": { "prefab": "prefab.soldier", "price": { "gold": 20 }, "seconds": 8, "room": 1 } } }
 * }</pre>
 */
@PublicApi
public final class StrategyTypes {

    private final List<String> resources = new ArrayList<>();
    private final OrderedMap<String, BuildingType> buildings = new OrderedMap<>();
    private final OrderedMap<String, UnitType> units = new OrderedMap<>();

    /**
     * @param prefab whether there is a prefab with this ID: {@code prefabs::contains}
     * @throws IllegalArgumentException naming the file and the entry, if something is wrong
     */
    public static StrategyTypes parse(JsonValue buildingsJson, String buildingsFile, JsonValue unitsJson,
            String unitsFile, Predicate<String> prefab) {
        StrategyTypes types = new StrategyTypes();
        Reader b = new Reader(buildingsFile, prefab);
        types.resources.addAll(b.names(buildingsJson, "resources", "resources"));
        b.resources = types.resources;
        for (JsonValue v = b.object(buildingsJson, "buildings").child; v != null; v = v.next) {
            JsonValue size = v.get("size");
            if (size != null && (!size.isArray() || size.size != 2 || size.getInt(0) < 1 || size.getInt(1) < 1)) {
                throw b.wrong(v.name + ".size must be two whole numbers above 0");
            }
            ObjectIntMap<String> limits = new ObjectIntMap<>();
            Price more = b.price(v, "limits");
            for (int i = 0; i < more.size(); i++) {
                limits.put(more.kind(i), more.amount(i));
            }
            List<String> stores = b.names(v, "stores", v.name + ".stores");
            for (String kind : stores) {
                b.resource(kind, v.name + ".stores");
            }
            types.buildings.put(v.name, new BuildingType(v.name, b.prefab(v), size == null ? 1 : size.getInt(0),
                    size == null ? 1 : size.getInt(1), b.price(v, "price"), b.positive(v, "seconds", 10f),
                    b.names(v, "needs", v.name + ".needs"), b.names(v, "makes", v.name + ".makes"), stores, limits,
                    v.getInt("room", 0), v.getFloat("near", 0f), v.getFloat("slope", 0.5f),
                    v.getBoolean("line", false)));
        }
        Reader u = new Reader(unitsFile, prefab);
        u.resources = types.resources;
        for (JsonValue v = u.object(unitsJson, "units").child; v != null; v = v.next) {
            types.units.put(v.name, new UnitType(v.name, u.prefab(v), u.price(v, "price"),
                    u.positive(v, "seconds", 5f), u.names(v, "needs", v.name + ".needs"), v.getInt("room", 1)));
            types.known(u, v.name, types.units.get(v.name).needs());
        }
        for (BuildingType type : types.buildings.values()) {
            types.known(b, type.name(), type.needs());
            for (String unit : type.makes()) {
                if (!types.units.containsKey(unit)) {
                    throw b.wrong(type.name() + ".makes: no unit \"" + unit + "\" in " + unitsFile);
                }
            }
        }
        return types;
    }

    private void known(Reader in, String entry, List<String> needs) {
        for (String need : needs) {
            if (!buildings.containsKey(need)) {
                throw in.wrong(entry + ".needs: no building \"" + need + "\"");
            }
        }
    }

    public List<String> resources() {
        return resources;
    }

    /** @throws IllegalArgumentException if there is none of this name */
    public BuildingType building(String name) {
        BuildingType type = buildings.get(name);
        if (type == null) {
            throw new IllegalArgumentException("no building \"" + name + "\"; there are " + buildings.orderedKeys());
        }
        return type;
    }

    /** @throws IllegalArgumentException if there is none of this name */
    public UnitType unit(String name) {
        UnitType type = units.get(name);
        if (type == null) {
            throw new IllegalArgumentException("no unit \"" + name + "\"; there are " + units.orderedKeys());
        }
        return type;
    }

    boolean hasUnit(String name) {
        return units.containsKey(name);
    }

    /** All names of buildings, in the order of the file. */
    public Iterable<String> buildings() {
        return buildings.orderedKeys();
    }

    /** All names of units, in the order of the file. */
    public Iterable<String> units() {
        return units.orderedKeys();
    }

    private static final class Reader {
        final String file;
        final Predicate<String> prefabs;
        List<String> resources = List.of();

        Reader(String file, Predicate<String> prefabs) {
            this.file = file;
            this.prefabs = prefabs;
        }

        IllegalArgumentException wrong(String what) {
            return new IllegalArgumentException(file + ": " + what);
        }

        JsonValue object(JsonValue json, String name) {
            JsonValue v = json.get(name);
            if (v == null || !v.isObject()) {
                throw wrong("\"" + name + "\" is missing");
            }
            return v;
        }

        String prefab(JsonValue v) {
            String id = v.getString("prefab", null);
            if (id == null || !prefabs.test(id)) {
                throw wrong(v.name + ".prefab: " + (id == null ? "missing" : "no prefab \"" + id + "\""));
            }
            return id;
        }

        void resource(String kind, String where) {
            if (!resources.contains(kind)) {
                throw wrong(where + ": no resource \"" + kind + "\"; there are " + resources);
            }
        }

        Price price(JsonValue v, String name) {
            JsonValue p = v.get(name);
            if (p == null) {
                return Price.FREE;
            }
            for (JsonValue one = p.child; one != null; one = one.next) {
                resource(one.name, v.name + "." + name);
                if (!one.isNumber() || one.asInt() < 0) {
                    throw wrong(v.name + "." + name + "." + one.name + " must be a whole number of 0 or more");
                }
            }
            return Price.parse(p);
        }

        float positive(JsonValue v, String name, float otherwise) {
            float f = v.getFloat(name, otherwise);
            if (!(f > 0f)) {
                throw wrong(v.name + "." + name + " must be above 0");
            }
            return f;
        }

        List<String> names(JsonValue v, String name, String where) {
            JsonValue list = v.get(name);
            if (list == null) {
                return List.of();
            }
            if (!list.isArray()) {
                throw wrong(where + " must be a list of names");
            }
            return List.of(list.asStringArray());
        }
    }
}
