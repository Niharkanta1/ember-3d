package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A game's or demo's {@code project.json} (F3-102).
 *
 * @param folder the game's folder, absolute
 * @param name what the start page shows
 * @param core the Gradle path of its core module
 * @param project the class that implements {@code GameProject}
 * @param assets its assets folder, absolute
 * @param startMap the ID of the map it opens with when nothing else was open (F3-125); null for none
 */
record ProjectFile(Path folder, String name, String core, String project, Path assets, String startMap) {

    static final String NAME = "project.json";
    static final int VERSION = 1;
    private static final Pattern START_MAP = Pattern.compile("\"startMap\"\\s*:\\s*\"[^\"]*\"");
    private static final List<String> KEYS = List.of("version", "name", "core", "project", "assets", "startMap");

    /** @throws IOException naming the file and what is wrong with it */
    static ProjectFile read(Path folder) throws IOException {
        Path file = folder.resolve(NAME);
        JsonValue json;
        try {
            json = new JsonReader().parse(Files.readString(file));
        } catch (RuntimeException e) {
            throw new IOException(file + " is not JSON: " + e.getMessage(), e);
        }
        if (json == null || !json.isObject()) {
            throw new IOException(file + " must hold an object with " + String.join(", ", KEYS));
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!KEYS.contains(v.name)) {
                throw new IOException(file + ": unknown key \"" + v.name + "\" (known: "
                        + String.join(", ", KEYS) + ")");
            }
        }
        JsonValue version = json.get("version");
        if (version == null || !version.isLong() || version.asLong() != VERSION) {
            throw new IOException(file + ": \"version\" must be " + VERSION);
        }
        String core = text(file, json, "core");
        if (!core.matches("(:[A-Za-z0-9._-]+)+")) {
            throw new IOException(file
                    + ": \"core\" must be a Gradle path such as \":games:my-game:core\" (was \"" + core
                    + "\")");
        }
        String assets = json.has("assets") ? text(file, json, "assets") : "core/assets";
        return new ProjectFile(folder, text(file, json, "name"), core, text(file, json, "project"),
                folder.resolve(assets).normalize(), json.has("startMap") ? text(file, json, "startMap") : null);
    }

    /** Writes another start map into the file, and nothing else. Returns what the file holds then. */
    ProjectFile withStartMap(String map) throws IOException {
        Path file = folder.resolve(NAME);
        String text = Files.readString(file);
        String entry = "\"startMap\": \"" + map.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        Matcher old = START_MAP.matcher(text);
        if (old.find()) {
            text = text.substring(0, old.start()) + entry + text.substring(old.end());
        } else {
            int end = text.lastIndexOf('}');
            String line = text.contains("\r\n") ? "\r\n" : "\n";
            text = text.substring(0, end).stripTrailing() + "," + line + "  " + entry + line + text.substring(end);
        }
        Path part = file.resolveSibling(NAME + ".part");
        Files.writeString(part, text);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        return read(folder);
    }

    /** The folder of its Android app, or null if it has none (F3-108). */
    Path android() {
        Path android = folder.resolve("android");
        return Files.isRegularFile(android.resolve("build.gradle")) ? android : null;
    }

    /** The Gradle path of the Android app, which stands beside the core. */
    String androidPath() {
        return core.substring(0, core.lastIndexOf(':')) + ":android";
    }

    /** Whether it is one of the games, not a demo. */
    boolean isGame() {
        return folder.getParent() != null && folder.getParent().endsWith("games");
    }

    private static String text(Path file, JsonValue json, String key) throws IOException {
        JsonValue v = json.get(key);
        if (v == null || !v.isString() || v.asString().isBlank()) {
            throw new IOException(file + ": \"" + key + "\" must be a text");
        }
        return v.asString();
    }

    /** The folder's name, which {@code -Pgame=} takes. */
    String id() {
        return folder.getFileName().toString();
    }

    /** Written by the Gradle task {@code editorProject}. */
    Path classpathFile() {
        return folder.resolve("core/build/editor/classpath.json");
    }

    /** Where saves of the copy that is edited go; it plays nothing, but it writes settings when it ends (F3-108). */
    Path sceneSaves() {
        return folder.resolve("build/editor/scene-saves");
    }

    /** Where the game's saves go while it runs in the editor: never the player's own folder. */
    Path saves() {
        return folder.resolve("build/editor/saves");
    }
}
