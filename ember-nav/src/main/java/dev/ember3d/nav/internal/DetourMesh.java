package dev.ember3d.nav.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshParams;
import org.recast4j.detour.io.MeshDataReader;
import org.recast4j.detour.io.MeshDataWriter;

/** Detour's mesh and its tiles. */
public final class DetourMesh {

    private final NavMesh mesh;
    private int tiles;
    private int polygons;

    private DetourMesh(NavMesh mesh) {
        this.mesh = mesh;
    }

    /** An empty mesh for at most {@code capacity} tiles at a time; tile (0, 0) starts at the world's origin. */
    public static DetourMesh tiled(float tileSize, int capacity) {
        NavMeshParams params = new NavMeshParams();
        params.tileWidth = tileSize;
        params.tileHeight = tileSize;
        params.maxTiles = capacity;
        params.maxPolys = 0x8000;
        return new DetourMesh(new NavMesh(params, TileBuild.VERTS_PER_POLY));
    }

    /** One solo mesh; empty when there is nothing to walk on ({@code built} null). */
    public static DetourMesh solo(BuiltTile built) {
        NavMeshParams params = new NavMeshParams();
        params.tileWidth = 1f;
        params.tileHeight = 1f;
        params.maxTiles = 1;
        params.maxPolys = 0x8000;
        if (built != null) {
            MeshData data = built.data;
            System.arraycopy(data.header.bmin, 0, params.orig, 0, 3);
            params.tileWidth = data.header.bmax[0] - data.header.bmin[0];
            params.tileHeight = data.header.bmax[2] - data.header.bmin[2];
        }
        DetourMesh solo = new DetourMesh(new NavMesh(params, TileBuild.VERTS_PER_POLY));
        if (built != null) {
            solo.add(built);
        }
        return solo;
    }

    /** For this package and its tests. */
    NavMesh mesh() {
        return mesh;
    }

    /** Adds a tile where none is. */
    public void add(BuiltTile built) {
        mesh.addTile(built.data, 0, 0L);
        tiles++;
        polygons += built.data.header.offMeshBase;
    }

    public boolean remove(int tileX, int tileZ) {
        MeshTile tile = tileAt(tileX, tileZ);
        if (tile == null) {
            return false;
        }
        int gone = tile.data.header.offMeshBase;
        mesh.removeTile(mesh.getTileRef(tile));
        tiles--;
        polygons -= gone;
        return true;
    }

    public boolean has(int tileX, int tileZ) {
        return tileAt(tileX, tileZ) != null;
    }

    private MeshTile tileAt(int tileX, int tileZ) {
        List<MeshTile> found = mesh.getTilesAt(tileX, tileZ);
        return found.isEmpty() ? null : found.get(0);
    }

    public int tileCount() {
        return tiles;
    }

    /** Ground polygons; links are not counted. */
    public int polygonCount() {
        return polygons;
    }

    /** Places for tiles, some of them empty. */
    public int slots() {
        return mesh.getMaxTiles();
    }

    /** A tile's bytes, or null for an empty slot. */
    public byte[] write(int slot) {
        MeshTile tile = mesh.getTile(slot);
        if (tile.data == null) {
            return null;
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new MeshDataWriter().write(out, tile.data, ByteOrder.LITTLE_ENDIAN, false);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Writing a tile to memory failed", e);
        }
    }

    /** A tile from the bytes at the buffer's position, which moves past them. */
    public static BuiltTile read(ByteBuffer littleEndian) throws IOException {
        return new BuiltTile(new MeshDataReader().read(littleEndian, TileBuild.VERTS_PER_POLY));
    }

    public static int tileX(BuiltTile tile) {
        return tile.data.header.x;
    }

    public static int tileZ(BuiltTile tile) {
        return tile.data.header.y;
    }
}
