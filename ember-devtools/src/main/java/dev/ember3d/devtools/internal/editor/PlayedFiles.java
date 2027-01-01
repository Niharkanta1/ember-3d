package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What a played game reads in place of the files on disk (F3-108): the open files as they are now. */
public final class PlayedFiles {

    private static final String PLAYER = "player";

    private PlayedFiles() {
    }

    /**
     * @param manifest the asset manifest, relative to {@code assetsDir}
     * @return the changed files by their path relative to {@code assetsDir}, with the manifest if it needs new entries
     */
    public static Map<String, byte[]> of(Path assetsDir, String manifest, List<Document<?>> unsaved)
            throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        String entries = null;
        for (Document<?> each : unsaved) {
            out.put(each.path, each.text().get().getBytes(StandardCharsets.UTF_8));
            for (Document.Part part : each.parts()) {
                out.put(part.path(), part.bytes());
                if (each.isAdded(part)) {
                    entries = PrefabFiles.withEntry(entries == null ? Files.readString(assetsDir.resolve(manifest))
                            : entries, manifest, part.id(), part.path(), part.type(), part.group());
                }
            }
            if (each.isNew) {
                entries = PrefabFiles.withEntry(entries == null ? Files.readString(assetsDir.resolve(manifest))
                        : entries, manifest, each.id(), each.path, each.type());
            }
        }
        if (entries != null) {
            out.put(manifest, entries.getBytes(StandardCharsets.UTF_8));
        }
        return out;
    }

    /** The path of an open file, also of one the game does not know yet; null when it is not open. */
    public static String path(List<Document<?>> open, String id) {
        return open.stream().filter(d -> d.id().equals(id)).map(d -> d.path).findFirst().orElse(null);
    }

    /**
     * Lets the player start elsewhere in a map, in {@code files} only.
     *
     * @param add whether a map that has no such place gets one, as most pieces of a land have none (F3-184)
     */
    public static void startAt(Path assetsDir, String path, Vector3 place, boolean add, Map<String, byte[]> files)
            throws IOException {
        byte[] now = files.get(path);
        JsonValue map = new JsonReader().parse(now == null ? Files.readString(assetsDir.resolve(path))
                : new String(now, StandardCharsets.UTF_8));
        JsonValue player = player(map);
        if (player == null && add) {
            player = new JsonReader().parse("{ \"name\": \"played from here\", \"spawn\": \"player\" }");
            if (!map.has("objects")) {
                map.addChild("objects", new JsonValue(JsonValue.ValueType.array));
            }
            map.get("objects").addChild(player);
        }
        if (player == null) {
            throw new IOException(path + " has no spawn point \"" + PLAYER + "\"");
        }
        for (String key : List.of("parent", "attached", "position")) {
            player.remove(key);
        }
        JsonValue position = new JsonValue(JsonValue.ValueType.array);
        position.addChild(new JsonValue(place.x));
        position.addChild(new JsonValue(place.y));
        position.addChild(new JsonValue(place.z));
        player.addChild("position", position);
        files.put(path, MapFiles.text(map).getBytes(StandardCharsets.UTF_8));
    }

    /** The object that says where the player starts, or null. */
    static JsonValue player(JsonValue map) {
        JsonValue objects = map.get("objects");
        for (JsonValue o = objects == null ? null : objects.child; o != null; o = o.next) {
            if (PLAYER.equals(o.getString("spawn", null))) {
                return o;
            }
        }
        return null;
    }
}
