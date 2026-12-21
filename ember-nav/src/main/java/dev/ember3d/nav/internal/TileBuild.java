package dev.ember3d.nav.internal;

import dev.ember3d.nav.NavMeshSettings;
import java.util.ArrayList;
import java.util.List;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.NavMeshBuilder;
import org.recast4j.detour.NavMeshDataCreateParams;
import org.recast4j.recast.AreaModification;
import org.recast4j.recast.ConvexVolume;
import org.recast4j.recast.Heightfield;
import org.recast4j.recast.PolyMesh;
import org.recast4j.recast.PolyMeshDetail;
import org.recast4j.recast.RecastBuilder;
import org.recast4j.recast.RecastBuilder.RecastBuilderResult;
import org.recast4j.recast.RecastConfig;
import org.recast4j.recast.RecastConstants.PartitionType;
import org.recast4j.recast.RecastRasterization;
import org.recast4j.recast.Telemetry;

/**
 * Builds navmesh data with Recast. Holds no state between builds, so several threads may use one, each with its own
 * input. The triangles are rasterized here and not by the library's builder, which knows one area for all of them.
 */
public final class TileBuild {

    static final int VERTS_PER_POLY = 6;
    /** Flag of every ground polygon; a link's is {@code LINK_FLAG << kind}. */
    static final int WALK_FLAG = 1;
    static final int LINK_FLAG = 2;
    /** Set while a polygon or link is switched off; far above the links' flags. */
    static final int OFF_FLAG = 1 << 14;
    /** Regions below this size are joined with a neighbour, metres of side. */
    private static final float MERGE_REGION_SIZE = 6f;
    /** Keeps 0.4 m / 0.2 m from counting as 1.99 or 2.01 cells. */
    private static final float ROUNDING = 1e-3f;

    private final NavMeshSettings settings;
    private final float cellSize;
    private final RecastConfig config;
    private final float minNormalY;

    /** @param settings checked by the caller, and not changed after this */
    public TileBuild(NavMeshSettings settings) {
        this.settings = settings;
        boolean tiled = settings.tileSize > 0f;
        int cells = tiled ? Math.round(settings.tileSize / settings.cellSize) : 0;
        cellSize = tiled ? settings.tileSize / cells : settings.cellSize;
        minNormalY = (float) StrictMath.cos(StrictMath.toRadians(settings.agentMaxSlope));
        float radius = settings.agentRadius - cellSize * ROUNDING;
        float height = settings.agentHeight - settings.cellHeight * ROUNDING;
        float climb = settings.agentClimb + settings.cellHeight * ROUNDING;
        config = new RecastConfig(tiled, cells, cells, tiled ? RecastConfig.calcBorder(radius, cellSize) : 0,
                PartitionType.WATERSHED, cellSize, settings.cellHeight, settings.agentMaxSlope, true, true, true,
                height, radius, climb, settings.minRegionSize * settings.minRegionSize,
                MERGE_REGION_SIZE * MERGE_REGION_SIZE, settings.maxEdgeLength, settings.maxEdgeError, VERTS_PER_POLY,
                true, settings.detailSampleDistance, settings.detailSampleMaxError, new AreaModification(1));
    }

    /** One tile, or null when nothing in it can be walked. */
    public BuiltTile tile(InputData input, int tileX, int tileZ) {
        float border = config.borderSize * cellSize;
        int cells = config.tileSizeX + 2 * config.borderSize;
        return build(input, tileX, tileZ, tileX * settings.tileSize - border, tileZ * settings.tileSize - border, cells,
                cells);
    }

    /** The whole input as one mesh, or null when nothing in it can be walked. */
    public BuiltTile solo(InputData input) {
        if (input.areas.size == 0) {
            return null;
        }
        return build(input, 0, 0, input.minX, input.minZ, cellsOver(input.maxX - input.minX),
                cellsOver(input.maxZ - input.minZ));
    }

    private int cellsOver(float length) {
        return Math.max(1, (int) (length / cellSize + 0.5f));
    }

    private BuiltTile build(InputData input, int tileX, int tileZ, float x, float z, int cellsX, int cellsZ) {
        float maxX = x + cellsX * cellSize;
        float maxZ = z + cellsZ * cellSize;
        int[] triangles = new int[input.triangles.size];
        int[] areas = new int[input.areas.size];
        int count = trianglesOver(input, x, z, maxX, maxZ, triangles, areas);
        if (count == 0) {
            return null;
        }
        // Whole cell heights from the world's zero, so a tile does not depend on how deep its input goes.
        float ch = settings.cellHeight;
        float minY = (float) Math.floor(input.minY / ch) * ch;
        Telemetry telemetry = new Telemetry();
        Heightfield field = new Heightfield(cellsX, cellsZ, new float[] {x, minY, z},
                new float[] {maxX, input.maxY + ch, maxZ}, cellSize, ch, config.borderSize);
        RecastRasterization.rasterizeTriangles(field, input.vertices.items, triangles, areas, count,
                config.walkableClimb, telemetry);
        List<ConvexVolume> volumes = volumes(input);
        RecastBuilderResult result = new RecastBuilder().build(tileX, tileZ, () -> volumes, config, field, telemetry);
        MeshData data = meshData(result, input, tileX, tileZ);
        return data == null ? null : new BuiltTile(data);
    }

    /** Collects the triangles over a rectangle; returns how many, or 0 when none of them can be walked. */
    private int trianglesOver(InputData input, float minX, float minZ, float maxX, float maxZ, int[] triangles,
            int[] areas) {
        float[] v = input.vertices.items;
        int[] all = input.triangles.items;
        int count = 0;
        boolean walkable = false;
        for (int t = 0; t < input.areas.size; t++) {
            int a = all[t * 3] * 3;
            int b = all[t * 3 + 1] * 3;
            int c = all[t * 3 + 2] * 3;
            if (Math.max(v[a], Math.max(v[b], v[c])) < minX || Math.min(v[a], Math.min(v[b], v[c])) > maxX
                    || Math.max(v[a + 2], Math.max(v[b + 2], v[c + 2])) < minZ
                    || Math.min(v[a + 2], Math.min(v[b + 2], v[c + 2])) > maxZ) {
                continue;
            }
            triangles[count * 3] = all[t * 3];
            triangles[count * 3 + 1] = all[t * 3 + 1];
            triangles[count * 3 + 2] = all[t * 3 + 2];
            int area = flatEnough(v, a, b, c) ? input.areas.items[t] : 0;
            areas[count] = area;
            walkable |= area != 0;
            count++;
        }
        return walkable ? count : 0;
    }

    private boolean flatEnough(float[] v, int a, int b, int c) {
        float x0 = v[b] - v[a];
        float y0 = v[b + 1] - v[a + 1];
        float z0 = v[b + 2] - v[a + 2];
        float x1 = v[c] - v[a];
        float y1 = v[c + 1] - v[a + 1];
        float z1 = v[c + 2] - v[a + 2];
        float nx = y0 * z1 - z0 * y1;
        float ny = z0 * x1 - x0 * z1;
        float nz = x0 * y1 - y0 * x1;
        return ny > minNormalY * (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
    }

    private List<ConvexVolume> volumes(InputData input) {
        List<ConvexVolume> volumes = new ArrayList<>(input.volumes.size);
        for (int i = 0; i < input.volumes.size; i++) {
            InputData.Volume from = input.volumes.get(i);
            ConvexVolume volume = new ConvexVolume();
            volume.verts = new float[from.outline().length / 2 * 3];
            for (int k = 0; k < from.outline().length / 2; k++) {
                volume.verts[k * 3] = from.outline()[k * 2];
                volume.verts[k * 3 + 2] = from.outline()[k * 2 + 1];
            }
            volume.hmin = from.minY();
            // A floor's surface lies in the cell above it: a volume that ends at the floor still marks it.
            volume.hmax = from.maxY() + settings.cellHeight;
            volume.areaMod = new AreaModification(from.area());
            volumes.add(volume);
        }
        return volumes;
    }

    private MeshData meshData(RecastBuilderResult result, InputData input, int tileX, int tileZ) {
        PolyMesh mesh = result.getMesh();
        if (mesh.npolys == 0) {
            return null;
        }
        for (int i = 0; i < mesh.npolys; i++) {
            mesh.flags[i] = WALK_FLAG;
        }
        PolyMeshDetail detail = result.getMeshDetail();
        NavMeshDataCreateParams params = new NavMeshDataCreateParams();
        params.verts = mesh.verts;
        params.vertCount = mesh.nverts;
        params.polys = mesh.polys;
        params.polyAreas = mesh.areas;
        params.polyFlags = mesh.flags;
        params.polyCount = mesh.npolys;
        params.nvp = mesh.nvp;
        params.detailMeshes = detail.meshes;
        params.detailVerts = detail.verts;
        params.detailVertsCount = detail.nverts;
        params.detailTris = detail.tris;
        params.detailTriCount = detail.ntris;
        params.walkableHeight = settings.agentHeight;
        params.walkableRadius = settings.agentRadius;
        params.walkableClimb = settings.agentClimb;
        params.bmin = mesh.bmin;
        params.bmax = mesh.bmax;
        params.cs = cellSize;
        params.ch = settings.cellHeight;
        params.tileX = tileX;
        params.tileZ = tileZ;
        params.buildBvTree = true;
        links(input, params);
        liftLinks(params);
        MeshData data = NavMeshBuilder.createNavMeshData(params);
        if (data == null) {
            throw new IllegalStateException("The ground has " + mesh.nverts + " corners, too many for one "
                    + (config.useTiles ? "tile: make tileSize smaller" : "solo mesh: set a tileSize"));
        }
        return data;
    }

    /**
     * The library drops a link that starts more than a climb under the tile's lowest ground, which it measures up to two
     * cells above the real one: a link right on the ground was kept or lost by rounding. Such starts are lifted.
     */
    private void liftLinks(NavMeshDataCreateParams params) {
        float lowest = Float.MAX_VALUE;
        for (int i = 0; i < params.detailVertsCount; i++) {
            lowest = Math.min(lowest, params.detailVerts[i * 3 + 1]);
        }
        float limit = lowest - settings.agentClimb;
        for (int i = 0; i < params.offMeshConCount; i++) {
            float y = params.offMeshConVerts[i * 6 + 1];
            if (y < limit && y >= limit - 2f * settings.cellHeight) {
                params.offMeshConVerts[i * 6 + 1] = limit + 0.001f;
            }
        }
    }

    /** All links; the library keeps those that start in the tile. */
    private void links(InputData input, NavMeshDataCreateParams params) {
        int count = input.linkRadii.size;
        params.offMeshConCount = count;
        params.offMeshConVerts = input.linkEnds.toArray();
        params.offMeshConRad = input.linkRadii.toArray();
        params.offMeshConDir = input.linkBothWays.toArray();
        params.offMeshConUserID = input.linkIds.toArray();
        params.offMeshConFlags = new int[count];
        params.offMeshConAreas = new int[count];
        for (int i = 0; i < count; i++) {
            params.offMeshConFlags[i] = LINK_FLAG << input.linkKinds.get(i);
            params.offMeshConAreas[i] = 1;   // NavAreas.GROUND: what a link costs is its length
        }
    }
}
