package dev.ember3d.animation.internal;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Clip;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Model;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * The animated entities of one world (F3-068). The fixed step and the drawing share it: both find it by the world,
 * which keeps it as long as it lives. One thread.
 */
public final class Characters {

    private static final Log LOG = Log.get("animation");
    private static final Map<World, Characters> WORLDS = new WeakHashMap<>();

    final EventBus events;
    final ClipFiles files;
    final Playback.Scratch scratch = new Playback.Scratch();
    final Playback.Scratch layerScratch = new Playback.Scratch();
    private final Assets assets;
    private final IntMap<Animated> characters = new IntMap<>();
    private final ObjectSet<String> reported = new ObjectSet<>();

    private Characters(Assets assets, EventBus events) {
        this.assets = assets;
        this.events = Objects.requireNonNull(events, "events");
        files = new ClipFiles(assets);
    }

    /** The world's characters; {@code assets} may be null where there are no clip files. */
    public static Characters of(World world, Assets assets, EventBus events) {
        Characters c = WORLDS.get(world);
        if (c == null) {
            c = new Characters(assets, events);
            WORLDS.put(world, c);
        }
        return c;
    }

    /** A game has ended: lets go of its assets, which the map would hold until it is used again. */
    public static void forget(Assets assets) {
        WORLDS.values().removeIf(c -> c.assets == assets);
    }

    /** One fixed step of an entity with {@link RootMotion}. */
    public void step(World world, int entity, float delta) {
        Animator a = world.get(entity, Animator.class);
        RootMotion motion = world.get(entity, RootMotion.class);
        String asset = world.get(entity, Model.class).asset;
        ClipSet set = assets == null || asset == null ? null : ClipSet.ofAsset(assets, asset);
        if (set == null || !set.posable()) {
            motion.active = false;
            return;
        }
        step(world, entity, a, motion, set, asset, delta);
    }

    void step(World world, int entity, Animator a, RootMotion motion, ClipSet set, String asset, float delta) {
        Animated c = character(entity);
        c.fixed = true;
        c.bind(set, asset, a, false);
        c.update(world, a, world.get(entity, AnimationLayer.class), motion, delta);
        Transform t = world.get(entity, Transform.class);
        c.writeMotion(motion, t == null ? Vector3.Zero : t.scale);
    }

    Animated character(int entity) {
        Animated c = characters.get(entity);
        if (c == null) {
            c = new Animated(this, entity);
            characters.put(entity, c);
        }
        return c;
    }

    /** Drops dead entities and those that lost their {@link Animator}. */
    void prune(World world) {
        IntMap.Keys keys = characters.keys();
        while (keys.hasNext) {
            int entity = keys.next();
            if (!world.isAlive(entity) || !world.has(entity, Animator.class)) {
                keys.remove();
            }
        }
    }

    int size() {
        return characters.size;
    }

    /** The clip of this name; null for a null name and for an unknown one, which is logged once. */
    Clip find(World world, int entity, String component, ClipSet set, String name) {
        if (name == null) {
            return null;
        }
        Clip clip = set.clip(name);
        if (clip == null) {
            report(world, entity, System.identityHashCode(set) + "/" + name, component,
                    "the model has no clip '" + name + "' (clips: " + names(set) + ")");
        }
        return clip;
    }

    /** Logs a problem of a component once for its {@code key}. */
    void report(World world, int entity, String key, String component, String problem) {
        if (reported.add(key)) {
            String name = world.name(entity);
            LOG.warn(component + " on entity " + entity + (name == null ? "" : " ('" + name + "')") + ": " + problem);
        }
    }

    private static String names(ClipSet set) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String name : set.clipNames()) {
            if (n == 12) {
                return b.append(", ... ").append(set.clipCount()).append(" in all").toString();
            }
            b.append(n++ > 0 ? ", " : "").append(name);
        }
        return n == 0 ? "none" : b.toString();
    }

    static String bones(ClipSet set) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < set.nodes && i < 60; i++) {
            b.append(i > 0 ? ", " : "").append(set.nodeName(i));
        }
        return b.toString();
    }
}
