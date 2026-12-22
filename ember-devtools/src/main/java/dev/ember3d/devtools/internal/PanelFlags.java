package dev.ember3d.devtools.internal;

import imgui.type.ImBoolean;
import java.util.LinkedHashMap;
import java.util.Map;

/** Which panels are open, by name. The editor program keeps one over all games and runs (F3-118). */
public final class PanelFlags {

    private final Map<String, ImBoolean> flags = new LinkedHashMap<>();

    /** The flag of a panel, which is set to {@code open} when it is new. */
    public ImBoolean of(String panel, boolean open) {
        return flags.computeIfAbsent(panel, p -> new ImBoolean(open));
    }

    /** Every flag, in the order they were first asked for. */
    public Map<String, ImBoolean> all() {
        return flags;
    }
}
