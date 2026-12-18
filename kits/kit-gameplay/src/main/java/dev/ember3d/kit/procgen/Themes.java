package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The ground themes a world uses (F3-078), by id, in a fixed order. Immutable.
 *
 * <pre>{@code Themes themes = Themes.load(assets, "theme.");   // every JSON asset "theme.<id>"}</pre>
 */
@PublicApi
public final class Themes {

    private final Map<String, Theme> byId = new LinkedHashMap<>();
    private final List<Theme> list;

    private Themes(List<Theme> themes) {
        for (Theme t : themes) {
            if (byId.put(t.id(), t) != null) {
                throw new IllegalArgumentException("Theme '" + t.id() + "' is given twice");
            }
        }
        this.list = List.copyOf(themes);
    }

    /**
     * Themes made in code, in this order.
     *
     * @throws IllegalArgumentException if there are none or an id is given twice
     */
    public static Themes of(Theme... themes) {
        if (themes.length == 0) {
            throw new IllegalArgumentException("At least one theme is needed");
        }
        return new Themes(List.of(themes));
    }

    /**
     * Reads every JSON asset whose id starts with {@code prefix} (for example {@code "theme."}); the rest of the id is
     * the theme's id. Their groups must be loaded. Themes are ordered by id.
     *
     * @throws ProcgenException listing every problem of every theme, or saying that there is none
     */
    public static Themes load(Assets assets, String prefix) {
        List<String> ids = new ArrayList<>();
        for (String id : assets.ids()) {
            if (id.startsWith(prefix) && id.length() > prefix.length() && "json".equals(assets.type(id))) {
                ids.add(id);
            }
        }
        ids.sort(null);
        if (ids.isEmpty()) {
            throw new ProcgenException("No themes", List.of("the manifest has no JSON asset \"" + prefix + "<id>\""));
        }
        List<Theme> themes = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (String id : ids) {
            try {
                themes.add(Theme.parse(id.substring(prefix.length()), assets.get(id, JsonValue.class),
                        assets.path(id)));
            } catch (ProcgenException e) {
                problems.addAll(e.problems());
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Themes are invalid", problems);
        }
        return new Themes(themes);
    }

    /** The theme of that id, or null. */
    public Theme get(String id) {
        return byId.get(id);
    }

    /** Every theme, in order. */
    public List<Theme> list() {
        return list;
    }

    public int size() {
        return list.size();
    }
}
