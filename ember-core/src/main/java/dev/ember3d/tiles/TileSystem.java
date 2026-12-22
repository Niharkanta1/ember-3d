package dev.ember3d.tiles;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;

/** Knows the tile maps placed in a world, and lets their models go when the world is cleared. */
final class TileSystem extends EntitySystem {

    /** Marks the entity of a chunk. */
    static final class ChunkMark {
    }

    final List<TileMap> maps = new ArrayList<>();

    TileSystem(World world) {
        super(Phase.UPDATE, world.family(ChunkMark.class));
        enabled = false;
    }

    static TileSystem of(World world) {
        TileSystem system = world.system(TileSystem.class);
        if (system == null) {
            system = new TileSystem(world);
            world.addSystem(system);
        }
        return system;
    }

    @Override
    protected void process(int entity, float delta) {
    }

    @Override
    protected void removed() {
        for (TileMap map : List.copyOf(maps)) {
            map.release();
        }
    }
}
