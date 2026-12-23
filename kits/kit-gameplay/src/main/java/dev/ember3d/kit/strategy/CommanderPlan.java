package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectFloatMap;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * What a {@link Commander} wants, from a file (F3-150).
 *
 * <pre>{@code
 * { "version": 1, "main": "keep", "worker": "worker", "workers": 18, "house": "house",
 *   "gather": { "wood": 3, "gold": 2 }, "build": ["house", "barracks", "store", "tower", "barracks"],
 *   "army": { "soldier": 3, "archer": 2 }, "attackWith": 8, "more": 4 }
 * }</pre>
 *
 * @param main the building everything begins with; it is built again when it is lost
 * @param house what gives room for more units; built whenever room runs short. Empty for none
 * @param workers how many it wants
 * @param gather how the workers are shared among the resources
 * @param build what is built, in this order
 * @param army how the fighters are shared among the kinds
 * @param attackWith so many fighters begin the first attack
 * @param more so many more for each attack after it
 */
@PublicApi
public record CommanderPlan(String main, String worker, String house, int workers, ObjectFloatMap<String> gather,
        List<String> build, ObjectFloatMap<String> army, int attackWith, int more) {

    /** @throws IllegalArgumentException naming the file and the entry, if something is wrong */
    public static CommanderPlan parse(JsonValue json, String file, StrategyTypes types) {
        String main = building(json.getString("main", ""), file + ": main", types);
        String house = json.getString("house", "");
        if (!house.isEmpty()) {
            building(house, file + ": house", types);
        }
        String worker = unit(json.getString("worker", ""), file + ": worker", types);
        ObjectFloatMap<String> gather = shares(json, "gather", file);
        for (String kind : gather.keys()) {
            if (!types.resources().contains(kind)) {
                throw new IllegalArgumentException(file + ": gather: no resource \"" + kind + "\"");
            }
        }
        ObjectFloatMap<String> army = shares(json, "army", file);
        for (String kind : army.keys()) {
            unit(kind, file + ": army", types);
        }
        List<String> build = new ArrayList<>();
        JsonValue steps = json.get("build");
        for (JsonValue v = steps == null ? null : steps.child; v != null; v = v.next) {
            build.add(building(v.asString(), file + ": build", types));
        }
        return new CommanderPlan(main, worker, house, json.getInt("workers", 12), gather, build, army,
                Math.max(1, json.getInt("attackWith", 8)), Math.max(0, json.getInt("more", 3)));
    }

    private static ObjectFloatMap<String> shares(JsonValue json, String name, String file) {
        ObjectFloatMap<String> out = new ObjectFloatMap<>();
        JsonValue shares = json.get(name);
        if (shares == null || shares.size == 0) {
            throw new IllegalArgumentException(file + ": \"" + name + "\" is missing");
        }
        for (JsonValue v = shares.child; v != null; v = v.next) {
            if (!v.isNumber() || !(v.asFloat() > 0f)) {
                throw new IllegalArgumentException(file + ": " + name + "." + v.name + " must be above 0");
            }
            out.put(v.name, v.asFloat());
        }
        return out;
    }

    private static String building(String name, String where, StrategyTypes types) {
        try {
            return types.building(name).name();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(where + ": " + e.getMessage(), e);
        }
    }

    private static String unit(String name, String where, StrategyTypes types) {
        try {
            return types.unit(name).name();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(where + ": " + e.getMessage(), e);
        }
    }
}
