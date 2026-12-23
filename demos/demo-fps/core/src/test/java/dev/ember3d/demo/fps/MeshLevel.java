package dev.ember3d.demo.fps;

import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshSettings;

/** Floors and blocks as input for a navmesh. */
final class MeshLevel {

    private final NavInput input = new NavInput();

    MeshLevel floor(float x0, float y, float z0, float x1, float z1) {
        input.addTriangles(new float[] {x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0}, 4,
                new int[] {0, 1, 2, 0, 2, 3}, 6, NavAreas.GROUND);
        return this;
    }

    MeshLevel box(float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] v = {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1};
        int[] t = {4, 7, 6, 4, 6, 5, 0, 4, 5, 0, 5, 1, 1, 5, 6, 1, 6, 2, 2, 6, 7, 2, 7, 3, 3, 7, 4, 3, 4, 0};
        input.addTriangles(v, 8, t, t.length, NavAreas.GROUND);
        return this;
    }

    NavMesh build() {
        return new NavMeshBuilder(new NavMeshSettings()).build(input);
    }
}
