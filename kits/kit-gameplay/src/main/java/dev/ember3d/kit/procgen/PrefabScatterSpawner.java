package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * The usual {@link ScatterSpawner} (F3-079): spawns each planned prop's prefab where it was planned, turned by its yaw,
 * and an item's prefab from its loot table through a {@link LootRoller}, raised by that prefab's lift. Every item gets
 * its own seed from its world position, so the same item comes out on every device.
 */
@PublicApi
public final class PrefabScatterSpawner implements ScatterSpawner {

    private final PrefabLibrary prefabs;
    private final PrefabFootprints footprints;
    private final LootRoller loot;

    public PrefabScatterSpawner(PrefabLibrary prefabs, PrefabFootprints footprints, LootRoller loot) {
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.footprints = Objects.requireNonNull(footprints, "footprints");
        this.loot = Objects.requireNonNull(loot, "loot");
    }

    @Override
    public int spawn(World world, Scattered object) {
        String prefab = object.prefab();
        float y = object.y();
        if (prefab == null) {
            long seed = SectorGenerator.mix(Math.round(object.x() * 1000f) * 0x9E3779B97F4A7C15L
                    ^ Math.round(object.z() * 1000f));
            prefab = loot.roll(object.loot(), seed);
            if (prefab == null) {
                return World.NONE;
            }
            y += footprints.footprint(prefab).lift();
        }
        int e = prefabs.spawn(world, prefab, object.x(), y, object.z());
        if (object.yawDegrees() != 0f && world.has(e, Transform.class)) {
            world.get(e, Transform.class).setRotation(object.yawDegrees(), 0f, 0f);
        }
        return e;
    }
}
