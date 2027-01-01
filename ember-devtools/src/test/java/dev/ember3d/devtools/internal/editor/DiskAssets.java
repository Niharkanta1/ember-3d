package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The JSON and binary assets of a folder with a manifest, read as they are when they are asked for. */
final class DiskAssets {

    private DiskAssets() {
    }

    static Assets of(Path dir) {
        Map<String, JsonValue> entries = new LinkedHashMap<>();
        for (JsonValue v = json(dir.resolve("manifest.json")).get("assets").child; v != null; v = v.next) {
            entries.put(v.getString("id"), v);
        }
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "contains", "isLoaded" -> entries.containsKey((String) args[0]);
                    case "type" -> entries.containsKey((String) args[0]) ? entries.get((String) args[0])
                            .getString("type") : null;
                    case "path" -> entries.get((String) args[0]).getString("path");
                    case "groups" -> List.of(entries.get((String) args[0]).getString("group"));
                    case "ids" -> List.copyOf(entries.keySet());
                    case "generation", "unloads" -> 0;
                    case "get" -> {
                        Path file = dir.resolve(entries.get((String) args[0]).getString("path"));
                        yield args[1] == JsonValue.class ? json(file) : bytes(file);
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static JsonValue json(Path file) {
        return new JsonReader().parse(new String(bytes(file), java.nio.charset.StandardCharsets.UTF_8));
    }

    private static byte[] bytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
