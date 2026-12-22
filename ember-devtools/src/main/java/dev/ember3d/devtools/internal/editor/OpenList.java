package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What the Open panel remembers of a project (F3-125): the files used last, and which groups are open. */
public final class OpenList {

    static final int RECENT = 8;
    /** The key of the group with the files used last. */
    static final String RECENT_KEY = "Recent";
    private static final Set<String> OPEN_AT_FIRST = Set.of(RECENT_KEY, OpenTree.Kind.MAP.title,
            OpenTree.Kind.PREFAB.title);

    private final List<String> recent = new ArrayList<>();
    private final Set<String> toggled = new TreeSet<>();
    private boolean byName = true;
    private boolean playsStart;
    private final Runnable changed;

    /** @param changed runs after each change, to keep it */
    public OpenList(Runnable changed) {
        this.changed = changed;
    }

    /** @param toggled the groups that are not as they are at first */
    public OpenList(List<String> recent, Collection<String> toggled, boolean byName, boolean playsStart,
            Runnable changed) {
        this(changed);
        recent.stream().distinct().limit(RECENT).forEach(this.recent::add);
        this.toggled.addAll(toggled);
        this.byName = byName;
        this.playsStart = playsStart;
    }

    /** The files used last, the last one first. Some may be gone. */
    public List<String> recent() {
        return List.copyOf(recent);
    }

    public List<String> toggled() {
        return List.copyOf(toggled);
    }

    public boolean byName() {
        return byName;
    }

    void byName(boolean on) {
        byName = on;
        changed.run();
    }

    /** Whether playing always begins with the start map (F3-108). */
    public boolean playsStart() {
        return playsStart;
    }

    public void playsStart(boolean on) {
        playsStart = on;
        changed.run();
    }

    /** A file is shown. */
    void used(String id) {
        if (!recent.isEmpty() && recent.get(0).equals(id)) {
            return;
        }
        recent.remove(id);
        recent.add(0, id);
        if (recent.size() > RECENT) {
            recent.remove(RECENT);
        }
        changed.run();
    }

    boolean isOpen(String group) {
        return OPEN_AT_FIRST.contains(group) != toggled.contains(group);
    }

    void setOpen(String group, boolean open) {
        if (isOpen(group) != open) {
            if (!toggled.remove(group)) {
                toggled.add(group);
            }
            changed.run();
        }
    }
}
