package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.QualityTier;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Directions and a stage with files for the environment's tests. */
public final class EnvironmentTestSupport {

    private EnvironmentTestSupport() {
    }

    /** From the world to a sun standing at these angles. */
    static Vector3 toSun(float yaw, float pitch) {
        return new Vector3(EnvironmentFile.falling(yaw, pitch)).scl(-1f);
    }

    /** A stage with the files it is given; shaders are the engine's own and those given here. */
    public static final class Files {
        private final Map<String, JsonValue> files = new LinkedHashMap<>();
        int generation;
        boolean devMode = true;
        final Lighting lighting = new Lighting();
        final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, true);
        public final EnvironmentStage stage = new EnvironmentStage(lighting, new Color(Color.SKY), this::assets,
                () -> devMode);

        public Files() {
            library.bind(assets());
            stage.setPostShaders(library::postShader, QualityTier.LOW_POLY);
        }

        /** {@code '} stands for a quotation mark. */
        public Files file(String id, String text) {
            files.put(id, json(text));
            return this;
        }

        static JsonValue json(String text) {
            return new JsonReader().parse(text.replace('\'', '"'));
        }

        Files shader(String id, String params) {
            file(id, "{ 'version': 1, 'vertex': 'ember/post.vert', 'fragment': 'ember/fade.frag', "
                    + "'features': ['post'], 'params': {" + params + "}, 'tiers': ['LOW_POLY'] }");
            return this;
        }

        private Assets assets;

        public Assets assets() {
            if (assets == null) {
                assets = make();
            }
            return assets;
        }

        private Assets make() {
            return (Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "get" -> files.get((String) args[0]);
                        case "contains", "isLoaded" -> files.containsKey((String) args[0]);
                        case "type" -> !files.containsKey((String) args[0]) ? null
                                : ((String) args[0]).startsWith("env.") ? "environment" : "shader";
                        case "ids" -> List.copyOf(files.keySet());
                        case "path" -> args[0];
                        case "generation" -> generation;
                        case "unloads" -> 0;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }

        /** One frame, as the renderer runs it; what is drawn. */
        public float[] frame(float delta) {
            stage.advance(delta);
            stage.resolve(null, null);
            float[] v = stage.look.v.clone();
            stage.endFrame();
            return v;
        }

        public float fogStart() {
            return frame(0f)[EnvironmentStage.FOG_START];
        }

        /** The effects of the last frame, such as {@code "ember.glow ember.fade"}. */
        String effects() {
            StringBuilder out = new StringBuilder();
            for (PostEffect e : stage.effects()) {
                out.append(out.length() == 0 ? "" : " ").append(e.shader());
            }
            return out.toString();
        }

        float value(int effect, String name) {
            return stage.effects().get(effect).getFloat(name);
        }
    }
}
