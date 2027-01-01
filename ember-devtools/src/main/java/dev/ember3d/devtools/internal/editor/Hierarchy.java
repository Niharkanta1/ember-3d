package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * The lines of the hierarchy panel (F3-104) and its filter. No ImGui.
 *
 * <p>Each word of a filter must be in the object's name, kind, asset or components. {@code name:}, {@code kind:},
 * {@code prefab:}, {@code model:} and {@code component:} before a word look only there.
 * The kinds are prefab, model, spawn, group and marker.
 */
final class Hierarchy {

    /**
     * One line.
     *
     * @param depth how many objects are above it
     * @param parent whether it has objects below it
     * @param open whether those are shown
     * @param match whether the filter finds it, and not only something below it
     */
    record Row(MapDocument.Item item, int depth, boolean parent, boolean open, boolean match) {
    }

    private final Function<String, Collection<String>> prefabComponents;

    /** @param prefabComponents the names of a prefab's components, by its ID */
    Hierarchy(Function<String, Collection<String>> prefabComponents) {
        this.prefabComponents = prefabComponents;
    }

    /**
     * The lines to show, in order. With a filter: what it finds, and the objects above that.
     *
     * @param opened the numbers of the objects whose children show without a filter
     */
    List<Row> rows(MapTree tree, Set<Integer> opened, String filter) {
        String[] words = filter.trim().toLowerCase(Locale.ROOT).split("\\s+");
        boolean all = words.length == 1 && words[0].isEmpty();
        Set<Integer> found = new HashSet<>();
        Set<Integer> shown = new HashSet<>();
        if (!all) {
            for (MapDocument.Item item : tree.state().items()) {
                if (matches(tree, item, words)) {
                    found.add(item.number());
                    for (MapDocument.Item i = item; i != null && shown.add(i.number()); i = tree.parent(i.number())) {
                        continue;
                    }
                }
            }
        }
        List<Row> out = new ArrayList<>();
        add(tree, tree.roots(), 0, all ? null : shown, found, opened, out);
        return out;
    }

    private static void add(MapTree tree, List<MapDocument.Item> items, int depth, Set<Integer> shown,
            Set<Integer> found, Set<Integer> opened, List<Row> out) {
        for (MapDocument.Item item : items) {
            int number = item.number();
            if (shown != null && !shown.contains(number)) {
                continue;
            }
            List<MapDocument.Item> below = tree.children(number);
            boolean parent = shown == null ? !below.isEmpty()
                    : below.stream().anyMatch(i -> shown.contains(i.number()));
            boolean open = parent && (shown != null || opened.contains(number));
            out.add(new Row(item, depth, parent, open, shown == null || found.contains(number)));
            if (open) {
                add(tree, below, depth + 1, shown, found, opened, out);
            }
        }
    }

    private boolean matches(MapTree tree, MapDocument.Item item, String[] words) {
        String kind = item.kind().equals("marker") && !tree.children(item.number()).isEmpty() ? "group" : item.kind();
        for (String word : words) {
            int colon = word.indexOf(':');
            String where = colon < 0 ? "" : word.substring(0, colon);
            String what = word.substring(colon + 1);
            boolean found = switch (where) {
                case "name" -> has(item.name(), what);
                case "kind" -> has(kind, what);
                case "prefab", "model", "spawn", MapDocument.TILES, MapDocument.TERRAIN,
                        MapDocument.SHAPE -> item.kind().equals(where)
                        && has(item.text(where), what);
                case "component" -> component(item, what);
                default -> has(item.name(), word) || has(kind, word) || has(item.text(item.kind()), word)
                        || component(item, word);
            };
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private boolean component(MapDocument.Item item, String what) {
        for (JsonValue v = item.json().child; v != null; v = v.next) {
            if (v.name.equals("set")) {
                for (JsonValue f = v.child; f != null; f = f.next) {
                    int dot = f.name.indexOf('.');
                    if (has(dot < 0 ? f.name : f.name.substring(0, dot), what)) {
                        return true;
                    }
                }
            } else if (v.name.equals("collider") && has("collider", what)) {
                return true;
            }
        }
        if (item.kind().equals("prefab")) {
            for (String name : prefabComponents.apply(item.text("prefab"))) {
                if (has(name, what)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean has(String text, String lower) {
        return text.toLowerCase(Locale.ROOT).contains(lower);
    }
}
