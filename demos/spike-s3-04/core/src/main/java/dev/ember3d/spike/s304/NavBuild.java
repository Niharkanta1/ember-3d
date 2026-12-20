package dev.ember3d.spike.s304;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteOrder;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshBuilder;
import org.recast4j.detour.NavMeshDataCreateParams;
import org.recast4j.detour.NavMeshParams;
import org.recast4j.detour.OffMeshConnection;
import org.recast4j.detour.Poly;
import org.recast4j.detour.io.MeshSetReader;
import org.recast4j.detour.io.MeshSetWriter;
import org.recast4j.recast.AreaModification;
import org.recast4j.recast.Recast;
import org.recast4j.recast.RecastBuilder;
import org.recast4j.recast.RecastBuilder.RecastBuilderResult;
import org.recast4j.recast.RecastBuilderConfig;
import org.recast4j.recast.RecastConfig;
import org.recast4j.recast.RecastConstants.PartitionType;
import org.recast4j.recast.PolyMesh;
import org.recast4j.recast.PolyMeshDetail;
import org.recast4j.recast.geom.SimpleInputGeomProvider;

/** Building navmeshes with recast4j for a human-sized agent (F3-095's defaults). */
final class NavBuild {

    static final float CELL_HEIGHT = 0.2f;
    static final float AGENT_HEIGHT = 1.8f;
    static final float AGENT_RADIUS = 0.4f;
    static final float AGENT_CLIMB = 0.4f;
    static final float AGENT_SLOPE = 45f;
    static final int VERTS_PER_POLY = 6;
    static final int GROUND = 1;
    static final int WALK = 1;

    final float cellSize;
    final float tileSize;
    final RecastConfig config;
    private final RecastBuilder builder = new RecastBuilder();

    /** {@code tileSize} in metres, 0 for one solo mesh. */
    NavBuild(float cellSize, float tileSize) {
        this.cellSize = cellSize;
        this.tileSize = tileSize;
        boolean tiled = tileSize > 0f;
        int cells = tiled ? Math.round(tileSize / cellSize) : 0;
        config = new RecastConfig(tiled, cells, cells, tiled ? RecastConfig.calcBorder(AGENT_RADIUS, cellSize) : 0,
                PartitionType.WATERSHED, cellSize, CELL_HEIGHT, AGENT_SLOPE, true, true, true, AGENT_HEIGHT,
                AGENT_RADIUS, AGENT_CLIMB, 2f * 2f, 6f * 6f, 12f, 1.3f, VERTS_PER_POLY, true, 6f, 1f,
                new AreaModification(GROUND));
    }

    static SimpleInputGeomProvider input(Geometry geometry) {
        return new SimpleInputGeomProvider(geometry.vertexArray(), geometry.triangleArray());
    }

    /** Builds one solo mesh with the drop link. */
    NavMesh solo(SimpleInputGeomProvider input, boolean dropLink) {
        RecastBuilderResult result = builder.build(input,
                new RecastBuilderConfig(config, input.getMeshBoundsMin(), input.getMeshBoundsMax()));
        MeshData data = meshData(result, 0, 0, dropLink);
        return new NavMesh(data, VERTS_PER_POLY, 0);
    }

    /** An empty tiled mesh over the bounds. */
    NavMesh tiled(float[] boundsMin, float[] boundsMax) {
        int[] count = Recast.calcTileCount(boundsMin, boundsMax, cellSize, config.tileSizeX, config.tileSizeZ);
        NavMeshParams params = new NavMeshParams();
        System.arraycopy(boundsMin, 0, params.orig, 0, 3);
        params.tileWidth = config.tileSizeX * cellSize;
        params.tileHeight = config.tileSizeZ * cellSize;
        params.maxTiles = Math.max(64, count[0] * count[1] * 2);
        params.maxPolys = 1 << 14;
        return new NavMesh(params, VERTS_PER_POLY);
    }

    int[] tileCount(float[] boundsMin, float[] boundsMax) {
        return Recast.calcTileCount(boundsMin, boundsMax, cellSize, config.tileSizeX, config.tileSizeZ);
    }

    /** One tile's data over the whole input's bounds, or null when the tile has no polygons. */
    MeshData tile(SimpleInputGeomProvider input, float[] boundsMin, float[] boundsMax, int tileX, int tileZ,
            boolean dropLink) {
        RecastBuilderResult result = builder.build(input,
                new RecastBuilderConfig(config, boundsMin, boundsMax, tileX, tileZ));
        return meshData(result, tileX, tileZ, dropLink);
    }

    private MeshData meshData(RecastBuilderResult result, int tileX, int tileZ, boolean dropLink) {
        PolyMesh mesh = result.getMesh();
        if (mesh.npolys == 0) {
            return null;
        }
        for (int i = 0; i < mesh.npolys; i++) {
            mesh.flags[i] = WALK;
        }
        NavMeshDataCreateParams params = new NavMeshDataCreateParams();
        params.verts = mesh.verts;
        params.vertCount = mesh.nverts;
        params.polys = mesh.polys;
        params.polyAreas = mesh.areas;
        params.polyFlags = mesh.flags;
        params.polyCount = mesh.npolys;
        params.nvp = mesh.nvp;
        PolyMeshDetail detail = result.getMeshDetail();
        params.detailMeshes = detail.meshes;
        params.detailVerts = detail.verts;
        params.detailVertsCount = detail.nverts;
        params.detailTris = detail.tris;
        params.detailTriCount = detail.ntris;
        params.walkableHeight = AGENT_HEIGHT;
        params.walkableRadius = AGENT_RADIUS;
        params.walkableClimb = AGENT_CLIMB;
        params.bmin = mesh.bmin;
        params.bmax = mesh.bmax;
        params.cs = cellSize;
        params.ch = CELL_HEIGHT;
        params.tileX = tileX;
        params.tileZ = tileZ;
        params.buildBvTree = true;
        if (dropLink) {
            params.offMeshConVerts = new float[] {TestLevel.DROP_START[0], TestLevel.DROP_START[1],
                    TestLevel.DROP_START[2], TestLevel.DROP_END[0], TestLevel.DROP_END[1], TestLevel.DROP_END[2]};
            params.offMeshConRad = new float[] {0.5f};
            params.offMeshConFlags = new int[] {WALK};
            params.offMeshConAreas = new int[] {GROUND};
            params.offMeshConDir = new int[] {0};
            params.offMeshConUserID = new int[] {7};
            params.offMeshConCount = 1;
        }
        return NavMeshBuilder.createNavMeshData(params);
    }

    /** A hash of every tile's vertices and polygons: the same mesh on every device? */
    static long hash(NavMesh mesh) {
        long h = 1125899906842597L;
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshTile tile = mesh.getTile(i);
            if (tile == null || tile.data == null || tile.data.header == null) {
                continue;
            }
            h = h * 31 + tile.data.header.x * 7919 + tile.data.header.y;
            for (float v : tile.data.verts) {
                h = h * 31 + Math.round(v * 1000f);
            }
            for (int p = 0; p < tile.data.header.polyCount; p++) {
                Poly poly = tile.data.polys[p];
                h = h * 31 + poly.vertCount * 131 + poly.getArea();
                for (int k = 0; k < poly.vertCount; k++) {
                    h = h * 31 + poly.verts[k];
                }
            }
            if (tile.data.offMeshCons != null) {
                for (OffMeshConnection link : tile.data.offMeshCons) {
                    h = h * 31 + link.userId;
                }
            }
        }
        return h;
    }

    static int polygons(NavMesh mesh) {
        int n = 0;
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshTile tile = mesh.getTile(i);
            if (tile != null && tile.data != null && tile.data.header != null) {
                n += tile.data.header.polyCount;
            }
        }
        return n;
    }

    static byte[] write(NavMesh mesh) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new MeshSetWriter().write(out, mesh, ByteOrder.LITTLE_ENDIAN, false);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static NavMesh read(byte[] bytes) {
        try {
            return new MeshSetReader().read(new ByteArrayInputStream(bytes), VERTS_PER_POLY);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
