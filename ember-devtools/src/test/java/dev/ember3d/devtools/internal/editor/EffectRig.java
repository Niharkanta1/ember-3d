package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.EffectPreview;
import dev.ember3d.particles.internal.EffectHost;
import dev.ember3d.particles.internal.ParticlePool;
import dev.ember3d.render.DecalStyle;
import java.lang.reflect.Proxy;
import java.util.List;

/** The game's particles without a game (F3-122): every texture, sound, model and material is there. */
final class EffectRig implements EffectHost {

    final ParticlePool pool = new ParticlePool();
    private final World world = new World(false);

    EffectRig() {
        GdxNativesLoader.load();
        pool.bind((Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "contains" -> !((String) args[0]).startsWith("effect.");
                    case "isLoaded" -> false;
                    case "type" -> ((String) args[0]).substring(0, ((String) args[0]).indexOf('.'));
                    case "ids" -> List.of();
                    case "generation" -> 0;
                    default -> throw new UnsupportedOperationException(method.getName());
                }), false);
        pool.playing().host(this);
        pool.setSeed(7);
    }

    /** What the game's reader says of a file; null when it is right. */
    String problem(boolean trail, JsonValue content) {
        try {
            preview().show(trail ? "trail.test" : "effect.test", trail, content);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    EffectPreview preview() {
        return pool.preview();
    }

    @Override
    public World world() {
        return world;
    }

    @Override
    public boolean lives(World other) {
        return other == world;
    }

    @Override
    public boolean hasGround() {
        return true;
    }

    @Override
    public float ground(float x, float z) {
        return 0f;
    }

    @Override
    public void sound(String id, float x, float y, float z, float volume) {
    }

    @Override
    public void decal(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
            float turn) {
    }

    static Vector3 at(float x, float y, float z) {
        return new Vector3(x, y, z);
    }
}
