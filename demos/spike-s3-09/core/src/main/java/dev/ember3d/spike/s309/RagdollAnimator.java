package dev.ember3d.spike.s309;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.ecs.World;
import dev.ember3d.render.internal.ModelAnimator;
import java.util.function.BiFunction;

/**
 * The engine's animation hook with ragdolls (throwaway): an entity that asked for a ragdoll gets it made from the pose
 * of this frame, and from then on its bones follow the ragdoll; all others are animated by the engine as before.
 */
final class RagdollAnimator implements ModelAnimator {

    private final ModelAnimator engine;
    /** Entities that wait for a ragdoll, and what makes it. */
    private final IntMap<BiFunction<Integer, ModelInstance, Ragdoll>> wanted = new IntMap<>();
    final IntMap<Ragdoll> ragdolls = new IntMap<>();
    /** Time spent writing ragdolls to bones, since the last read. */
    long poseNanos;
    int posed;

    RagdollAnimator(ModelAnimator engine) {
        this.engine = engine;
    }

    void ragdoll(int entity, BiFunction<Integer, ModelInstance, Ragdoll> maker) {
        wanted.put(entity, maker);
    }

    /** Removes an entity's ragdoll from the animator; the caller closes it. */
    Ragdoll release(int entity) {
        wanted.remove(entity);
        return ragdolls.remove(entity);
    }

    @Override
    public void beginFrame(World world, float delta, float alpha) {
        engine.beginFrame(world, delta, alpha);
    }

    @Override
    public void animate(int entity, ModelInstance instance, AnimationController controller, boolean seen) {
        Ragdoll ragdoll = ragdolls.get(entity);
        if (ragdoll == null) {
            BiFunction<Integer, ModelInstance, Ragdoll> maker = wanted.remove(entity);
            if (maker == null) {
                engine.animate(entity, instance, controller, seen);
                return;
            }
            ragdoll = maker.apply(entity, instance);
            ragdolls.put(entity, ragdoll);
        }
        long t0 = System.nanoTime();
        ragdoll.pose(instance);
        poseNanos += System.nanoTime() - t0;
        posed++;
    }

    @Override
    public void endFrame() {
        engine.endFrame();
    }
}
