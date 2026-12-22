package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Effects and trails that new ones can begin as (F3-122). They are copied into the game, with their pictures. */
final class ReadyEffects {

    /** @param desktop whether it is too much for a phone */
    record Ready(String title, String file, boolean trail, boolean desktop) {

        JsonValue content() {
            return EffectDocument.parse(new String(read(file + ending()), StandardCharsets.UTF_8));
        }

        private String ending() {
            return trail ? ".trail.json" : ".effect.json";
        }
    }

    static final List<Ready> ALL = List.of(
            new Ready("Fire", "fire", false, false), new Ready("Smoke", "smoke", false, false),
            new Ready("Sparks", "sparks", false, false), new Ready("Explosion", "explosion", false, false),
            new Ready("Muzzle flash", "muzzle-flash", false, false), new Ready("Magic", "magic", false, false),
            new Ready("Dust", "dust", false, false), new Ready("Waterfall", "waterfall", false, false),
            new Ready("Sword swing", "sword-swing", true, false),
            new Ready("Bullet trail", "bullet-trail", true, false),
            new Ready("Lightning", "lightning", true, false));

    private static final String PICTURE = "texture.fx-";

    private ReadyEffects() {
    }

    private static byte[] read(String name) {
        try (InputStream in = ReadyEffects.class.getResourceAsStream("/ember/editor/effects/" + name)) {
            if (in == null) {
                throw new IllegalStateException("No ready effect file " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + name, e);
        }
    }

    /** The IDs of our pictures that an effect names. */
    static List<String> pictures(JsonValue content) {
        List<String> out = new ArrayList<>();
        collect(content, out);
        return out;
    }

    private static void collect(JsonValue v, List<String> out) {
        for (JsonValue c = v.child; c != null; c = c.next) {
            if (c.isString() && c.asString().startsWith(PICTURE) && !out.contains(c.asString())) {
                out.add(c.asString());
            }
            collect(c, out);
        }
    }

    static byte[] picture(String id) {
        return read(id.substring("texture.".length()) + ".png");
    }

    /** Writes the pictures that an effect needs and the game does not have yet. */
    static void bring(JsonValue content, Assets assets, Path assetsDir, String manifest) throws IOException {
        for (String id : pictures(content)) {
            if (assets.contains(id)) {
                continue;
            }
            String path = "textures/" + id.substring("texture.".length()) + ".png";
            if (!Files.exists(assetsDir.resolve(path))) {
                PrefabFiles.saveBytes(assetsDir, path, picture(id));
            }
            PrefabFiles.addToManifest(assetsDir, manifest, id, path, "texture");
        }
    }
}
