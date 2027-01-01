package dev.ember3d.spike.s315;

import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.ecs.Transform;
import java.util.ArrayList;
import java.util.List;

/**
 * The whole land coarsely, in blocks of 512 m. Each piece has its own part of a block's triangles, with a skirt that
 * hides the seam, and the part is taken out while the piece is loaded.
 */
final class FarView {

    private static final int BLOCK = 512;
    private final Assets assets;
    private final Land land;
    private final int step;
    private final int side;
    private final int perBlock;     // pieces along a block
    private final int perPiece;     // indices
    private final List<MeshData> meshes = new ArrayList<>();
    private final List<short[]> whole = new ArrayList<>();
    private final boolean[] stale;
    private final int blocks;
    int vertices;

    FarView(World world, Assets assets, Land land, int step) {
        this.assets = assets;
        this.land = land;
        this.step = step;
        side = land.piece / step + 1;
        blocks = land.size / BLOCK;
        perBlock = BLOCK / land.piece;
        perPiece = (side - 1) * (side - 1) * 6 + 4 * (side - 1) * 6;
        stale = new boolean[blocks * blocks];
        for (int b = 0; b < blocks * blocks; b++) {
            int each = side * side + 4 * side;
            MeshData m = new MeshData(each * perBlock * perBlock, perPiece * perBlock * perBlock, false);
            float x0 = land.corner + b % blocks * BLOCK;
            float z0 = land.corner + b / blocks * BLOCK;
            int v = 0;
            int n = 0;
            for (int p = 0; p < perBlock * perBlock; p++) {
                float px = p % perBlock * land.piece;
                float pz = p / perBlock * land.piece;
                int first = v;
                for (int i = 0; i < side * side; i++) {
                    vertex(m, v++, x0, z0, px + i % side * step, pz + i / side * step, 0f);
                }
                for (int j = 0; j < side - 1; j++) {
                    for (int i = 0; i < side - 1; i++) {
                        int a = first + j * side + i;
                        n = quad(m, n, a, a + side, a + side + 1, a + 1);
                    }
                }
                for (int e = 0; e < 4; e++) {
                    int low = v;
                    for (int k = 0; k < side; k++) {
                        int i = i(e, k);
                        int j = j(e, k);
                        vertex(m, v++, x0, z0, px + i * step, pz + j * step, step * 0.5f);
                        if (k > 0) {
                            int up = first + j(e, k - 1) * side + i(e, k - 1);
                            int up2 = first + j * side + i;
                            n = quad(m, n, up, up2, low + k, low + k - 1);
                        }
                    }
                }
            }
            vertices += v;
            assets.createModel("far/" + b, m);
            meshes.add(m);
            whole.add(m.indices.clone());
            int entity = world.create();
            Transform t = new Transform();
            t.teleport(x0, 0f, z0);
            world.add(entity, t);
            Model model = new Model("far/" + b);
            world.add(entity, model);
        }
    }

    private int i(int e, int k) {
        return e == 0 ? k : e == 1 ? side - 1 : e == 2 ? side - 1 - k : 0;
    }

    private int j(int e, int k) {
        return e == 0 ? 0 : e == 1 ? k : e == 2 ? side - 1 : side - 1 - k;
    }

    private static int quad(MeshData m, int n, int a, int b, int c, int d) {
        int[] q = {a, b, c, a, c, d};
        for (int i : q) {
            m.indices[n++] = (short) i;
        }
        return n;
    }

    private void vertex(MeshData m, int v, float x0, float z0, float x, float z, float down) {
        double wx = x0 + x;
        double wz = z0 + z;
        float h = Land.height(wx, wz);
        m.positions[v * 3] = x;
        m.positions[v * 3 + 1] = h - down;
        m.positions[v * 3 + 2] = z;
        float nx = Land.height(wx - step, wz) - Land.height(wx + step, wz);
        float nz = Land.height(wx, wz - step) - Land.height(wx, wz + step);
        float length = (float) Math.sqrt(nx * nx + 4f * step * step + nz * nz);
        m.normals[v * 3] = nx / length;
        m.normals[v * 3 + 1] = 2f * step / length;
        m.normals[v * 3 + 2] = nz / length;
        float sand = Math.max(0f, Math.min(1f, (-8f - h) / 4f));
        float snow = Math.max(0f, Math.min(1f, (h - 17f) / 4f));
        m.colours[v * 4] = 0.16f + 0.3f * sand + 0.5f * snow;
        m.colours[v * 4 + 1] = 0.29f + 0.12f * sand + 0.42f * snow;
        m.colours[v * 4 + 2] = 0.09f + 0.1f * sand + 0.65f * snow;
        m.colours[v * 4 + 3] = 1f;
    }

    /** Shows or hides a piece's part; drawn with the next {@link #update}. */
    void show(int x, int z, boolean shown) {
        int b = z / perBlock * blocks + x / perBlock;
        int p = z % perBlock * perBlock + x % perBlock;
        short[] to = meshes.get(b).indices;
        for (int i = p * perPiece; i < (p + 1) * perPiece; i++) {
            to[i] = shown ? whole.get(b)[i] : 0;
        }
        stale[b] = true;
    }

    void update() {
        for (int b = 0; b < stale.length; b++) {
            if (stale[b]) {
                stale[b] = false;
                assets.updateModel("far/" + b, meshes.get(b));
            }
        }
    }
}
