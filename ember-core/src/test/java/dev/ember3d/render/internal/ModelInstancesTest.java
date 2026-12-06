package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.render.Model;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The world pass's per-entity instance bookkeeping (F3-010), without GL. */
class ModelInstancesTest {

    /** An instance: which asset it was made from. */
    record Instance(Object asset) {
    }

    private final Map<String, Object> assets = new HashMap<>(Map.of("model.crate", "crate-v1", "model.rock", "rock"));
    private final ModelInstances.Resolver resolver = (entity, id) -> id == null ? null : assets.get(id);
    private final ModelInstances<Instance> instances = new ModelInstances<>(Instance::new);
    private int generation;

    private Instance frame(int entity, Model model) {
        instances.beginFrame(generation);
        Instance instance = instances.update(entity, model, resolver);
        instances.endFrame();
        return instance;
    }

    @Test
    void anEntityKeepsItsInstanceFromFrameToFrame() {
        Model model = new Model("model.crate");

        Instance first = frame(1, model);
        Instance second = frame(1, model);

        assertThat(first.asset()).isEqualTo("crate-v1");
        assertThat(second).isSameAs(first);
        assertThat(instances.createdCount()).isEqualTo(1);
    }

    @Test
    void anEntityNotSeenInAFrameLosesItsInstance() {
        frame(1, new Model("model.crate"));
        assertThat(instances.size()).isEqualTo(1);

        instances.beginFrame(generation);
        instances.endFrame();   // the entity was destroyed or lost its Model

        assertThat(instances.size()).isZero();
    }

    @Test
    void changingTheNodeSwapsTheInstanceAndTheFactorySeesIt() {
        ModelInstances<String> byNode = new ModelInstances<>((asset, node) -> asset + "/" + node);
        Model model = new Model("model.crate");
        byNode.beginFrame(0);
        String whole = byNode.update(1, model, resolver);
        byNode.endFrame();

        model.node = "lid";   // F3-021
        byNode.beginFrame(0);
        String lid = byNode.update(1, model, resolver);
        String again = byNode.update(1, model, resolver);
        byNode.endFrame();

        assertThat(whole).isEqualTo("crate-v1/null");
        assertThat(lid).isEqualTo("crate-v1/lid");
        assertThat(again).isSameAs(lid);
        assertThat(byNode.createdCount()).isEqualTo(2);
    }

    @Test
    void changingTheAssetIdSwapsTheInstance() {
        Model model = new Model("model.crate");
        Instance crate = frame(1, model);

        model.asset = "model.rock";
        Instance rock = frame(1, model);

        assertThat(rock).isNotSameAs(crate);
        assertThat(rock.asset()).isEqualTo("rock");
        assertThat(instances.size()).isEqualTo(1);
    }

    @Test
    void aNewComponentObjectIsResolvedAgainButReusesTheInstanceOfTheSameAsset() {
        Instance first = frame(1, new Model("model.crate"));

        Instance second = frame(1, new Model("model.crate"));   // a reused entity ID with a fresh component

        assertThat(second).isSameAs(first);
        assertThat(instances.createdCount()).isEqualTo(1);
    }

    @Test
    void aHotReloadReplacesOnlyInstancesWhoseAssetChanged() {
        Model crate = new Model("model.crate");
        Model rock = new Model("model.rock");
        instances.beginFrame(generation);
        Instance oldCrate = instances.update(1, crate, resolver);
        Instance oldRock = instances.update(2, rock, resolver);
        instances.endFrame();

        assets.put("model.crate", "crate-v2");
        generation++;
        instances.beginFrame(generation);
        Instance newCrate = instances.update(1, crate, resolver);
        Instance newRock = instances.update(2, rock, resolver);
        instances.endFrame();

        assertThat(newCrate).isNotSameAs(oldCrate);
        assertThat(newCrate.asset()).isEqualTo("crate-v2");
        assertThat(newRock).isSameAs(oldRock);
    }

    @Test
    void anUnresolvedAssetDrawsNothingAndDropsTheOldInstance() {
        Model model = new Model("model.crate");
        frame(1, model);

        model.asset = "model.unknown";

        assertThat(frame(1, model)).isNull();
        assertThat(instances.size()).isZero();
    }

    @Test
    void steadyFramesDoNotAllocate() {
        Model[] models = new Model[50];
        for (int i = 0; i < models.length; i++) {
            models[i] = new Model(i % 2 == 0 ? "model.crate" : "model.rock");
        }
        Runnable frame = () -> {
            instances.beginFrame(generation);
            for (int i = 0; i < models.length; i++) {
                instances.update(i, models[i], resolver);
            }
            instances.endFrame();
        };
        for (int i = 0; i < 20_000; i++) {   // warm up (JIT)
            frame.run();
        }
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        threads.getThreadAllocatedBytes(id);
        long allocated = Long.MAX_VALUE;
        for (int window = 0; window < 5; window++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                frame.run();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }

        assertThat(instances.size()).isEqualTo(50);
        assertThat(allocated).as("bytes allocated by 1000 frames of 50 models (fewest of five windows)").isZero();
    }
}
