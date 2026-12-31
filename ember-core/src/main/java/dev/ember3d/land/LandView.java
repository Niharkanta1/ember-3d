package dev.ember3d.land;

import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws a land's {@link LandFar} in blocks of about 512 m. Each piece has triangles of its own in its block, which are
 * taken out while the piece is loaded, and a skirt round it that hides the seam to finer ground.
 */
final class LandView {

    private static final float BLOCK = 512f;

    private static final class Block {
        String model;
        int entity;
        MeshData mesh;
        short[] whole;
        boolean stale;
    }

    private final Land land;
    private final LandFar far;
    private final World world;
    private final int per;        // pieces along a block
    private final int columns;
    private final int side;       // points along a piece
    private final int indices;    // of a piece
    private final List<Block> blocks = new ArrayList<>();
    private boolean stale;

    LandView(World world, Land land) {
        this.world = world;
        this.land = land;
        far = land.far();
        side = far.cellsOfPiece() + 1;
        indices = (side - 1) * (side + 3) * 6;
        int points = side * (side + 4);
        per = Math.max(1, Math.min(Math.round(BLOCK / land.pieceSize()), (int) Math.sqrt(65_000f / points)));
        columns = (land.across() + per - 1) / per;
        int rows = (land.down() + per - 1) / per;
        for (int i = 0; i < columns * rows; i++) {
            blocks.add(make(i % columns, i / columns, points));
        }
    }

    private Block make(int bx, int bz, int points) {
        Assets assets = land.assets;
        Block out = new Block();
        MeshData m = new MeshData(points * per * per, indices * per * per, false);
        out.mesh = m;
        float x0 = land.minX() + bx * per * land.pieceSize();
        float z0 = land.minZ() + bz * per * land.pieceSize();
        int v = 0;
        int n = 0;
        boolean any = false;
        for (int p = 0; p < per * per; p++) {
            int px = bx * per + p % per;
            int pz = bz * per + p / per;
            boolean there = far.has(px, pz);
            any |= there;
            n = p * indices;
            v = p * points;
            int gx = px * (side - 1);
            int gz = pz * (side - 1);
            for (int i = 0; i < points; i++) {
                int e = i < side * side ? -1 : (i - side * side) / side;
                int k = (i - side * side) % side;
                int x = e < 0 ? i % side : skirtX(e, k);
                int z = e < 0 ? i / side : skirtZ(e, k);
                if (there) {
                    vertex(m, v + i, gx + x, gz + z, x0, z0, e < 0 ? 0f : far.metres() / 2f);
                } else {
                    m.normals[(v + i) * 3 + 1] = 1f;
                }
            }
            if (!there) {
                continue;
            }
            for (int j = 0; j < side - 1; j++) {
                for (int i = 0; i < side - 1; i++) {
                    int a = v + j * side + i;
                    n = quad(m, n, a, a + side, a + side + 1, a + 1);
                }
            }
            for (int e = 0; e < 4; e++) {
                int low = v + side * side + e * side;
                for (int k = 1; k < side; k++) {
                    n = quad(m, n, v + skirtZ(e, k - 1) * side + skirtX(e, k - 1), v + skirtZ(e, k) * side
                            + skirtX(e, k), low + k, low + k - 1);
                }
            }
        }
        out.entity = World.NONE;
        if (!any) {
            return out;
        }
        out.whole = m.indices.clone();
        int name = 0;
        do {
            out.model = "land/" + land.asset() + "/" + bx + "," + bz + "/" + name++;
        } while (assets.contains(out.model));
        assets.createModel(out.model, m);
        out.entity = world.create();
        Transform t = new Transform();
        t.teleport(x0, 0f, z0);
        world.add(out.entity, t);
        world.add(out.entity, new Model(out.model));
        return out;
    }

    private int skirtX(int edge, int k) {
        return edge == 0 ? k : edge == 1 ? side - 1 : edge == 2 ? side - 1 - k : 0;
    }

    private int skirtZ(int edge, int k) {
        return edge == 0 ? 0 : edge == 1 ? k : edge == 2 ? side - 1 : side - 1 - k;
    }

    private static int quad(MeshData m, int n, int a, int b, int c, int d) {
        m.indices[n] = (short) a;
        m.indices[n + 1] = (short) b;
        m.indices[n + 2] = (short) c;
        m.indices[n + 3] = (short) a;
        m.indices[n + 4] = (short) c;
        m.indices[n + 5] = (short) d;
        return n + 6;
    }

    private void vertex(MeshData m, int v, int x, int z, float x0, float z0, float down) {
        float metres = far.metres();
        m.positions[v * 3] = land.minX() + x * metres - x0;
        m.positions[v * 3 + 1] = far.height(x, z) - down;
        m.positions[v * 3 + 2] = land.minZ() + z * metres - z0;
        float nx = far.near(x - 1, z) - far.near(x + 1, z);
        float nz = far.near(x, z - 1) - far.near(x, z + 1);
        float length = (float) Math.sqrt(nx * nx + 4f * metres * metres + nz * nz);
        m.normals[v * 3] = nx / length;
        m.normals[v * 3 + 1] = 2f * metres / length;
        m.normals[v * 3 + 2] = nz / length;
        for (int c = 0; c < 3; c++) {
            m.colours[v * 4 + c] = far.colour(x, z, c);
        }
        m.colours[v * 4 + 3] = 1f;
    }

    /** Shows or hides a piece from the next {@link #update} on. */
    void show(int px, int pz, boolean shown) {
        Block block = blocks.get(pz / per * columns + px / per);
        if (block.whole == null) {
            return;
        }
        int first = (pz % per * per + px % per) * indices;
        for (int i = first; i < first + indices; i++) {
            block.mesh.indices[i] = shown ? block.whole[i] : 0;
        }
        block.stale = true;
        stale = true;
    }

    void update() {
        if (!stale) {
            return;
        }
        stale = false;
        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            if (block.stale) {
                block.stale = false;
                land.assets.updateModel(block.model, block.mesh);
            }
        }
    }

    void dispose() {
        for (Block block : blocks) {
            if (block.model != null) {
                world.destroy(block.entity);
                if (land.assets.contains(block.model)) {
                    land.assets.unload(block.model);
                }
            }
        }
        blocks.clear();
    }
}
