package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * The hand-made places a world may use (F3-090), named by the {@code "places"} list of {@code areas.json}: each a map
 * asset of version 2 with a place header. Give their modules to the {@link SectorGenerator} with the areas' and the
 * places to the {@link GroundRule}:
 *
 * <pre>{@code
 * JsonValue areas = assets.get("world.areas", JsonValue.class);
 * Places places = Places.read(areas, "world/areas.json", id -> assets.get(id, JsonValue.class));
 * List<RoomModule> modules = new ArrayList<>(AreaModules.parse(areas, "world/areas.json"));
 * modules.addAll(places.modules());
 * GroundRule rule = new GroundRule(seed, themes, places);
 * }</pre>
 *
 * Immutable.
 */
@PublicApi
public final class Places {

    /** No places. */
    public static final Places NONE = new Places(List.of());

    private final Map<String, PlaceRules> byId = new LinkedHashMap<>();

    private Places(List<PlaceRules> rules) {
        for (PlaceRules r : rules) {
            byId.put(r.id, r);
        }
    }

    /** Places read elsewhere (tools, tests). */
    public static Places of(List<PlaceRules> rules) {
        return new Places(rules);
    }

    /**
     * The places {@code areas} names; {@code maps} gives each map's JSON by asset ID.
     *
     * @throws ProcgenException naming every place that cannot be read
     */
    public static Places read(JsonValue areas, String source, Function<String, JsonValue> maps) {
        Objects.requireNonNull(maps, "maps");
        JsonValue list = areas == null ? null : areas.get("places");
        if (list == null) {
            return NONE;
        }
        List<String> problems = new ArrayList<>();
        List<PlaceRules> rules = new ArrayList<>();
        for (JsonValue v = list.child; v != null; v = v.next) {
            if (!v.isString()) {
                problems.add(source + ": \"places\" must list map asset IDs");
                continue;
            }
            String id = v.asString();
            try {
                JsonValue json = maps.apply(id);
                if (json == null) {
                    problems.add(source + ": the place \"" + id + "\" is not loaded");
                    continue;
                }
                List<String> mapProblems = new ArrayList<>();
                MapFile map = MapFile.read(id, json, mapProblems);
                problems.addAll(mapProblems);
                rules.add(PlaceRules.read(id, map));
            } catch (ProcgenException e) {
                problems.addAll(e.problems());
            } catch (LevelException e) {
                problems.addAll(e.problems());
            } catch (RuntimeException e) {
                problems.add(source + ": the place \"" + id + "\" cannot be read: " + e.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Places of '" + source + "' are invalid", problems);
        }
        return new Places(rules);
    }

    /** The place of map {@code id}, or null. */
    public PlaceRules get(String id) {
        return byId.get(id);
    }

    public List<PlaceRules> list() {
        return List.copyOf(byId.values());
    }

    /** Each place's plan module, for the generator. */
    public List<RoomModule> modules() {
        List<RoomModule> out = new ArrayList<>();
        for (PlaceRules r : byId.values()) {
            out.add(r.module());
        }
        return out;
    }

    public int size() {
        return byId.size();
    }
}
