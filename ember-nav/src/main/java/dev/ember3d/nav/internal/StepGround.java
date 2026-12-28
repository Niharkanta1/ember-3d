/*
 * This file is a changed version of parts of recast4j 1.5.12 (org.recast4j.detour.crowd), which is itself a Java
 * version of Recast and Detour. Their notice:
 *
 * Copyright (c) 2009-2010 Mikko Mononen
 * recast4j Copyright (c) 2015-2021 Piotr Piastucki
 *
 * This software is provided 'as-is', without any express or implied warranty. In no event will the authors be held
 * liable for any damages arising from the use of this software.
 * Permission is granted to anyone to use this software for any purpose, including commercial applications, and to
 * alter it and redistribute it freely, subject to the following restrictions:
 * 1. The origin of this software must not be misrepresented; you must not claim that you wrote the original software.
 *    If you use this software in a product, an acknowledgment in the product documentation would be appreciated but
 *    is not required.
 * 2. Altered source versions must be plainly marked as such, and must not be misrepresented as being the original
 *    software.
 * 3. This notice may not be removed or altered from any source distribution.
 */
package dev.ember3d.nav.internal;

import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.Poly;
import org.recast4j.detour.PolyDetail;
import org.recast4j.detour.Result;
import org.recast4j.detour.Tupple2;

/** The polygon an agent is on, looked up once, for the many steps in which it stays on it. */
final class StepGround {

    private static final float FLAT = 1e-4f;

    private final NavMesh mesh;
    private long polygon;
    private MeshData data;
    private Poly poly;

    StepGround(NavMesh mesh) {
        this.mesh = mesh;
    }

    /** After tiles came or went. */
    void forget() {
        polygon = 0L;
        data = null;
        poly = null;
    }

    /**
     * Whether a point lies over a polygon, seen from above; its height there is then written into the point. False as
     * well where that is not told so simply.
     */
    boolean stand(long ref, float[] at) {
        if (ref != polygon) {
            forget();
            Result<Tupple2<MeshTile, Poly>> found = mesh.getTileAndPolyByRef(ref);
            if (found.failed()) {
                return false;
            }
            polygon = ref;
            data = found.result.first.data;
            poly = found.result.second;
        }
        return poly != null && poly.getType() == Poly.DT_POLYTYPE_GROUND && inside(at) && height(at);
    }

    private boolean inside(float[] at) {
        float[] v = data.verts;
        boolean in = false;
        for (int i = 0, j = poly.vertCount - 1; i < poly.vertCount; j = i++) {
            int a = poly.verts[i] * 3;
            int b = poly.verts[j] * 3;
            if (v[a + 2] > at[2] != v[b + 2] > at[2]
                    && at[0] < (v[b] - v[a]) * (at[2] - v[a + 2]) / (v[b + 2] - v[a + 2]) + v[a]) {
                in = !in;
            }
        }
        return in;
    }

    private boolean height(float[] at) {
        if (data.detailMeshes == null) {
            return false;
        }
        PolyDetail detail = data.detailMeshes[poly.index];
        for (int i = 0; i < detail.triCount; i++) {
            int t = (detail.triBase + i) * 4;
            if (triangle(at, detail, data.detailTris[t], data.detailTris[t + 1], data.detailTris[t + 2])) {
                return true;
            }
        }
        return false;
    }

    private boolean triangle(float[] at, PolyDetail detail, int i, int j, int k) {
        float[] a = corners(i);
        float[] b = corners(j);
        float[] c = corners(k);
        int ia = first(detail, i);
        int ib = first(detail, j);
        int ic = first(detail, k);
        float cx = c[ic] - a[ia];
        float cz = c[ic + 2] - a[ia + 2];
        float bx = b[ib] - a[ia];
        float bz = b[ib + 2] - a[ia + 2];
        float px = at[0] - a[ia];
        float pz = at[2] - a[ia + 2];
        float whole = cx * bz - cz * bx;
        if (Math.abs(whole) < FLAT) {
            return false;
        }
        float u = bz * px - bx * pz;
        float v = cx * pz - cz * px;
        if (whole < 0f) {
            whole = -whole;
            u = -u;
            v = -v;
        }
        if (u < 0f || v < 0f || u + v > whole) {
            return false;
        }
        at[1] = a[ia + 1] + ((c[ic + 1] - a[ia + 1]) * u + (b[ib + 1] - a[ia + 1]) * v) / whole;
        return true;
    }

    /** A detail triangle's corner is one of the polygon's own, or one more. */
    private float[] corners(int corner) {
        return corner < poly.vertCount ? data.verts : data.detailVerts;
    }

    private int first(PolyDetail detail, int corner) {
        return (corner < poly.vertCount ? poly.verts[corner] : detail.vertBase + corner - poly.vertCount) * 3;
    }
}
