package dev.ember3d.games.tumble.world;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.Places;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.ThemeBands;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The valley's data, read once: the themes ({@code theme.*}), the areas, hand-made places and themes by depth of
 * {@code world/areas.json}, and the sector generator of {@code world/rules.json} over the areas and places. The scene
 * and the tests read it the same way; a mistake in any file throws with the file and field.
 */
public final class ValleyData {

    public static final String AREAS = "world.areas";
    public static final String RULES = "world.rules";
    public static final String THEME_PREFIX = "theme.";
    private static final String AREAS_FILE = "world/areas.json";
    private static final String RULES_FILE = "world/rules.json";

    private final Themes themes;
    private final Places places;
    private final ThemeBands bands;
    private final SectorGenerator generator;

    private ValleyData(Themes themes, Places places, ThemeBands bands, SectorGenerator generator) {
        this.themes = themes;
        this.places = places;
        this.bands = bands;
        this.generator = generator;
    }

    /** Reads the data from loaded assets. */
    public static ValleyData read(Assets assets) {
        Objects.requireNonNull(assets, "assets");
        return read(Themes.load(assets, THEME_PREFIX), id -> assets.get(id, JsonValue.class));
    }

    /** Reads the data with {@code json} giving a JSON asset by ID. */
    static ValleyData read(Themes themes, Function<String, JsonValue> json) {
        JsonValue areas = json.apply(AREAS);
        Places places = Places.read(areas, AREAS_FILE, json);
        ThemeBands bands = ThemeBands.read(areas, AREAS_FILE);
        List<RoomModule> modules = new ArrayList<>(AreaModules.parse(areas, AREAS_FILE));
        modules.addAll(places.modules());
        SectorGenerator generator = new SectorGenerator(ProcgenRules.parse(json.apply(RULES), RULES_FILE), modules);
        return new ValleyData(themes, places, bands, generator);
    }

    /** The heights rule of the world of {@code seed}. */
    public GroundRule rule(long seed) {
        return new GroundRule(seed, themes, places, bands);
    }

    public Themes themes() {
        return themes;
    }

    public Places places() {
        return places;
    }

    public ThemeBands bands() {
        return bands;
    }

    public SectorGenerator generator() {
        return generator;
    }
}
