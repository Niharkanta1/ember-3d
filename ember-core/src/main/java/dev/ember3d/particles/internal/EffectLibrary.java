package dev.ember3d.particles.internal;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.particles.ParticleEffect;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Effects by name: those a game defines, those of its files ({@code *.effect.json}, read again after a change on disk)
 * and the engine's own (F3-074).
 */
final class EffectLibrary {

    /** The engine's effects. */
    static final List<String> BUILT_IN = List.of("ember.dust", "ember.leaves", "ember.rain", "ember.snow",
            "ember.fireflies");
    /** The asset type of effect files. */
    private static final String TYPE = "effect";
    private static final Log LOG = Log.get("particles");

    /** A file as it was last read. */
    private static final class Loaded {
        JsonValue source;
        ParticleEffect effect;
        EffectData data;          // of version 2 (F3-120)
        int generation;
    }

    private final Map<String, ParticleEffect> defined = new HashMap<>();
    private final Map<String, ParticleEffect> builtIn = new HashMap<>();
    private final Map<String, Loaded> files = new HashMap<>();
    /** Effects of one emitter, as {@link #data} gives them. */
    private final Map<ParticleEffect, EffectData> simple = new java.util.IdentityHashMap<>();
    private final Set<String> warned = new HashSet<>();
    private Assets assets;
    private boolean strict;

    /** {@code strict}: a file with problems throws when it is first used, as in dev runs. */
    void bind(Assets assets, boolean strict) {
        this.assets = assets;
        this.strict = strict;
        files.clear();
        simple.clear();
    }

    void define(String name, ParticleEffect effect) {
        if (BUILT_IN.contains(name)) {
            throw new IllegalArgumentException("'" + name + "' is an effect of the engine; use another name");
        }
        if (isFile(name)) {
            throw new IllegalArgumentException("'" + name + "' is an effect file (" + assets.path(name)
                    + "); use another name");
        }
        defined.put(name, effect);
    }

    /** The effect of that name, or null. A file that is not loaded is null too. */
    ParticleEffect get(String name) {
        ParticleEffect effect = defined.get(name);
        if (effect != null) {
            return effect;
        }
        effect = builtIn.get(name);
        if (effect != null) {
            return effect;
        }
        if (BUILT_IN.contains(name)) {
            effect = builtIn(name);
            builtIn.put(name, effect);
            return effect;
        }
        Loaded its = loaded(name);
        return its == null ? null : its.effect;
    }

    /** A whole effect (F3-120), of any version; null, said once, when there is none. */
    EffectData data(String name) {
        if (!defined.containsKey(name) && !BUILT_IN.contains(name)) {
            Loaded its = loaded(name);
            if (its != null && its.data != null) {
                return its.data;
            }
        }
        ParticleEffect effect = named(name);
        if (effect == null) {
            return null;
        }
        EffectData out = simple.get(effect);
        if (out == null) {
            ParticlePool.check(effect);
            out = EffectData.of(effect);
            simple.put(effect, out);
        }
        return out;
    }

    /** Whether a name is a file with several emitters. */
    boolean isWhole(String name) {
        if (name == null || defined.containsKey(name) || BUILT_IN.contains(name)) {
            return false;
        }
        Loaded its = loaded(name);
        return its != null && its.data != null;
    }

    /** As {@link #get}; says once why there is none. */
    ParticleEffect named(String name) {
        ParticleEffect effect = get(name);
        if (effect == null && warned.add(String.valueOf(name))) {
            if (isWhole(name)) {
                LOG.warn("The effect \"" + name + "\" (" + assets.path(name)
                        + ") has emitters of its own: play it with "
                        + "particles().play or an EffectSource");
            } else if (isFile(name)) {
                LOG.warn("The particle effect \"" + name + "\" (" + assets.path(name) + ") cannot be used: "
                        + (assets.isLoaded(name) ? "its file has problems" : "its asset group is not loaded"));
            } else {
                LOG.warn("Unknown particle effect \"" + name + "\"; there are: " + String.join(", ", names()));
            }
        }
        return effect;
    }

    private Set<String> names() {
        Set<String> names = new TreeSet<>(defined.keySet());
        names.addAll(BUILT_IN);
        if (assets != null) {
            for (String id : assets.ids()) {
                if (isFile(id)) {
                    names.add(id);
                }
            }
        }
        return names;
    }

    private boolean isFile(String name) {
        return name != null && assets != null && assets.contains(name) && TYPE.equals(assets.type(name));
    }

    private Loaded loaded(String name) {
        Loaded known = files.get(name);
        if (known != null && known.generation == assets.generation()) {
            return known;
        }
        if (!isFile(name) || !assets.isLoaded(name)) {
            files.remove(name);
            return null;
        }
        JsonValue source = assets.get(name, JsonValue.class);
        if (known == null) {
            known = new Loaded();
            files.put(name, known);
        }
        known.generation = assets.generation();
        if (known.source == source) {
            return known;
        }
        boolean first = known.source == null;
        known.source = source;
        List<String> problems = new ArrayList<>();
        EffectData data = EffectReader.is(source) ? EffectReader.read(source, problems) : null;
        ParticleEffect effect = EffectReader.is(source) ? null : EffectFile.read(source, problems);
        if (data != null) {
            for (EmitterData e : data.emitters) {
                named(e.texture, "texture", problems);
                named(e.model, "model", problems);
                named(e.material, "material", problems);
                named(e.shapeModel, "model", problems);
                for (EmitterData.Event event : new EmitterData.Event[] {e.birth, e.hit, e.death}) {
                    if (event != null) {
                        named(event.sound, "sound", problems);
                        named(event.decal == null ? null : event.decal.texture, "texture", problems);
                    }
                }
            }
        }
        if (effect != null && effect.texture != null && !effect.texture.equals(ParticlePool.LEAF)
                && !"texture".equals(assets.type(effect.texture))) {
            problems.add("\"texture\" names '" + effect.texture + "', which is no texture of the manifest");
        }
        if (problems.isEmpty()) {
            known.effect = effect;
            known.data = data;
            return known;
        }
        String message = "The effect '" + name + "' (" + assets.path(name) + ") has " + problems.size()
                + (problems.size() == 1 ? " problem" : " problems");
        if (first && strict) {
            files.remove(name);
            throw new IllegalStateException(message + ":\n  " + String.join("\n  ", problems));
        }
        LOG.error(message + (known.effect == null && known.data == null ? ":\n  " : "; what was read before stays:\n  ")
                + String.join("\n  ", problems));
        return known;
    }

    private void named(String id, String type, List<String> problems) {
        if (id != null && !id.equals(ParticlePool.LEAF) && !(assets.contains(id) && type.equals(assets.type(id)))) {
            problems.add("'" + id + "' is no " + type + " of the manifest");
        }
    }

    private static ParticleEffect builtIn(String name) {
        String path = "/ember/effects/" + name.substring("ember.".length()) + ".effect.json";
        try (InputStream in = EffectLibrary.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("The engine's effect file " + path + " is missing");
            }
            List<String> problems = new ArrayList<>();
            ParticleEffect effect = EffectFile.read(
                    new JsonReader().parse(new InputStreamReader(in, StandardCharsets.UTF_8)), problems);
            if (effect == null) {
                throw new IllegalStateException("The engine's effect file " + path + " is wrong: " + problems);
            }
            return effect;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read the engine's effect file " + path, e);
        }
    }
}
