package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Model;
import dev.ember3d.render.internal.ModelAnimator;
import java.util.Objects;

/**
 * Plays {@link Animator}s (F3-026, F3-067) as the world pass's {@link ModelAnimator}: moves the clocks of the
 * characters that run with the frame, and poses those that are seen. Those with {@link RootMotion} are moved by their
 * system in the fixed step. Models the blender does not do go to the {@link ControllerPlayer}. Render thread; allocates
 * only when an entity is first seen or something cannot be found.
 */
public final class AnimationPlayer implements ModelAnimator {

    /** Frames in which an entity with root motion may wait for its system. */
    private static final int PATIENCE = 60;

    private final EventBus events;
    private final Assets assets;
    private final ControllerPlayer controllers;
    private World world;
    private Characters characters;
    /** To ask for the two only in worlds that have any. */
    private Family layers;
    private Family motions;
    private Family overrides;
    private boolean anyLayer;
    private boolean anyMotion;
    private boolean anyOverride;
    /** The bones handed to each entity's {@link PoseOverride} (F3-089). */
    private final IntMap<InstanceBones> bones = new IntMap<>();
    private final Attachments attachments = new Attachments();
    private float delta;
    private float alpha;

    /** Without clip files (tests). */
    public AnimationPlayer(EventBus events) {
        this(events, null);
    }

    public AnimationPlayer(EventBus events, Assets assets) {
        this.events = Objects.requireNonNull(events, "events");
        this.assets = assets;
        controllers = new ControllerPlayer(events);
    }

    @Override
    public void beginFrame(World world, float delta, float alpha) {
        if (world != this.world) {
            this.world = world;
            characters = Characters.of(world, assets, events);
            layers = world.family(AnimationLayer.class);
            motions = world.family(RootMotion.class);
            overrides = world.family(PoseOverride.class);
            bones.clear();
        }
        anyLayer = layers.entities().size > 0;
        anyMotion = motions.entities().size > 0;
        anyOverride = overrides.entities().size > 0;
        this.delta = delta;
        this.alpha = alpha;
        controllers.beginFrame(world);
    }

    @Override
    public void attach(Poser poser) {
        attachments.place(world, characters, alpha, poser);
    }

    @Override
    public void animate(int entity, ModelInstance instance, AnimationController controller, boolean seen) {
        if (anyOverride && overridden(entity, instance)) {
            return;
        }
        if (controller != null) {
            controllers.animate(entity, instance, controller);
            return;
        }
        Animator a = world.get(entity, Animator.class);
        if (a == null) {
            return;
        }
        Animated c = characters.character(entity);
        RootMotion motion = anyMotion ? world.get(entity, RootMotion.class) : null;
        c.fixed &= motion != null;
        boolean fresh = c.skeleton == null || c.skeleton.instance != instance;
        if (fresh) {
            c.skeleton = new Skeleton(ClipSet.of(instance.model), instance);
            c.unsettle();
        }
        if (!c.fixed) {
            ClipSet set = c.skeleton.set;
            if (fresh || c.set() != set) {
                Model model = world.get(entity, Model.class);
                c.bind(set, model == null ? null : model.asset, a, c.set() == set);
            }
            c.update(world, a, anyLayer ? world.get(entity, AnimationLayer.class) : null, null, delta);
            if (motion != null && ++c.framesWithoutStep == PATIENCE) {
                characters.report(world, entity, "RootMotionSystem", "RootMotion",
                        "nothing moves it: add a RootMotionSystem to the world");
            }
        }
        if (seen) {
            c.show(c.fixed ? alpha : 1f);
        }
    }

    /** Asks the entity's {@link PoseOverride}, if any; true if it posed the model. */
    private boolean overridden(int entity, ModelInstance instance) {
        PoseOverride o = world.get(entity, PoseOverride.class);
        if (o == null || o.source == null) {
            return false;
        }
        InstanceBones b = bones.get(entity);
        if (b == null || b.instance != instance) {
            b = new InstanceBones(instance);
            bones.put(entity, b);
        }
        b.begin();
        return o.source.pose(entity, b, delta);
    }

    @Override
    public void endFrame() {
        controllers.endFrame();
        characters.prune(world);
        if (bones.size > 0) {
            IntMap.Keys keys = bones.keys();
            while (keys.hasNext) {
                int entity = keys.next();
                if (!world.isAlive(entity) || !world.has(entity, PoseOverride.class)) {
                    keys.remove();
                }
            }
        }
    }

    /** Records kept (tests). */
    public int stateCount() {
        return characters.size() + controllers.stateCount();
    }
}
