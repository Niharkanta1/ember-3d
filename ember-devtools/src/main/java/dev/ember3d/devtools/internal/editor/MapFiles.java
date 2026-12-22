package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;

/** The layout and the place of map files (F3-058); {@link PrefabFiles} writes them. */
final class MapFiles {

    static final String FOLDER = "maps/";
    static final String ENDING = ".map.json";

    private MapFiles() {
    }

    /** A map as text: one object per line where it fits, otherwise {@code set} and {@code properties} on their own. */
    static String text(JsonValue map) {
        StringBuilder out = new StringBuilder("{");
        for (JsonValue v = map.child; v != null; v = v.next) {
            out.append("\n  ").append(PrefabFiles.quoted(v.name)).append(": ");
            if ((v.name.equals("objects") || v.name.equals(MapDocument.TILES)) && v.child != null) {
                out.append('[');
                for (JsonValue object = v.child; object != null; object = object.next) {
                    object(out, object);
                }
                out.append("\n  ]");
            } else {
                out.append(PrefabFiles.inline(v));
            }
            out.append(v.next == null ? "" : ",");
        }
        return out.append("\n}\n").toString();
    }

    private static void object(StringBuilder out, JsonValue object) {
        String end = object.next == null ? "" : ",";
        String line = PrefabFiles.inline(object);
        if (4 + line.length() + end.length() <= PrefabFiles.WIDTH) {
            out.append("\n    ").append(line).append(end);
            return;
        }
        out.append("\n    {");
        boolean first = true;
        for (JsonValue v = object.child; v != null; v = v.next) {
            boolean own = v.name.equals("set") || v.name.equals("properties");
            out.append(own && !first ? "\n      " : " ").append(PrefabFiles.quoted(v.name)).append(": ")
                    .append(PrefabFiles.inline(v)).append(v.next == null ? " }" : ",");
            first = false;
        }
        out.append(end);
    }
}
