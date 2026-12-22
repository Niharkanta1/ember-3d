package dev.ember3d.editor;

import dev.ember3d.devtools.internal.editor.KeptFile;
import java.util.ArrayList;
import java.util.List;

/** The files that are open in the project, in the order of their tabs (F3-118). */
final class Tabs {

    /** One open file. */
    static final class Tab {
        final String id;
        /** As it was when another was shown instead; null when it has not been shown yet, or is a model. */
        KeptFile kept;

        Tab(String id) {
            this.id = id;
        }
    }

    private final List<Tab> tabs = new ArrayList<>();

    List<Tab> all() {
        return List.copyOf(tabs);
    }

    List<String> ids() {
        return tabs.stream().map(t -> t.id).toList();
    }

    /** The tab of a file, or null. */
    Tab find(String id) {
        return tabs.stream().filter(t -> t.id.equals(id)).findFirst().orElse(null);
    }

    /** The tab of a file, which is made at the end when there is none. */
    Tab of(String id) {
        Tab tab = find(id);
        if (tab == null) {
            tab = new Tab(id);
            tabs.add(tab);
        }
        return tab;
    }

    void remove(String id) {
        tabs.removeIf(t -> t.id.equals(id));
    }

    /** Another name for a tab, which must be read from its file again; null closes it. */
    void rename(String id, String now) {
        int at = ids().indexOf(id);
        if (at >= 0 && !id.equals(now)) {
            if (now == null || find(now) != null) {
                tabs.remove(at);
            } else {
                tabs.set(at, new Tab(now));
            }
        }
    }

    void clear() {
        tabs.clear();
    }

    /** The file so many tabs further, round the ends; null when there is no other. */
    String next(String id, int step) {
        if (tabs.isEmpty()) {
            return null;
        }
        int at = ids().indexOf(id);
        String next = tabs.get(at < 0 ? 0 : Math.floorMod(at + step, tabs.size())).id;
        return next.equals(id) ? null : next;
    }
}
