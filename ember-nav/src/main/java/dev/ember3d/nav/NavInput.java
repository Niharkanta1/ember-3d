package dev.ember3d.nav;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.InputData;

/**
 * What a navmesh is built from, in world space: triangles and height grids with an area each, volumes that change the
 * area inside them, and off-mesh links. Keep one and {@link #clear} it between builds. Not for each frame.
 *
 * <pre>{@code
 * NavInput input = new NavInput();
 * input.addTriangles(vertices, vertexCount, indices, indexCount, NavAreas.GROUND);
 * input.markBox(pool, NavAreas.WATER);
 * input.addLink(ledgeTop, ledgeFoot, 0.5f, false, NavLinkKind.DROP, 0);
 * NavMesh mesh = new NavMeshBuilder(new NavMeshSettings()).build(input);
 * }</pre>
 */
@PublicApi
public final class NavInput {

    final InputData data = new InputData();
    private final Vector3 point = new Vector3();
    /** How far below its top a walked solid's inside ends, metres: the top itself must stay. */
    private static final float UNDER_TOP = 0.5f;

    /** {@link #addTriangles(float[], int, int[], int, Matrix4, int)} for vertices already in world space. */
    public void addTriangles(float[] vertices, int vertexCount, int[] indices, int indexCount, int area) {
        addTriangles(vertices, vertexCount, indices, indexCount, null, area);
    }

    /**
     * Adds triangles with their front (counter-clockwise, as models have it) on the outside: only a front that looks up
     * is walked, so the underside of a floor is not. Add walls and boxes too, they are what agents keep from.
     *
     * @param vertices x, y, z for each vertex
     * @param indexCount three for each triangle
     * @param transform places the vertices in the world; null if they are there already
     * @param area {@link NavAreas}; {@link NavAreas#NONE} blocks without being walked on
     */
    public void addTriangles(float[] vertices, int vertexCount, int[] indices, int indexCount, Matrix4 transform,
            int area) {
        NavAreas.check(area);
        if (indexCount % 3 != 0) {
            throw new IllegalArgumentException("indexCount must be three for each triangle, not " + indexCount);
        }
        for (int i = 0; i < indexCount; i++) {
            if (indices[i] < 0 || indices[i] >= vertexCount) {
                throw new IllegalArgumentException("Index " + i + " names vertex " + indices[i] + " of "
                        + vertexCount);
            }
        }
        int first = data.vertices.size / 3;
        for (int i = 0; i < vertexCount; i++) {
            point.set(vertices[i * 3], vertices[i * 3 + 1], vertices[i * 3 + 2]);
            if (transform != null) {
                point.mul(transform);
            }
            if (!Float.isFinite(point.x + point.y + point.z)) {
                data.vertices.setSize(first * 3);
                throw new IllegalArgumentException("Vertex " + i + " is not finite: " + point);
            }
            data.vertex(point.x, point.y, point.z);
        }
        // A mirroring transform turns every triangle's front to the back.
        boolean mirrored = transform != null && transform.det3x3() < 0f;
        for (int i = 0; i < indexCount; i += 3) {
            int b = first + indices[i + 1];
            int c = first + indices[i + 2];
            data.triangle(first + indices[i], mirrored ? c : b, mirrored ? b : c, area);
        }
    }

    /**
     * {@link #addTriangles(float[], int, int[], int, Matrix4, int)} for things that are solid, such as walls, blocks
     * and props: inside them nothing is walked, not even a floor that goes through a hollow box. That holds for parts
     * that are closed and convex; of others only the surface counts.
     */
    public void addSolid(float[] vertices, int vertexCount, int[] indices, int indexCount, Matrix4 transform,
            int area) {
        int first = data.vertices.size;
        int firstIndex = data.triangles.size;
        addTriangles(vertices, vertexCount, indices, indexCount, transform, area);
        for (NavSolids.Solid solid : NavSolids.find(data.vertices.items, first / 3, vertexCount,
                data.triangles.items, firstIndex, indexCount)) {
            // The top itself is as its triangles say, so that a floor or a doorway that lies on a wall stays.
            float top = solid.maxY() - UNDER_TOP;
            boolean high = top - solid.minY() >= UNDER_TOP;
            if (area == NavAreas.NONE) {
                markPrism(solid.outline(), solid.minY(), high ? top : solid.maxY(), NavAreas.NONE);
            } else if (solid.flatTop() && high) {
                markPrism(solid.outline(), solid.minY(), top, NavAreas.NONE);
            }
        }
    }

    /**
     * Adds a grid of heights as ground, row by row along X. A height that is not a number leaves a hole.
     *
     * @param originX where the first sample lies; as {@code originZ}
     * @param spacing metres between samples
     * @param heights {@code samplesX * samplesZ} heights, the one at (x, z) at {@code z * samplesX + x}
     */
    public void addHeights(float originX, float originZ, float spacing, int samplesX, int samplesZ, float[] heights,
            int area) {
        NavAreas.check(area);
        addHeights(originX, originZ, spacing, samplesX, samplesZ, heights, (x, z) -> area);
    }

    /** The area of a cell of heights, or -1 for none. */
    interface CellArea {
        int of(int x, int z);
    }

    void addHeights(float originX, float originZ, float spacing, int samplesX, int samplesZ, float[] heights,
            CellArea areas) {
        if (!(spacing > 0f) || samplesX < 2 || samplesZ < 2 || heights.length < samplesX * samplesZ) {
            throw new IllegalArgumentException("Heights need a spacing above 0 and at least 2 x 2 samples, not "
                    + samplesX + " x " + samplesZ + " from " + heights.length + " at " + spacing + " m");
        }
        int first = data.vertices.size / 3;
        for (int z = 0; z < samplesZ; z++) {
            for (int x = 0; x < samplesX; x++) {
                data.vertex(originX + x * spacing, heights[z * samplesX + x], originZ + z * spacing);
            }
        }
        for (int z = 0; z < samplesZ - 1; z++) {
            for (int x = 0; x < samplesX - 1; x++) {
                int i = z * samplesX + x;
                int area = areas.of(x, z);
                if (area < 0) {
                    continue;
                }
                // Split from -X, -Z to +X, +Z, as the generated ground is drawn (F3-078).
                ground(heights, first, i, i + samplesX, i + samplesX + 1, area);
                ground(heights, first, i, i + samplesX + 1, i + 1, area);
            }
        }
    }

    private void ground(float[] heights, int first, int a, int b, int c, int area) {
        if (Float.isFinite(heights[a] + heights[b] + heights[c])) {
            data.triangle(first + a, first + b, first + c, area);
        }
    }

    /**
     * Gives the walkable ground inside a box an area: water, a door, or {@link NavAreas#NONE} for "not here". The
     * agent's radius is not kept from its edges. A later mark goes over an earlier one.
     */
    public void markBox(BoundingBox box, int area) {
        markPrism(new float[] {box.min.x, box.min.z, box.max.x, box.min.z, box.max.x, box.max.z, box.min.x,
                box.max.z}, box.min.y, box.max.y, area);
    }

    /** {@link #markBox} for an outline of at least three points on the XZ plane (x, z, x, z, ...). */
    public void markPrism(float[] xzOutline, float minY, float maxY, int area) {
        NavAreas.check(area);
        if (xzOutline.length < 6 || xzOutline.length % 2 != 0) {
            throw new IllegalArgumentException("An outline needs at least three points of x and z, not "
                    + xzOutline.length + " numbers");
        }
        if (!(minY <= maxY)) {
            throw new IllegalArgumentException("The volume's heights are the wrong way round: " + minY + " to "
                    + maxY);
        }
        data.volumes.add(new InputData.Volume(xzOutline.clone(), minY, maxY, area));
    }

    /**
     * Joins two places the mesh does not: a drop, a jump, a ladder.
     *
     * @param radius how far from walkable ground each end may be, metres
     * @param bothWays false: only from start to end
     * @param userId a number of the game's own, given back when the link is reached
     */
    public void addLink(Vector3 start, Vector3 end, float radius, boolean bothWays, NavLinkKind kind, int userId) {
        if (!(radius > 0f)) {
            throw new IllegalArgumentException("A link's radius must be above 0, not " + radius);
        }
        data.linkEnds.add(start.x, start.y, start.z);
        data.linkEnds.add(end.x, end.y, end.z);
        data.linkRadii.add(radius);
        data.linkBothWays.add(bothWays ? 1 : 0);
        data.linkKinds.add(kind.ordinal());
        data.linkIds.add(userId);
    }

    /** Triangles added so far. */
    public int triangleCount() {
        return data.areas.size;
    }

    /**
     * A number for everything in here; a change gives another one. The same on every device, so a baked mesh knows its
     * level ({@link NavMeshBytes#readBaked}).
     */
    public long hash() {
        return data.hash();
    }

    /** Takes over a copy of another input, for {@link NavBuilds#request}. */
    public void set(NavInput other) {
        data.set(other.data);
    }

    /** Forgets everything and keeps the memory. */
    public void clear() {
        data.clear();
    }

    /** The box around all triangles; not valid ({@link BoundingBox#isValid}) when there are none. */
    public BoundingBox bounds(BoundingBox out) {
        if (triangleCount() == 0) {
            return out.inf();
        }
        out.min.set(data.minX, data.minY, data.minZ);
        out.max.set(data.maxX, data.maxY, data.maxZ);
        out.update();
        return out;
    }
}
