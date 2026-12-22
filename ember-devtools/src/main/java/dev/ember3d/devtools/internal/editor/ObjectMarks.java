package dev.ember3d.devtools.internal.editor;

import java.util.List;

/** The names of a map's objects that are hidden or locked in the editor (F3-107), not in the map's file. */
public record ObjectMarks(List<String> hidden, List<String> locked) {

    public static final ObjectMarks NONE = new ObjectMarks(List.of(), List.of());

    public ObjectMarks {
        hidden = List.copyOf(hidden);
        locked = List.copyOf(locked);
    }
}
