package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLinkKind;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshSettings;

/** A level of floors, blocks and slopes along X, as input for a navmesh and as floors for characters. */
final class MeshLevel implements HeightCharacters.Floors {

    /** x0, z0, x1, z1, the height at x0 and at x1. */
    private final Array<float[]> tops = new Array<>();
    private final NavInput input = new NavInput();

    MeshLevel floor(float x0, float y, float z0, float x1, float z1) {
        return slope(x0, y, z0, x1, y, z1);
    }

    /** From height y0 at x0 to y1 at x1. */
    MeshLevel slope(float x0, float y0, float z0, float x1, float y1, float z1) {
        input.addTriangles(new float[] {x0, y0, z0, x0, y0, z1, x1, y1, z1, x1, y1, z0}, 4,
                new int[] {0, 1, 2, 0, 2, 3}, 6, NavAreas.GROUND);
        tops.add(new float[] {x0, z0, x1, z1, y0, y1});
        return this;
    }

    MeshLevel box(float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] v = {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1};
        int[] t = {4, 7, 6, 4, 6, 5, 0, 4, 5, 0, 5, 1, 1, 5, 6, 1, 6, 2, 2, 6, 7, 2, 7, 3, 3, 7, 4, 3, 4, 0};
        input.addTriangles(v, 8, t, t.length, NavAreas.GROUND);
        tops.add(new float[] {x0, z0, x1, z1, y1, y1});
        return this;
    }

    MeshLevel link(Vector3 start, Vector3 end, NavLinkKind kind, int id) {
        input.addLink(start, end, 0.5f, false, kind, id);
        return this;
    }

    NavMesh build() {
        return new NavMeshBuilder(new NavMeshSettings()).build(input);
    }

    @Override
    public void at(float x, float z, FloatArray out) {
        for (int i = 0; i < tops.size; i++) {
            float[] t = tops.get(i);
            if (x >= t[0] && x < t[2] && z >= t[1] && z < t[3]) {
                out.add(t[4] + (t[5] - t[4]) * (x - t[0]) / (t[2] - t[0]));
            }
        }
    }

    /**
     * F3-095's test level: 48 x 48 m from -16 to 32, a platform 3 m high with a slope, one without a way up, steps of
     * 0.3 and 0.6 m, and a bridge 4 m over a road.
     */
    static MeshLevel test() {
        float ramp = 4f / (float) Math.tan(Math.toRadians(20f));
        float up = 3f / (float) Math.tan(Math.toRadians(20f));
        return new MeshLevel().floor(-16f, 0f, -16f, 32f, 32f)
                .box(-15f, 0f, -14f, -9f, 3f, -4f).slope(-9f, 3f, -14f, -9f + up, 0f, -4f)
                .box(25f, 0f, -14f, 31f, 3f, -4f)
                .box(6f, 0f, -12f, 12f, 0.3f, -6f).box(16f, 0f, -12f, 22f, 0.6f, -6f)
                .box(2f, 3.7f, 14f, 14f, 4f, 20f)
                .slope(2f - ramp, 0f, 14f, 2f, 4f, 20f).slope(14f, 4f, 14f, 14f + ramp, 0f, 20f);
    }
}
