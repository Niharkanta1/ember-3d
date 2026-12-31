package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes prefabs and maps into a game's assets folder (F3-056, F3-058): the file, and for a new one one line of the
 * manifest. Other files are never touched. Dev builds only.
 */
final class PrefabFiles {

    static final String FOLDER = "prefabs/";
    /** The group of the manifest that is always loaded. */
    static final String GLOBAL = "global";
    static final int WIDTH = 120;

    private PrefabFiles() {
    }

    // ---- Layout ----

    /** A prefab as text: one component per line where it fits, otherwise its fields wrapped. */
    static String text(JsonValue prefab) {
        StringBuilder out = new StringBuilder("{\n \"version\": ").append(prefab.getInt("version"))
                .append(",\n \"components\": {");
        for (JsonValue c = prefab.get("components").child; c != null; c = c.next) {
            out.append("\n  ").append(quoted(c.name)).append(": ");
            String end = c.next == null ? "" : ",";
            String line = inline(c);
            if (4 + c.name.length() + 2 + line.length() + end.length() <= WIDTH || !c.isObject() || c.child == null) {
                out.append(line);
            } else {
                out.append("{\n   ");
                int column = 3;
                for (JsonValue f = c.child; f != null; f = f.next) {
                    String field = quoted(f.name) + ": " + inline(f) + (f.next == null ? "" : ",");
                    if (column > 3 && column + 1 + field.length() > WIDTH) {
                        out.append("\n   ");
                        column = 3;
                    } else if (column > 3) {
                        out.append(' ');
                        column++;
                    }
                    out.append(field);
                    column += field.length();
                }
                out.append("\n  }");
            }
            out.append(end);
        }
        out.append(prefab.get("components").child == null ? "}" : "\n }");
        JsonValue children = MapDocument.value(prefab, "children");
        if (children != null && children.child != null) {
            out.append(",\n \"children\": ").append(wrapped(children, 1, 13));
        }
        return out.append("\n}\n").toString();
    }

    /** A value on one line where it fits, otherwise its parts on lines of their own (a prefab's children, F3-105). */
    static String wrapped(JsonValue v, int indent, int column) {
        String line = inline(v);
        if (v.child == null || column + line.length() + 1 <= WIDTH && !(v.isArray() && v.child.isObject())) {
            return line;
        }
        StringBuilder out = new StringBuilder(v.isObject() ? "{" : "[");
        String space = " ".repeat(indent + 1);
        for (JsonValue item = v.child; item != null; item = item.next) {
            String key = v.isObject() ? quoted(item.name) + ": " : "";
            out.append('\n').append(space).append(key)
                    .append(wrapped(item, indent + 1, indent + 1 + key.length())).append(item.next == null ? "" : ",");
        }
        return out.append('\n').append(" ".repeat(indent)).append(v.isObject() ? "}" : "]").toString();
    }

    /** A value on one line. */
    static String inline(JsonValue v) {
        if (v.isObject() || v.isArray()) {
            if (v.child == null) {
                return v.isObject() ? "{}" : "[]";
            }
            StringBuilder out = new StringBuilder(v.isObject() ? "{ " : "[");
            for (JsonValue item = v.child; item != null; item = item.next) {
                if (v.isObject()) {
                    out.append(quoted(item.name)).append(": ");
                }
                out.append(inline(item)).append(item.next == null ? "" : ", ");
            }
            return out.append(v.isObject() ? " }" : "]").toString();
        } else if (v.isString()) {
            return quoted(v.asString());
        } else if (v.isLong()) {
            return Long.toString(v.asLong());
        } else if (v.isDouble()) {
            return number(v.asDouble());
        } else if (v.isBoolean()) {
            return Boolean.toString(v.asBoolean());
        }
        return "null";
    }

    /** The shortest text that reads back as the same float, or as the same double when no float is equal. */
    private static String number(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString((long) d);   // also turns -0 into 0
        }
        return (float) d == d ? Float.toString((float) d) : Double.toString(d);
    }

    /** About how much memory a value takes. */
    static long bytes(JsonValue v) {
        long out = 80 + (v.isString() ? 2L * v.asString().length() : 0);
        for (JsonValue item = v.child; item != null; item = item.next) {
            out += bytes(item);
        }
        return out;
    }

    static String quoted(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> out.append(c < 0x20 ? String.format("\\u%04x", (int) c) : String.valueOf(c));
            }
        }
        return out.append('"').toString();
    }

    // ---- Files ----

    /** The file's text, or null when there is no such file. */
    static String read(Path assetsDir, String path) throws IOException {
        Path file = inside(assetsDir, path);
        return Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
    }

    /** Writes a prefab file; see {@link #save(Path, String, String)}. */
    static String save(Path assetsDir, String path, JsonValue prefab) throws IOException {
        return save(assetsDir, path, text(prefab));
    }

    /**
     * Writes a file with the line endings it had, and returns the text written. A file that has this text already is
     * not touched.
     */
    static String save(Path assetsDir, String path, String text) throws IOException {
        String old = read(assetsDir, path);
        if (old != null && old.contains("\r\n")) {
            text = text.replace("\n", "\r\n");
        }
        if (!text.equals(old)) {
            SafeWrite.write(inside(assetsDir, path), text);
        }
        return text;
    }

    /** The bytes of a file, or null when there is none. */
    static byte[] readBytes(Path assetsDir, String path) throws IOException {
        Path file = inside(assetsDir, path);
        return Files.exists(file) ? Files.readAllBytes(file) : null;
    }

    static void saveBytes(Path assetsDir, String path, byte[] bytes) throws IOException {
        SafeWrite.write(inside(assetsDir, path), bytes);
    }

    static Path inside(Path assetsDir, String path) throws IOException {
        Path root = assetsDir.toAbsolutePath().normalize();
        Path file = root.resolve(path).normalize();
        if (!file.startsWith(root) || file.equals(root)) {
            throw new IOException(path + " is outside the assets folder");
        }
        return file;
    }

    /** Why a new prefab cannot have this name, or null when it can. */
    static String problem(Path assetsDir, String name) {
        return problem(assetsDir, name, FOLDER, ".json");
    }

    /** Why a new file cannot have this name, or null when it can. */
    static String problem(Path assetsDir, String name, String folder, String ending) {
        if (name.isEmpty()) {
            return "Type a name";
        }
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]*") || name.endsWith(".")) {
            return "Use letters, digits, - _ and .";
        }
        if (assetsDir != null && Files.exists(assetsDir.resolve(folder + name + ending))) {
            return folder + name + ending + " exists already";
        }
        return null;
    }

    /** Adds a prefab entry; see {@link #addToManifest(Path, String, String, String, String)}. */
    static void addToManifest(Path assetsDir, String manifest, String id, String path) throws IOException {
        addToManifest(assetsDir, manifest, id, path, "prefab");
    }

    /**
     * Adds an entry as one line after the last entry; the rest of the manifest keeps its text. Does nothing when
     * the manifest has this ID with this path already.
     *
     * @throws IOException if the manifest cannot be read or written, has the ID for something else, or has a layout
     *                     this cannot extend; then it is not changed
     */
    static void addToManifest(Path assetsDir, String manifest, String id, String path, String type)
            throws IOException {
        addToManifest(assetsDir, manifest, id, path, type, GLOBAL);
    }

    static void addToManifest(Path assetsDir, String manifest, String id, String path, String type, String group)
            throws IOException {
        Path file = inside(assetsDir, manifest);
        String text = Files.readString(file, StandardCharsets.UTF_8);
        String changed = withEntry(text, manifest, id, path, type, group);
        if (!changed.equals(text)) {
            SafeWrite.write(file, changed);
        }
    }

    /** The manifest's text with an entry more, or the same text when it has it. */
    static String withEntry(String text, String manifest, String id, String path, String type) throws IOException {
        return withEntry(text, manifest, id, path, type, GLOBAL);
    }

    static String withEntry(String text, String manifest, String id, String path, String type, String group)
            throws IOException {
        JsonValue old = entries(text, manifest);
        for (JsonValue e = old.child; e != null; e = e.next) {
            if (id.equals(e.getString("id", null))) {
                if (path.equals(e.getString("path", null))) {
                    return text;
                }
                throw new IOException(manifest + " has another entry with the ID " + id);
            }
        }
        String changed = inserted(text, id, path, type, group);
        if (changed == null || !onlyAdded(old, changed, manifest, id)) {
            throw new IOException("Cannot add a line to " + manifest + "; add this entry by hand: "
                    + entry(id, path, type, group, ""));
        }
        return changed;
    }

    private static JsonValue entries(String text, String manifest) throws IOException {
        JsonValue assets;
        try {
            assets = new JsonReader().parse(text).get("assets");
        } catch (RuntimeException e) {
            throw new IOException(manifest + " cannot be read: " + e.getMessage(), e);
        }
        if (assets == null || !assets.isArray()) {
            throw new IOException(manifest + " has no \"assets\" list");
        }
        return assets;
    }

    private static String entry(String id, String path, String type, String group, String space) {
        return "{" + space + "\"id\": " + quoted(id) + ", \"path\": " + quoted(path)
                + ", \"type\": " + quoted(type) + ", \"group\": " + quoted(group) + space + "}";
    }

    private static String inserted(String text, String id, String path, String type, String group) {
        String nl = text.contains("\r\n") ? "\r\n" : "\n";
        int end = text.lastIndexOf(']');
        int last = end - 1;
        while (last >= 0 && Character.isWhitespace(text.charAt(last))) {
            last--;
        }
        if (last < 0) {
            return null;
        }
        if (text.charAt(last) == '[') {
            return text.substring(0, last + 1) + nl + "  " + entry(id, path, type, group, "") + nl
                    + text.substring(end);
        }
        if (text.charAt(last) != '}') {
            return null;
        }
        int line = text.lastIndexOf('\n', last) + 1;
        int first = line;
        while (Character.isWhitespace(text.charAt(first))) {
            first++;
        }
        String space = text.startsWith("{ \"", first) ? " " : "";
        return text.substring(0, last + 1) + "," + nl + text.substring(line, first)
                + entry(id, path, type, group, space) + text.substring(last + 1);
    }

    /** Reads the new text back: the old entries, unchanged, and the new one. */
    private static boolean onlyAdded(JsonValue old, String changed, String manifest, String id) throws IOException {
        JsonValue now = entries(changed, manifest);
        if (now.size != old.size + 1) {
            return false;
        }
        JsonValue b = now.child;
        for (JsonValue a = old.child; a != null; a = a.next, b = b.next) {
            if (!a.toJson(JsonWriter.OutputType.json).equals(b.toJson(JsonWriter.OutputType.json))) {
                return false;
            }
        }
        return id.equals(b.getString("id"));
    }
}
