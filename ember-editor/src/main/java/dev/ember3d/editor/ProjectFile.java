package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * A game's or demo's {@code project.json} (F3-102).
 *
 * @param folder the game's folder, absolute
 * @param name what the start page shows
 * @param core the Gradle path of its core module
 * @param project the class that implements {@code GameProject}
 * @param assets its assets folder, absolute
 */
record ProjectFile(Path folder, String name, String core, String project, Path assets) {

    static final String NAME = "project.json";
    static final int VERSION = 1;
    private static final List<String> KEYS = List.of("version", "name", "core", "project", "assets");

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
                folder.resolve(assets).normalize());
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

    /** Where the game's saves go while it runs in the editor: never the player's own folder. */
    Path saves() {
        return folder.resolve("build/editor/saves");
    }
}
