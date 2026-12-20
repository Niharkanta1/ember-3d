package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PlaceChecks;
import dev.ember3d.kit.procgen.PlaceRules;
import dev.ember3d.kit.procgen.PlaceSolids;
import dev.ember3d.kit.procgen.Places;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.kit.procgen.Theme;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A hand-made place on sample ground in the map editor (F3-090): the place's rules as the game reads them from the
 * document, generated ground made from a seed and a theme with the place set into it, and the place's checks over that
 * ground. No ImGui and no GL; the editor shows the ground with {@code GroundBuilder.buildSample}.
 */
final class PlaceSample {

    /** World cell the sample stands on: away from the origin, so that seeds look different there. */
    static final int CELL_X = 3;
    static final int CELL_Z = 5;
    /** Stands in for the game's solids when it gives none: no object is solid. */
    static final PlaceSolids NO_SOLIDS = new PlaceSolids() {
        @Override
        public boolean box(MapFile.MapObject object, com.badlogic.gdx.math.Vector3 offset,
                com.badlogic.gdx.math.Vector3 halfExtents) {
            return false;
        }

        @Override
        public boolean moves(MapFile.MapObject object, String[] path, com.badlogic.gdx.math.Vector3 by) {
            return false;
        }

        @Override
        public int pointOf(MapFile.MapObject object, String path) {
            return -1;
        }
    };

    private PlaceSample() {
    }

    /** A new place's header: levelled, one cell of {@code cell} metres, a gate in the middle of the south side. */
    static JsonValue newPlace() {
        float cell = GroundRule.CELL_SIZE;
        return new JsonReader().parse(String.format(Locale.ROOT, "{ \"ground\": \"flatten\", \"rim\": 4,"
                + " \"footprint\": [%s, %s], \"gates\": [ { \"side\": \"south\", \"offset\": %s } ] }",
                trim(cell), trim(cell), trim(cell / 2f)));
    }

    /**
     * The place's rules as the game reads them from the document's JSON.
     *
     * @throws ProcgenException naming every problem, those of the map file included
     */
    static PlaceRules rules(String id, JsonValue map) {
        List<String> problems = new ArrayList<>();
        try {
            MapFile file = MapFile.read(id, map, problems);
            return PlaceRules.read(id, file);
        } catch (LevelException e) {
            throw new ProcgenException("'" + id + "' cannot be read", e.problems());
        }
    }

    /** What is wrong with the place's header, a line each; empty when it reads. */
    static List<String> problems(String id, JsonValue map) {
        try {
            rules(id, map);
            return List.of();
        } catch (ProcgenException e) {
            return e.problems();
        }
    }

    /** The plan of the place alone on the sample ground of {@code seed} and {@code theme}. */
    static AreaPlan plan(PlaceRules rules, long seed, Themes themes, Theme theme) {
        GroundRule rule = new GroundRule(seed, themes, Places.of(List.of(rules)));
        return rule.placePlan(rules.id, theme, CELL_X, CELL_Z);
    }

    /** The rule {@link #plan} uses, for building the plan's ground. */
    static GroundRule rule(PlaceRules rules, long seed, Themes themes) {
        return new GroundRule(seed, themes, Places.of(List.of(rules)));
    }

    /**
     * Runs the place's checks over {@code ground}, whose plan is the place's: a line for each problem, the first naming
     * what failed; empty when all is well.
     */
    static List<String> check(String id, JsonValue map, AreaGround ground, PlaceSolids solids) {
        PlaceChecks checks = new PlaceChecks(solids == null ? NO_SOLIDS : solids);
        PlaceChecks.Failure failure = checks.check(MapFile.read(id, map, new ArrayList<>()), ground);
        if (failure == PlaceChecks.Failure.NONE) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        out.add(failure.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " on " + ground.plan().theme().id()
                + " ground");
        out.addAll(checks.problems());
        return out;
    }

    private static String trim(float f) {
        return f == Math.rint(f) ? Integer.toString((int) f) : Float.toString(f);
    }
}
