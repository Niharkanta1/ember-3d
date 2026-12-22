package dev.ember3d.data;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;

/**
 * On the root of a spawned prefab that has children (F3-105): which entities those are. Find one with
 * {@link PrefabLibrary#child}. Pools use {@link #detach} and {@link #attach}. Not settable from data.
 */
@PublicApi
public final class PrefabParts {

    private final PrefabLibrary library;
    private final boolean asset;
    PrefabLibrary.Prefab prefab;
    int[] entities;
    /** What the prefab gives each child; kept, so that a pooled child gets the same ones again. */
    private Object[][] components;
    private final List<Object> scratch = new ArrayList<>();

    /** @param asset whether the prefab is one of the manifest, which may change on disk */
    PrefabParts(PrefabLibrary library, PrefabLibrary.Prefab prefab, boolean asset, Object[][] components) {
        this.library = library;
        this.prefab = prefab;
        this.asset = asset;
        this.components = components;
        this.entities = new int[components.length];
    }

    /** Makes the entities of all children. */
    void make(World world, int root) {
        for (int i = 0; i < entities.length; i++) {
            entities[i] = world.create();
            add(world, root, i);
        }
    }

    private void add(World world, int root, int part) {
        int entity = entities[part];
        Object[] all = components[part];
        for (int c = 0; c < all.length; c++) {
            world.add(entity, all[c]);
        }
        int parent = prefab.parts().get(part).parent();
        world.transforms().attach(entity, parent < 0 ? root : entities[parent]);
    }

    /**
     * Takes every component off the children, which stay alive without any, so that no system sees them. For pools,
     * before the root's own are taken off. Queued while a system runs, like {@code world.remove}.
     */
    public void detach(World world) {
        for (int i = entities.length - 1; i >= 0; i--) {   // children before their parents, so none is moved
            int entity = entities[i];
            if (!world.isAlive(entity)) {
                continue;
            }
            scratch.clear();
            world.components(entity, scratch);
            for (int c = 0; c < scratch.size(); c++) {
                world.remove(entity, scratch.get(c).getClass());
            }
        }
        scratch.clear();
    }

    /**
     * Gives the children back what the prefab gives them, with its values and in its places. One that was destroyed is
     * made again; what the game added is gone. For pools, after the root has its components again.
     */
    public void attach(World world, int root) {
        PrefabLibrary.Prefab now = asset ? library.prefab(prefab.id()) : prefab;
        if (now != prefab) {   // its file changed
            for (int i = 0; i < entities.length; i++) {
                world.destroy(entities[i]);
            }
            prefab = now;
            components = library.partComponents(now);
            entities = new int[components.length];
            make(world, root);
            return;
        }
        for (int i = 0; i < entities.length; i++) {
            library.resetPart(prefab, i, components[i]);
            if (!world.isAlive(entities[i])) {
                entities[i] = world.create();
            }
            add(world, root, i);
        }
    }
}
