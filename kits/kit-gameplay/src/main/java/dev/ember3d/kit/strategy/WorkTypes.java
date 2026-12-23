package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectFloatMap;
import com.badlogic.gdx.utils.OrderedMap;
import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * The recipes of a game and what can be eaten (F3-149).
 *
 * <pre>{@code
 * { "version": 1, "food": { "bread": 0.5 }, "recipes": {
 *     "wheat": { "kind": "farm", "out": { "wheat": 2 }, "seconds": 12 },
 *     "bread": { "kind": "cook", "in": { "wheat": 2 }, "out": { "bread": 2 }, "seconds": 8 } } }
 * }</pre>
 */
@PublicApi
public final class WorkTypes {

    private final OrderedMap<String, Recipe> recipes = new OrderedMap<>();
    private final ObjectFloatMap<String> food = new ObjectFloatMap<>();
    private final List<String> resources;

    private WorkTypes(List<String> resources) {
        this.resources = resources;
    }

    /**
     * @param resources those of {@link StrategyTypes#resources}
     * @throws IllegalArgumentException naming the file and the entry, if something is wrong
     */
    public static WorkTypes parse(JsonValue json, String file, List<String> resources) {
        WorkTypes types = new WorkTypes(resources);
        JsonValue food = json.get("food");
        for (JsonValue v = food == null ? null : food.child; v != null; v = v.next) {
            types.known(v.name, file + ": food");
            if (!(v.asFloat() > 0f)) {
                throw new IllegalArgumentException(file + ": food." + v.name + " must be above 0");
            }
            types.food.put(v.name, v.asFloat());
        }
        JsonValue recipes = json.get("recipes");
        if (recipes == null) {
            throw new IllegalArgumentException(file + ": \"recipes\" is missing");
        }
        for (JsonValue v = recipes.child; v != null; v = v.next) {
            String kind = v.getString("kind", null);
            float seconds = v.getFloat("seconds", 10f);
            if (kind == null || !(seconds > 0f)) {
                throw new IllegalArgumentException(file + ": recipes." + v.name + " needs a kind and seconds above 0");
            }
            types.recipes.put(v.name, new Recipe(v.name, kind, types.goods(v, "in", file), types.goods(v, "out", file),
                    seconds));
        }
        return types;
    }

    private Price goods(JsonValue v, String name, String file) {
        JsonValue goods = v.get(name);
        for (JsonValue g = goods == null ? null : goods.child; g != null; g = g.next) {
            known(g.name, file + ": recipes." + v.name + "." + name);
            if (!g.isNumber() || g.asInt() < 1) {
                throw new IllegalArgumentException(file + ": recipes." + v.name + "." + name + "." + g.name
                        + " must be a whole number above 0");
            }
        }
        return goods == null ? Price.FREE : Price.parse(goods);
    }

    private void known(String kind, String where) {
        if (!resources.contains(kind)) {
            throw new IllegalArgumentException(where + ": no resource \"" + kind + "\"; there are " + resources);
        }
    }

    /** @throws IllegalArgumentException if there is none of this name */
    public Recipe recipe(String name) {
        Recipe recipe = recipes.get(name);
        if (recipe == null) {
            throw new IllegalArgumentException("no recipe \"" + name + "\"; there are " + recipes.orderedKeys());
        }
        return recipe;
    }

    /** How much of the need one piece fills; 0 for what cannot be eaten. */
    public float food(String resource) {
        return food.get(resource, 0f);
    }

    List<String> resources() {
        return resources;
    }
}
