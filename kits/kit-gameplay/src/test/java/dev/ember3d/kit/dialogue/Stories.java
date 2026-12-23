package dev.ember3d.kit.dialogue;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** Assets that are only compiled stories of the test resources. */
final class Stories {

    final Map<String, JsonValue> json = new TreeMap<>();
    final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "contains", "isLoaded" -> json.containsKey((String) args[0]);
                case "path" -> args[0] + ".json";
                case "get" -> {
                    if (!json.containsKey((String) args[0])) {
                        throw new IllegalArgumentException("Unknown asset " + args[0]);
                    }
                    yield json.get((String) args[0]);
                }
                default -> throw new UnsupportedOperationException(method.getName());
            });

    Stories put(String id, String file) {
        json.put(id, read(file));
        return this;
    }

    static JsonValue read(String file) {
        try (InputStream in = Stories.class.getResourceAsStream("/ink/" + file)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return new JsonReader().parse(text.startsWith("\uFEFF") ? text.substring(1) : text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
