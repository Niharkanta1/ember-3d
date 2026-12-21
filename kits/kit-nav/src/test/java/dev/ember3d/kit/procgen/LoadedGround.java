package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.List;

/** Ground loaded and unloaded by hand, for kit-nav's tests: the streamer does that through this package only. */
public final class LoadedGround {

    private static final String THEME = """
            { "roughness": %s, "terraceHeight": 2.0, "waterLevel": %s,
              "colours": { "low": "#5f8a3c", "high": "#8fb35a", "slope": "#6d6a4a", "cliff": "#5c5548",
                           "path": "#b49b6c", "shore": "#a59a72" } }
            """;

    public final Ground ground = new Ground();

    public static Theme theme(float roughness, float waterLevel) {
        return Theme.parse("test", new JsonReader().parse(THEME.formatted(roughness, waterLevel)), "test.theme.json");
    }

    public static MapFile map(String id, String json) {
        List<String> problems = new ArrayList<>();
        MapFile map = MapFile.read(id, new JsonReader().parse(json.replace('\'', '"')), problems);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(problems.toString());
        }
        return map;
    }

    /** Loads a place over the world cells from (cellX, cellZ). */
    public AreaGround load(MapFile map, String id, Theme theme, int cellX, int cellZ) {
        GroundRule rule = new GroundRule(42L, Themes.of(theme), Places.of(List.of(PlaceRules.read(id, map))));
        return add(AreaGround.of(rule, rule.placePlan(id, theme, cellX, cellZ)));
    }

    public AreaGround add(AreaGround area) {
        ground.add(area);
        return area;
    }

    public void unload(AreaGround area) {
        ground.remove(area);
    }
}
