package dev.ember3d.particles.internal;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DecalStyle;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A pool with effect files written in a test, and the game around it. */
final class TestEffects implements EffectHost {

    final Map<String, JsonValue> files = new LinkedHashMap<>();
    final ParticlePool pool = new ParticlePool();
    final List<String> happened = new ArrayList<>();
    final List<Vector3> decals = new ArrayList<>();
    final Set<World> living = new HashSet<>();
    World world = new World(false);
    float ground = Float.NaN;
    int generation;

    TestEffects() {
        GdxNativesLoader.load();   // for cameras
        living.add(world);
        pool.bind((Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> files.get((String) args[0]);
                    case "contains" -> files.containsKey((String) args[0]) || ((String) args[0]).startsWith("texture.")
                            || ((String) args[0]).startsWith("sfx.");
                    case "isLoaded" -> files.containsKey((String) args[0]);
                    case "type" -> ((String) args[0]).substring(0, ((String) args[0]).indexOf('.'))
                            .replace("sfx", "sound");
                    case "ids" -> List.copyOf(files.keySet());
                    case "path" -> args[0];
                    case "generation" -> generation;
                    default -> throw new UnsupportedOperationException(method.getName());
                }), false);
        pool.playing().host(this);
        pool.setSeed(7);
    }

    static JsonValue parse(String text) {
        return new JsonReader().parse(text);
    }

    /** An effect with these emitters. */
    TestEffects file(String id, String emitters) {
        return whole(id, "{ \"version\": 2, \"emitters\": [ " + emitters + " ] }");
    }

    TestEffects whole(String id, String text) {
        files.put(id, parse(text));
        generation++;
        return this;
    }

    void run(int frames) {
        for (int i = 0; i < frames; i++) {
            pool.playing().update(1f / 60f);
        }
    }

    Cloud cloud(int handle, int emitter) {
        return pool.playing().cloudOf(handle, emitter);
    }

    static Vector3 at(Cloud c, int i) {
        return new Vector3(c.position[i * 3], c.position[i * 3 + 1], c.position[i * 3 + 2]);
    }

    static Vector3 speed(Cloud c, int i) {
        return new Vector3(c.velocity[i * 3], c.velocity[i * 3 + 1], c.velocity[i * 3 + 2]);
    }

    @Override
    public World world() {
        return world;
    }

    @Override
    public boolean lives(World world) {
        return living.contains(world);
    }

    @Override
    public boolean hasGround() {
        return !Float.isNaN(ground);
    }

    @Override
    public float ground(float x, float z) {
        return ground;
    }

    @Override
    public void sound(String id, float x, float y, float z, float volume) {
        happened.add(id + " " + volume);
    }

    @Override
    public void decal(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
            float turn) {
        happened.add(style.texture + " " + normalX + " " + normalY + " " + normalZ);
        decals.add(new Vector3(x, y, z));
    }
}
