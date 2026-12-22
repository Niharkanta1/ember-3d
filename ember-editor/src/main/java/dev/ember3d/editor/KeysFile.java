package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.editor.Commands;
import dev.ember3d.devtools.internal.editor.Key;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The keys that the user has changed (F3-118): {@code { "version": 1, "keys": { "edit.redo": ["Ctrl+Shift+Z"] } }}. An
 * empty list takes a command's keys away.
 */
final class KeysFile {

    private static final Log LOG = Log.get("editor");

    private final Path file;

    KeysFile(Path file) {
        this.file = file;
    }

    /** Gives the commands the user's keys; what cannot be used is left out with a warning. */
    void readInto(Commands commands) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Map<String, List<Key>> changes = new TreeMap<>();
        try {
            JsonValue json = new JsonReader().parse(Files.readString(file));
            JsonValue all = json == null ? null : json.get("keys");
            if (all == null || !all.isObject()) {
                SetAside.broken(file, "it has no \"keys\" object");
                return;
            }
            for (JsonValue v = all.child; v != null; v = v.next) {
                List<Key> keys = new ArrayList<>();
                try {
                    for (String text : v.isArray() ? v.asStringArray() : new String[] {v.asString()}) {
                        keys.add(Key.parse(text));
                    }
                    changes.put(v.name, keys);
                } catch (RuntimeException e) {
                    LOG.warn(file.getFileName() + ": " + v.name + ": " + e.getMessage() + "; it is left out");
                }
            }
        } catch (IOException | RuntimeException e) {
            SetAside.broken(file, e.getMessage());
            return;
        }
        for (String problem : commands.changeAll(changes)) {
            LOG.warn(file.getFileName() + ": " + problem + "; it is left out");
        }
    }

    void write(Commands commands) {
        JsonValue json = new JsonValue(JsonValue.ValueType.object);
        json.addChild("version", new JsonValue(1));
        JsonValue all = new JsonValue(JsonValue.ValueType.object);
        commands.changes().forEach((id, keys) -> {
            JsonValue list = new JsonValue(JsonValue.ValueType.array);
            keys.forEach(key -> list.addChild(new JsonValue(key.toString())));
            all.addChild(id, list);
        });
        json.addChild("keys", all);
        SetAside.write(file, json.prettyPrint(JsonWriter.OutputType.json, 80));
    }
}
