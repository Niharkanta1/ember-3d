package dev.ember3d.render.internal;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.render.Model;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * The world pass's bookkeeping (F3-010): one instance per entity with a {@link Model}, kept while the entity is drawn
 * and dropped when it is not seen in a frame (entity destroyed, component removed). An instance is replaced when the
 * entity's component object, its asset ID, its node ({@code Model.node}, F3-021) or the asset itself changes (hot
 * reload). GL-free, so it is tested headless.
 *
 * <p>Per frame: {@link #beginFrame(int)}, {@link #update} for every entity, {@link #endFrame()}. Allocates only when an
 * instance is created.
 *
 * @param <I> the instance type (a gdx-gltf scene in the engine)
 */
public final class ModelInstances<I> {

    /** Looks up a model asset for an entity; returns null to skip the entity this frame (after reporting why). */
    public interface Resolver {
        Object resolve(int entity, String assetId);
    }

    private static final class Slot<I> {
        int entity;
        Model component;
        String assetId;
        String node;
        Object asset;
        int generation;
        I instance;
        int seenFrame;
    }

    private final BiFunction<Object, String, I> factory;
    private final IntMap<Slot<I>> byEntity = new IntMap<>();
    private final Array<Slot<I>> slots = new Array<>(false, 64);
    private int frame;
    private int generation;
    private int created;

    /** {@code factory} makes an instance from a resolved asset. */
    public ModelInstances(Function<Object, I> factory) {
        Objects.requireNonNull(factory, "factory");
        this.factory = (asset, node) -> factory.apply(asset);
    }

    /** {@code factory} makes an instance from a resolved asset and {@code Model.node} (null: the whole asset). */
    public ModelInstances(BiFunction<Object, String, I> factory) {
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    /** Starts a frame; {@code assetGeneration} is {@code Assets.generation()}, which changes on hot reload. */
    public void beginFrame(int assetGeneration) {
        frame++;
        generation = assetGeneration;
    }

    /**
     * The instance for this entity, created or replaced as needed, or null when the asset cannot be resolved. Marks
     * the entity as seen this frame.
     */
    public I update(int entity, Model model, Resolver resolver) {
        Slot<I> slot = byEntity.get(entity);
        if (slot != null && slot.component == model && slot.generation == generation
                && Objects.equals(slot.assetId, model.asset) && Objects.equals(slot.node, model.node)) {
            slot.seenFrame = frame;
            return slot.instance;
        }
        Object asset = resolver.resolve(entity, model.asset);
        if (asset == null) {
            if (slot != null) {
                remove(slot);
            }
            return null;
        }
        if (slot == null) {
            slot = new Slot<>();
            slot.entity = entity;
            byEntity.put(entity, slot);
            slots.add(slot);
        }
        if (slot.asset != asset || slot.instance == null || !Objects.equals(slot.node, model.node)) {
            slot.instance = factory.apply(asset, model.node);
            created++;
        }
        slot.component = model;
        slot.assetId = model.asset;
        slot.node = model.node;
        slot.asset = asset;
        slot.generation = generation;
        slot.seenFrame = frame;
        return slot.instance;
    }

    /** The instance that an entity has, or null. */
    public I get(int entity) {
        Slot<I> slot = byEntity.get(entity);
        return slot == null ? null : slot.instance;
    }

    /** Ends a frame: drops the instances of entities not seen since {@link #beginFrame(int)}. */
    public void endFrame() {
        for (int i = slots.size - 1; i >= 0; i--) {
            Slot<I> slot = slots.get(i);
            if (slot.seenFrame != frame) {
                byEntity.remove(slot.entity);
                slots.removeIndex(i);
            }
        }
    }

    /** Drops every instance (the scene's world changed or the renderer is disposed). */
    public void clear() {
        byEntity.clear();
        slots.clear();
    }

    /** The number of live instances. */
    public int size() {
        return slots.size;
    }

    /** How many instances were created so far (tests). */
    public int createdCount() {
        return created;
    }

    private void remove(Slot<I> slot) {
        byEntity.remove(slot.entity);
        slots.removeValue(slot, true);
    }
}
