package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.animation.AnimationFinished;
import dev.ember3d.animation.Animator;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Clip;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Model;
import dev.ember3d.render.internal.ModelAnimator;
import java.util.Objects;

/**
 * Plays {@link Animator}s (F3-026, F3-067) as the world pass's {@link ModelAnimator}: each frame it starts, fades and
 * mixes the clips the components ask for, writes the playback state back, moves the clocks and poses the characters
 * that are seen. Models the blender does not do go to the {@link ControllerPlayer}. Render thread; allocates only when
 * an entity is first seen or a clip cannot be found.
 */
public final class AnimationPlayer implements ModelAnimator {

    private static final Log LOG = Log.get("animation");
    /** A change of the pair that moves no more than this share of the pose needs no fade. */
    private static final float SMALL_CHANGE = 0.25f;

    /** What was applied to one entity. */
    private static final class State {
        Skeleton skeleton;
        Playback playback;
        String asset;
        String clip;
        String blendClip;
        boolean loop;
        int restarts;
    }

    private final EventBus events;
    private final ControllerPlayer controllers;
    private final IntMap<State> states = new IntMap<>();
    private final ObjectSet<String> reported = new ObjectSet<>();
    private final Playback.Scratch scratch = new Playback.Scratch();
    private World world;
    private float delta;

    public AnimationPlayer(EventBus events) {
        this.events = Objects.requireNonNull(events, "events");
        controllers = new ControllerPlayer(events);
    }

    @Override
    public void beginFrame(World world, float delta) {
        if (world != this.world) {
            states.clear();
            this.world = world;
        }
        this.delta = delta;
        controllers.beginFrame(world);
    }

    @Override
    public void animate(int entity, ModelInstance instance, AnimationController controller, boolean seen) {
        if (controller != null) {
            controllers.animate(entity, instance, controller);
            return;
        }
        Animator a = world.get(entity, Animator.class);
        if (a == null) {
            return;
        }
        State s = states.get(entity);
        if (s == null) {
            s = new State();
            states.put(entity, s);
        }
        if (s.skeleton == null || s.skeleton.instance != instance) {
            instance(entity, a, s, instance);
        }
        choose(entity, a, s);
        Playback p = s.playback;
        Playback.Track now = p.now;
        now.speed = a.speed;
        if (now.a != null) {
            a.playing = now.a.name;
            a.duration = now.length();
            a.time = now.placeA * a.duration;
        } else {
            a.playing = null;
            a.time = 0f;
            a.duration = 0f;
        }
        if (!a.paused && p.advance(delta)) {
            a.finished = true;
            events.queue(new AnimationFinished(entity, now.a.name));
        }
        if (seen && p.changed && p.started()) {
            s.skeleton.show(p.pose(scratch));
        }
    }

    /** A new instance: the first frame, another asset, or the same asset loaded again, whose clip then goes on. */
    private void instance(int entity, Animator a, State s, ModelInstance instance) {
        ClipSet set = ClipSet.of(instance.model);
        Model model = world.get(entity, Model.class);
        String asset = model == null ? null : model.asset;
        Playback goesOn = s.playback != null && s.playback.set != set && asset != null && asset.equals(s.asset)
                ? s.playback.with(set) : null;
        s.skeleton = new Skeleton(set, instance);
        s.asset = asset;
        if (goesOn != null) {
            s.playback = goesOn;
            return;
        }
        s.playback = new Playback(set);
        s.clip = null;
        s.blendClip = null;
        s.restarts = a.restartCount();
        s.loop = a.loop;
    }

    /** Brings what plays in line with the component's fields. */
    private void choose(int entity, Animator a, State s) {
        Playback p = s.playback;
        Playback.Track now = p.now;
        now.sync = a.syncBlend;
        float weight = a.blend > 0f ? Math.min(a.blend, 1f) : 0f;   // NaN is 0
        boolean again = a.restartCount() != s.restarts || a.loop != s.loop;
        boolean sameClip = Objects.equals(a.clip, s.clip);
        if (!again && sameClip && Objects.equals(a.blendClip, s.blendClip)) {
            if (now.b != null && now.weight != weight) {
                now.weight = weight;
                p.changed = true;
            }
            return;
        }
        s.clip = a.clip;
        s.blendClip = a.blendClip;
        s.restarts = a.restartCount();
        s.loop = a.loop;
        Clip clip = find(entity, p.set, a.clip);
        Clip blend = clip == null ? null : find(entity, p.set, a.blendClip);
        weight = blend == null ? 0f : weight;
        if (clip == null) {
            a.finished = false;
            p.hold(scratch);
            return;
        }
        // a pair that shares a clip with the one before goes on from where it is
        float same = Math.min(now.weightOf(clip), 1f - weight) + Math.min(now.weightOf(blend), weight);
        float start = a.speed < 0f ? 1f : 0f;
        if (again || now.ended || !(now.has(clip) || now.has(blend))) {
            a.finished = false;
            p.play(clip, blend, weight, start, start, a.fade, scratch);
            settings(p, a);
            return;
        }
        float placeA = now.has(clip) ? place(now, clip) : a.syncBlend ? now.placeA : start;
        float placeB = blend == null ? 0f : now.has(blend) ? place(now, blend) : a.syncBlend ? now.placeA : start;
        if (1f - same <= SMALL_CHANGE) {
            now.a = clip;
            now.placeA = placeA;
            p.pair(blend, weight, placeB);
        } else {
            p.play(clip, blend, weight, placeA, placeB, a.fade, scratch);
            settings(p, a);
        }
    }

    private static void settings(Playback p, Animator a) {
        p.now.loop = a.loop;
        p.now.sync = a.syncBlend;
        p.now.speed = a.speed;
    }

    private static float place(Playback.Track track, Clip clip) {
        return clip == track.a ? track.placeA : track.placeB;
    }

    /** The clip of this name; null for a null name and for an unknown one, which is logged once. */
    private Clip find(int entity, ClipSet set, String name) {
        if (name == null) {
            return null;
        }
        Clip clip = set.clip(name);
        if (clip == null && reported.add(System.identityHashCode(set) + "/" + name)) {
            String entityName = world.name(entity);
            LOG.warn("Animator on entity " + entity + (entityName == null ? "" : " ('" + entityName + "')")
                    + ": the model has no clip '" + name + "' (clips: " + names(set) + ")");
        }
        return clip;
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

    @Override
    public void endFrame() {
        controllers.endFrame();
        // drop the records of dead entities and of entities that lost their Animator
        IntMap.Keys keys = states.keys();
        while (keys.hasNext) {
            int entity = keys.next();
            if (!world.isAlive(entity) || !world.has(entity, Animator.class)) {
                keys.remove();
            }
        }
    }

    /** Records kept (tests). */
    public int stateCount() {
        return states.size + controllers.stateCount();
    }
}
