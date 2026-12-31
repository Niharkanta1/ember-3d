package dev.ember3d.demo.coop;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.collision.Collision;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;

/** The map {@code map.yard}: its places by the tags of their spawn points, and the grid that walkers use. */
final class Yard {

    static final float HALF_X = 18f;
    static final float HALF_Z = 14f;
    private static final float CELL = 0.5f;

    final NavGrid grid = new NavGrid((int) (2f * HALF_X / CELL), (int) (2f * HALF_Z / CELL), CELL, -HALF_X, -HALF_Z);
    final Vector3[] starts;
    final Vector3[] gates;
    final Vector3 boss;

    Yard(World world, Assets assets, PrefabLibrary prefabs, Collision collision) {
        Level level = new LevelLoader(assets, prefabs).load(world, "map.yard");
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(0.45f).build(grid);
        starts = places(world, level, "player");
        gates = places(world, level, "gate");
        boss = places(world, level, "boss")[0];
        if (starts.length < 4) {
            throw new IllegalStateException("map.yard needs a spawn point 'player' for each of four people");
        }
    }

    private static Vector3[] places(World world, Level level, String tag) {
        IntArray found = level.spawnPoints(tag, new IntArray());
        if (found.isEmpty()) {
            throw new IllegalStateException("map.yard has no spawn point '" + tag + "'");
        }
        Vector3[] out = new Vector3[found.size];
        for (int i = 0; i < out.length; i++) {
            out[i] = world.transforms().getWorldPosition(found.get(i), new Vector3());
        }
        return out;
    }

    /** A free place near a point, looked for in growing rings; the point itself when it is free. */
    Vector3 free(float x, float z, Vector3 out) {
        for (int ring = 0; ring < 12; ring++) {
            for (int i = 0; i < 8; i++) {
                float a = i * (float) Math.PI / 4f;
                float px = x + ring * 0.5f * (float) Math.sin(a);
                float pz = z + ring * 0.5f * (float) Math.cos(a);
                int cx = grid.cellX(px);
                int cz = grid.cellZ(pz);
                if (grid.inside(cx, cz) && grid.isWalkable(cx, cz)) {
                    return out.set(px, 0f, pz);
                }
            }
        }
        return out.set(starts[0]);
    }
}
