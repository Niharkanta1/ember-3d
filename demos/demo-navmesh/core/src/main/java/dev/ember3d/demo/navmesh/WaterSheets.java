package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.GroundCollision;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.render.Model;

/**
 * The water of generated ground without physics (F3-101): the ground needs no bodies here, as characters ask for its
 * heights, but an area with ground below its theme's water level gets a sheet of water. kit-physics' {@code
 * PhysicsGround} makes both.
 */
final class WaterSheets implements GroundCollision {

    private static final String SHEET = "demo.water-sheet";

    private final Assets assets;

    WaterSheets(Assets assets) {
        this.assets = assets;
        if (!assets.contains(SHEET)) {
            assets.createModel(SHEET, square());
        }
    }

    void dispose() {
        assets.unload(SHEET);
    }

    @Override
    public void create(World world, AreaGround ground, int piece, IntArray out) {
        float level = ground.plan().theme().waterLevel();
        float lowest = Float.MAX_VALUE;
        for (int z = 0; z < ground.samplesZ(); z++) {
            for (int x = 0; x < ground.samplesX(); x++) {
                lowest = Math.min(lowest, ground.height(x, z));
            }
        }
        if (lowest >= level) {
            return;
        }
        float halfX = (ground.samplesX() - 1) * GroundRule.SAMPLE_SPACING / 2f;
        float halfZ = (ground.samplesZ() - 1) * GroundRule.SAMPLE_SPACING / 2f;
        int e = world.create();
        world.add(e, new Transform()).teleport(ground.minX() + halfX, level, ground.minZ() + halfZ)
                .scale.set(halfX, 1f, halfZ);
        world.add(e, new Model(SHEET)).material = "material.water";
        world.setName(e, "water " + ground.plan().name());
        out.add(e);
    }

    /** Two metres wide, so that half the size is its scale. */
    private static MeshData square() {
        MeshData mesh = new MeshData(4, 6, false);
        for (int i = 0; i < 4; i++) {
            mesh.positions[i * 3] = i % 2 == 0 ? -1f : 1f;
            mesh.positions[i * 3 + 2] = i < 2 ? -1f : 1f;
            mesh.normals[i * 3 + 1] = 1f;
            for (int k = 0; k < 4; k++) {
                mesh.colours[i * 4 + k] = 1f;
            }
        }
        short[] order = {0, 2, 1, 1, 2, 3};
        System.arraycopy(order, 0, mesh.indices, 0, order.length);
        return mesh;
    }
}
