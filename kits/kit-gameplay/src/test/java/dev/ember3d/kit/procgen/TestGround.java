package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.RoomModule;
import java.util.List;

/** Area modules, rules and themes for the generated ground's tests (F3-078). */
final class TestGround {

    static final String AREAS = """
            { "version": 1, "areas": [
              { "id": "area.camp", "role": "safe", "size": [1, 1], "tags": ["theme:forest"],
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "-Z" }, { "cell": [0, 0], "side": "-X" } ] },
              { "id": "area.cross", "role": "normal", "size": [1, 1], "weight": 1,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "-Z" }, { "cell": [0, 0], "side": "-X" } ] },
              { "id": "area.bend", "role": "normal", "size": [1, 1], "weight": 2,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" } ] },
              { "id": "area.pass", "role": "normal", "size": [1, 1], "weight": 2,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "-Z" } ] },
              { "id": "area.fork", "role": "normal", "size": [1, 1], "weight": 2,
                "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "-X" } ] },
              { "id": "area.field", "role": "normal", "size": [2, 1], "weight": 1,
                "gates": [ { "cell": [0, 0], "side": "-X" }, { "cell": [1, 0], "side": "+X" },
                           { "cell": [0, 0], "side": "+Z" }, { "cell": [1, 0], "side": "-Z" } ] },
              { "id": "area.basin", "role": "normal", "size": [2, 2], "weight": 1, "tags": ["theme:quarry"],
                "gates": [ { "cell": [0, 0], "side": "-Z" }, { "cell": [1, 1], "side": "+Z" },
                           { "cell": [1, 0], "side": "+X" }, { "cell": [0, 1], "side": "-X" } ] }
            ] }
            """;

    static final String RULES = """
            { "version": 1, "grid": 6, "rooms": [9, 13],
              "modules": ["area.camp", "area.cross", "area.bend", "area.pass", "area.fork", "area.field",
                          "area.basin"] }
            """;

    static final String FOREST = """
            { "roughness": 0.7, "terraceHeight": 2.0, "waterLevel": -0.5,
              "colours": { "low": "#5f8a3c", "high": "#8fb35a", "slope": "#6d6a4a", "cliff": "#5c5548",
                           "path": "#b49b6c", "shore": "#a59a72" },
              "props": "scatter.forest", "grass": "cover.forest-grass", "trees": "cover.forest-trees" }
            """;
    static final String QUARRY = """
            { "roughness": 0.8, "terraceHeight": 2.5, "waterLevel": -1.0,
              "colours": { "low": "#9a8f78", "high": "#c9c0a8", "slope": "#8a7f6a", "cliff": "#6f675a",
                           "path": "#b8a98a", "shore": "#a89d80" } }
            """;
    static final String RUINS = """
            { "roughness": 0.5, "terraceHeight": 3.0, "waterLevel": 0.0,
              "colours": { "low": "#7d8a63", "high": "#a7a98a", "slope": "#76705e", "cliff": "#615b52",
                           "path": "#a39a86", "shore": "#8f8c74" } }
            """;

    private TestGround() {
    }

    static List<RoomModule> modules() {
        return AreaModules.parse(new JsonReader().parse(AREAS), "areas.json");
    }

    static SectorGenerator generator() {
        return new SectorGenerator(TestModules.rules(RULES), modules());
    }

    static Themes themes() {
        JsonReader r = new JsonReader();
        return Themes.of(Theme.parse("forest", r.parse(FOREST), "forest.theme.json"),
                Theme.parse("quarry", r.parse(QUARRY), "quarry.theme.json"),
                Theme.parse("ruins", r.parse(RUINS), "ruins.theme.json"));
    }
}
