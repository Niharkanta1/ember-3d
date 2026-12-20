package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Themes by a room's depth, the doors between it and the sector's safe room (F3-091), read from the {@code "themes"}
 * entry of {@code areas.json}:
 *
 * <pre>{@code "themes": { "byDepth": [ ["forest", 0, 3], ["quarry", 4, 8], ["ruins", 9, 99] ] }}</pre>
 *
 * Each band is a theme ID and the first and last depth it covers, both included; bands may not overlap. A room whose
 * module has a {@code "theme:<id>"} tag keeps that theme; a depth no band covers is left to the seed, as without
 * bands. Immutable.
 */
@PublicApi
public final class ThemeBands {

    /** No bands: every theme is picked by tag or by the seed. */
    public static final ThemeBands NONE = new ThemeBands(List.of());

    private static final Set<String> KEYS = Set.of("byDepth");

    /** One band: {@code theme} for depths {@code from} to {@code to}, both included. */
    public record Band(String theme, int from, int to) {
    }

    private final List<Band> bands;

    private ThemeBands(List<Band> bands) {
        this.bands = List.copyOf(bands);
    }

    /** Bands made in code; the same checks as {@link #read}. */
    public static ThemeBands of(List<Band> bands) {
        List<String> problems = new ArrayList<>();
        check(bands, "bands", problems);
        if (!problems.isEmpty()) {
            throw new ProcgenException("Theme bands are invalid", problems);
        }
        return new ThemeBands(bands);
    }

    /**
     * The bands of the {@code "themes"} entry of {@code areas}, or {@link #NONE} without one; {@code source} names the
     * file in messages.
     *
     * @throws ProcgenException listing every problem
     */
    public static ThemeBands read(JsonValue areas, String source) {
        JsonValue themes = areas == null ? null : areas.get("themes");
        if (themes == null) {
            return NONE;
        }
        List<String> problems = new ArrayList<>();
        String where = source + ", themes";
        List<Band> bands = new ArrayList<>();
        if (!themes.isObject()) {
            problems.add(where + ": must be an object with \"byDepth\"");
        } else {
            for (JsonValue v = themes.child; v != null; v = v.next) {
                if (!KEYS.contains(v.name)) {
                    problems.add(where + ": unknown key \"" + v.name + "\"");
                }
            }
            JsonValue list = themes.get("byDepth");
            if (list == null || !list.isArray() || list.size == 0) {
                problems.add(where + ": \"byDepth\" must list bands as [theme, from, to]");
            } else {
                int i = 0;
                for (JsonValue b = list.child; b != null; b = b.next, i++) {
                    if (!b.isArray() || b.size != 3 || !b.get(0).isString() || !b.get(1).isLong()
                            || !b.get(2).isLong()) {
                        problems.add(where + ", band " + i + ": must be [theme, from, to]");
                        continue;
                    }
                    bands.add(new Band(b.get(0).asString(), b.get(1).asInt(), b.get(2).asInt()));
                }
                check(bands, where, problems);
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Areas '" + source + "' are invalid", problems);
        }
        return new ThemeBands(bands);
    }

    private static void check(List<Band> bands, String where, List<String> problems) {
        for (int i = 0; i < bands.size(); i++) {
            Band b = bands.get(i);
            if (b.theme() == null || b.theme().isEmpty()) {
                problems.add(where + ", band " + i + ": the theme is empty");
            }
            if (b.from() < 0 || b.to() < b.from()) {
                problems.add(where + ", band " + i + ": depths must have 0 <= from <= to (was " + b.from() + " to "
                        + b.to() + ")");
                continue;
            }
            for (int j = 0; j < i; j++) {
                Band o = bands.get(j);
                if (b.from() <= o.to() && o.from() <= b.to()) {
                    problems.add(where + ", band " + i + ": overlaps band " + j);
                }
            }
        }
    }

    /** The theme ID for rooms of {@code depth}, or null when no band covers it. */
    public String themeAt(int depth) {
        for (int i = 0; i < bands.size(); i++) {
            Band b = bands.get(i);
            if (depth >= b.from() && depth <= b.to()) {
                return b.theme();
            }
        }
        return null;
    }

    public List<Band> bands() {
        return bands;
    }

    public boolean isEmpty() {
        return bands.isEmpty();
    }
}
