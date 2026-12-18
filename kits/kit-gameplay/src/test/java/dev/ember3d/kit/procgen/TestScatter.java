package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonReader;

/** Scatter rules, footprints and filled areas for the scattering's tests (F3-079). */
final class TestScatter {

    static final String FOREST = """
            { "version": 1, "entries": [
              { "prefab": "prefab.barrel", "count": [4, 8], "groups": { "size": [2, 4], "spread": 1.2 },
                "slope": 5, "spacing": 1.0, "near": { "cliff": 6 }, "tag": "barrels" },
              { "prefab": "prefab.crate", "count": [6, 10], "slope": 30, "spacing": 1.2, "near": { "cliff": 1.5 },
                "turn": "face-cliff" },
              { "prefabs": [ { "prefab": "prefab.crate", "weight": 3 }, { "prefab": "prefab.ball", "weight": 1 } ],
                "per100": [1, 2], "slope": 20, "away": { "water": 2 } },
              { "loot": "loot.area-common", "count": [1, 2], "near": { "detour": 8 } }
            ] }
            """;

    /** Crates of 0.6 m (circle 0.42), barrels of 0.35 m, balls of 0.3 m; anything else is unknown. */
    static final PrefabFootprints FOOTPRINTS = prefab -> switch (prefab) {
        case "prefab.crate" -> new PrefabFootprints.Footprint(0.43f, 0.6f, 0.3f);
        case "prefab.barrel" -> new PrefabFootprints.Footprint(0.35f, 0.84f, 0.42f);
        case "prefab.ball" -> new PrefabFootprints.Footprint(0.3f, 0.6f, 0.3f);
        default -> throw new IllegalArgumentException("prefab \"" + prefab + "\" is not in the manifest");
    };

    private TestScatter() {
    }

    static ScatterRules forest() {
        return ScatterRules.parse(new JsonReader().parse(FOREST), "forest.scatter.json");
    }

    /** A filled area of room {@code room} of {@code layout}. */
    static AreaGround area(GroundRule rule, SectorLayout layout, int room) {
        AreaPlan plan = rule.plan(layout, room);
        AreaGround a = new AreaGround(plan.samplesX(), plan.samplesZ());
        a.reset(plan);
        a.fill(rule, 0, plan.samplesZ());
        return a;
    }

    /**
     * Plans and checks as the builder does, attempt after attempt; returns the attempt that passed, or
     * {@link GroundBuilder#MAX_ATTEMPT} + 1 if none did.
     */
    static int scatter(Scatterer scatterer, AreaChecks checks, CheckReport report, long worldSeed, AreaGround area,
            ScatterRules rules, Array<Scattered> out) {
        for (int attempt = 0; attempt <= GroundBuilder.MAX_ATTEMPT; attempt++) {
            scatterer.plan(area, rules, Scatterer.seed(worldSeed, area.plan(), attempt), out);
            if (checks.check(area, out, report) == AreaChecks.Failure.NONE) {
                return attempt;
            }
        }
        return GroundBuilder.MAX_ATTEMPT + 1;
    }
}
