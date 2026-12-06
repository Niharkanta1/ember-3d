package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.animation.AnimationFinished;
import dev.ember3d.animation.Animator;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.internal.ModelAnimator;
import java.util.Objects;

/**
 * Plays {@link Animator}s (F3-026) through the model instances' libGDX animation controllers, as the world pass's
 * {@link ModelAnimator}: each frame it starts, fades and restarts clips the components ask for, applies speed and
 * pause, and writes the playback state back. The world pass then advances the controllers by the scaled frame delta.
 * Render thread; allocates only when a clip starts (libGDX's pooled descriptors) or an entity is first seen.
 */
public final class AnimationPlayer implements ModelAnimator {

    private static final Log LOG = Log.get("animation");

    /** What was applied to one entity's controller. */
    private final class State implements AnimationController.AnimationListener {
        final int entity;
        AnimationController controller;
        String clip;
        boolean loop;
        int restarts;
        int seenFrame;

        State(int entity) {
            this.entity = entity;
        }

        @Override
        public void onEnd(AnimationController.AnimationDesc animation) {
            Animator a = world == null ? null : world.get(entity, Animator.class);
            if (a != null) {
                a.finished = true;
            }
            events.queue(new AnimationFinished(entity, animation.animation.id));
        }

        @Override
        public void onLoop(AnimationController.AnimationDesc animation) {
        }
    }

    private final EventBus events;
    private final IntMap<State> states = new IntMap<>();
    private final ObjectSet<String> reported = new ObjectSet<>();
    private World world;
    private int frame;

    public AnimationPlayer(EventBus events) {
        this.events = Objects.requireNonNull(events, "events");
    }

    @Override
    public void beginFrame(World world) {
        if (world != this.world) {
            states.clear();
            this.world = world;
        }
        frame++;
    }

    @Override
    public void animate(int entity, ModelInstance instance, AnimationController controller) {
        Animator a = world.get(entity, Animator.class);
        if (a == null) {
            return;
        }
        State s = states.get(entity);
        if (s == null) {
            s = new State(entity);
            states.put(entity, s);
        }
        s.seenFrame = frame;
        boolean fresh = s.controller != controller;
        if (fresh) {
            // a new instance (first frame, another asset, hot reload): start the clip again without a fade
            s.controller = controller;
            s.clip = null;
            controller.allowSameAnimation = true;
        }
        if (fresh || !Objects.equals(a.clip, s.clip) || a.restartCount() != s.restarts || a.loop != s.loop) {
            start(a, s, instance, controller, fresh);
        }
        AnimationController.AnimationDesc current = controller.current;
        controller.paused = a.paused;
        if (current != null && current.animation != null) {
            current.speed = a.speed;
            a.playing = current.animation.id;
            a.time = current.time;
            a.duration = current.duration;
        } else {
            a.playing = null;
            a.time = 0f;
            a.duration = 0f;
        }
    }

    private void start(Animator a, State s, ModelInstance instance, AnimationController controller, boolean fresh) {
        s.clip = a.clip;
        s.loop = a.loop;
        s.restarts = a.restartCount();
        a.finished = false;
        if (a.clip == null) {
            return;   // hold the pose
        }
        Animation clip = instance.getAnimation(a.clip);
        if (clip == null) {
            String asset = instance.model == null ? "?" : String.valueOf(instance.model.hashCode());
            if (reported.add(asset + "/" + a.clip)) {
                LOG.warn("Animator on entity " + s.entity + nameOf(s.entity) + ": the model has no clip '" + a.clip
                        + "' (clips: " + names(instance) + ")");
            }
            controller.setAnimation((String) null);
            return;
        }
        int loops = a.loop ? -1 : 1;
        float fade = Math.max(0f, a.fade);
        if (fresh || fade == 0f || controller.current == null) {
            controller.setAnimation(a.clip, loops, a.speed, s);
        } else {
            controller.animate(a.clip, loops, a.speed, s, fade);
        }
    }

    @Override
    public void endFrame() {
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
        return states.size;
    }

    private String nameOf(int entity) {
        String name = world.name(entity);
        return name == null ? "" : " ('" + name + "')";
    }

    private static String names(ModelInstance instance) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < instance.animations.size && i < 12; i++) {
            if (i > 0) {
                b.append(", ");
            }
            b.append(instance.animations.get(i).id);
        }
        if (instance.animations.size > 12) {
            b.append(", ... ").append(instance.animations.size).append(" in all");
        }
        return b.length() == 0 ? "none" : b.toString();
    }
}
