package dev.ember3d.games.tumble.world;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.physics.RigidBody;

/**
 * Unseen walls around the valley's one sector (F3-091 is one sector): every sector of generated ground has a door to
 * each neighbour, and the ground beyond is streamed and drawn, but the player cannot walk out of the valley.
 */
final class ValleyEdges {

    /** How high the walls reach above and below the sector's ground, metres. */
    static final float HALF_HEIGHT = 60f;
    static final float HALF_THICKNESS = 0.5f;

    private final IntArray walls = new IntArray(4);

    /**
     * Walls on the four edges of sector (0, 0): cell centres sit at whole multiples of the cell size, so the sector
     * runs from minus half a cell to {@code grid} cells less half a cell on X and Z.
     */
    void build(World world, int grid) {
        clear(world);
        float cell = GroundRule.CELL_SIZE;
        float min = -cell / 2f;
        float max = grid * cell - cell / 2f;
        float middle = (min + max) / 2f;
        float half = (max - min) / 2f + HALF_THICKNESS;
        wall(world, min - HALF_THICKNESS, middle, HALF_THICKNESS, half);
        wall(world, max + HALF_THICKNESS, middle, HALF_THICKNESS, half);
        wall(world, middle, min - HALF_THICKNESS, half, HALF_THICKNESS);
        wall(world, middle, max + HALF_THICKNESS, half, HALF_THICKNESS);
    }

    private void wall(World world, float x, float z, float halfX, float halfZ) {
        int e = world.create();
        world.setName(e, "valley-edge");
        world.add(e, new Transform()).teleport(x, 0f, z);
        RigidBody body = world.add(e, new RigidBody());
        body.type = RigidBody.Type.STATIC;
        body.shape = RigidBody.Shape.BOX;
        body.halfExtents.set(halfX, HALF_HEIGHT, halfZ);
        walls.add(e);
    }

    void clear(World world) {
        for (int i = 0; i < walls.size; i++) {
            if (world.isAlive(walls.get(i))) {
                world.destroy(walls.get(i));
            }
        }
        walls.clear();
    }

    int count() {
        return walls.size;
    }
}
