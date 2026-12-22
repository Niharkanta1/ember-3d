package dev.ember3d.terrain;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;

/** Does nothing each frame; when the world ends it releases the models of its terrains, which are no entities. */
final class TerrainSystem extends EntitySystem {

    /** On each chunk's entity. */
    static final class ChunkMark {
    }

    final List<Terrain> terrains = new ArrayList<>();

    TerrainSystem(World world) {
        super(Phase.UPDATE, world.family(ChunkMark.class));
        enabled = false;
    }

    static TerrainSystem of(World world) {
        TerrainSystem system = world.system(TerrainSystem.class);
        if (system == null) {
            system = new TerrainSystem(world);
            world.addSystem(system);
        }
        return system;
    }

    @Override
    protected void process(int entity, float delta) {
    }

    @Override
    protected void removed() {
        for (Terrain terrain : List.copyOf(terrains)) {
            terrain.release();
        }
    }
}
