package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonReader;

/** Cover rules and trunk footprints for the ground cover's tests (F3-080). */
final class TestCover {

    static final String FOREST = """
            { "version": 1,
              "grass": [
                { "kind": "tall", "model": "model.tuft-tall", "material": "material.grass", "density": 4,
                  "meadow": 0.55, "slope": 30, "tints": [3, 4] },
                { "kind": "short", "model": "model.tuft-short", "material": "material.grass", "density": 3,
                  "slope": 40, "tints": [0, 1, 2], "size": [0.8, 1.2] } ],
              "trees": [
                { "kind": "palm", "model": "model.tree-palm", "trunk": "prefab.trunk-palm", "nearWater": 4,
                  "spacing": 3.2, "slope": 20, "scale": [0.9, 1.1], "canopy": 2 },
                { "kind": "broadleaf", "model": "model.tree-broadleaf", "trunk": "prefab.trunk-broadleaf",
                  "spacing": 3.2, "jungle": 0.5, "slope": 30, "scale": [0.8, 1.3], "canopy": 2.5 },
                { "kind": "bush", "model": "model.tree-bush", "spacing": 4.8, "jungle": 0.35, "canopy": 0 } ] }
            """;

    /** Trunks of 0.3 and 0.25 m with the scatter test's props; anything else is unknown. */
    static final PrefabFootprints FOOTPRINTS = prefab -> switch (prefab) {
        case "prefab.trunk-broadleaf" -> new PrefabFootprints.Footprint(0.3f, 3f, 1.5f);
        case "prefab.trunk-palm" -> new PrefabFootprints.Footprint(0.25f, 4f, 2f);
        default -> TestScatter.FOOTPRINTS.footprint(prefab);
    };

    private TestCover() {
    }

    static CoverRules forest() {
        return CoverRules.parse(new JsonReader().parse(FOREST), "forest.cover.json");
    }
}
