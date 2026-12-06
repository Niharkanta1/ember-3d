package dev.ember3d.collision;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntSet;

/**
 * One collider's shape in world space (F3-023), rebuilt from its entity's world matrix: a circle, or a convex polygon
 * wound counter-clockwise (in X right, Z up) with outward edge normals. Package-private; pooled by {@link Collision}.
 */
final class Body {

    int entity;
    boolean circle;
    float cx;
    float cz;
    float r;
    /** Polygon corners and edge normals (edge i runs from corner i to i + 1). */
    float[] px = new float[8];
    float[] pz = new float[8];
    float[] nx = new float[8];
    float[] nz = new float[8];
    int count;
    float minX;
    float minZ;
    float maxX;
    float maxZ;
    float bottom;
    float top;
    int layer;
    int mask;
    boolean trigger;
    boolean mover;
    /** Grid cell range it is stored in; {@link #indexed} when stored. */
    int cellX0;
    int cellZ0;
    int cellX1;
    int cellZ1;
    boolean indexed;
    int syncStamp;
    int queryStamp;
    int castStamp;
    /** Whether the collider's data is usable (problems are logged once and the body skipped). */
    boolean valid;
    boolean reported;
    /** Triggers only: what was inside after the last step. */
    IntSet inside;

    private static final float[] CORNER_X = {-1f, 1f, 1f, -1f};
    private static final float[] CORNER_Z = {-1f, -1f, 1f, 1f};

    /**
     * Rebuilds the shape from the collider and the entity's world matrix; returns a problem, or null.
     */
    String build(Collider c, Matrix4 world) {
        float[] m = world.val;
        float a = m[Matrix4.M00];
        float b = m[Matrix4.M02];
        float cc = m[Matrix4.M20];
        float d = m[Matrix4.M22];
        float ox = m[Matrix4.M03];
        float oy = m[Matrix4.M13];
        float oz = m[Matrix4.M23];
        if (c.layer < 0 || c.layer > 31) {
            return "Collider.layer must be 0-31 (was " + c.layer + ")";
        }
        if (!(c.maxY >= c.minY)) {
            return "Collider.maxY must not be below minY (" + c.minY + " .. " + c.maxY + ")";
        }
        layer = c.layer;
        mask = c.mask;
        trigger = c.trigger;
        bottom = oy + c.minY;
        top = oy + c.maxY;
        Collider.Shape shape = c.shape == null ? Collider.Shape.CIRCLE : c.shape;
        switch (shape) {
            case CIRCLE -> {
                if (!(c.radius >= 0f)) {
                    return "Collider.radius must be 0 or more (was " + c.radius + ")";
                }
                circle = true;
                count = 0;
                cx = ox + a * c.offsetX + b * c.offsetZ;
                cz = oz + cc * c.offsetX + d * c.offsetZ;
                float sx = (float) Math.sqrt(a * a + cc * cc);
                float sz = (float) Math.sqrt(b * b + d * d);
                r = c.radius * Math.max(sx, sz);
                minX = cx - r;
                maxX = cx + r;
                minZ = cz - r;
                maxZ = cz + r;
                return null;
            }
            case BOX -> {
                if (!(c.halfX >= 0f && c.halfZ >= 0f)) {
                    return "Collider.halfX and halfZ must be 0 or more (were " + c.halfX + ", " + c.halfZ + ")";
                }
                ensure(4);
                count = 4;
                for (int i = 0; i < 4; i++) {
                    float lx = c.offsetX + CORNER_X[i] * c.halfX;
                    float lz = c.offsetZ + CORNER_Z[i] * c.halfZ;
                    px[i] = ox + a * lx + b * lz;
                    pz[i] = oz + cc * lx + d * lz;
                }
            }
            case POLYGON -> {
                float[] p = c.points;
                if (p == null || p.length < 6 || p.length % 2 != 0) {
                    return "Collider.points needs at least 3 corners as x, z pairs";
                }
                int n = p.length / 2;
                ensure(n);
                count = n;
                for (int i = 0; i < n; i++) {
                    float lx = c.offsetX + p[i * 2];
                    float lz = c.offsetZ + p[i * 2 + 1];
                    px[i] = ox + a * lx + b * lz;
                    pz[i] = oz + cc * lx + d * lz;
                }
            }
        }
        circle = false;
        return finishPolygon();
    }

    private void ensure(int n) {
        if (px.length < n) {
            px = new float[n];
            pz = new float[n];
            nx = new float[n];
            nz = new float[n];
        }
    }

    /** Winds the corners counter-clockwise, checks convexity, computes normals and bounds. */
    private String finishPolygon() {
        float area = 0f;
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            area += px[i] * pz[j] - px[j] * pz[i];
        }
        if (area < 0f) {
            for (int i = 0, j = count - 1; i < j; i++, j--) {
                float t = px[i];
                px[i] = px[j];
                px[j] = t;
                t = pz[i];
                pz[i] = pz[j];
                pz[j] = t;
            }
        }
        minX = Float.POSITIVE_INFINITY;
        minZ = Float.POSITIVE_INFINITY;
        maxX = Float.NEGATIVE_INFINITY;
        maxZ = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            int k = (i + 2) % count;
            float ex = px[j] - px[i];
            float ez = pz[j] - pz[i];
            float fx = px[k] - px[j];
            float fz = pz[k] - pz[j];
            if (ex * fz - ez * fx < -1e-6f * (Math.abs(area) + 1f)) {
                return "Collider.points is not convex";
            }
            float len = (float) Math.sqrt(ex * ex + ez * ez);
            if (len > 1e-9f) {
                nx[i] = ez / len;
                nz[i] = -ex / len;
            } else {
                nx[i] = 0f;
                nz[i] = 0f;
            }
            minX = Math.min(minX, px[i]);
            minZ = Math.min(minZ, pz[i]);
            maxX = Math.max(maxX, px[i]);
            maxZ = Math.max(maxZ, pz[i]);
        }
        return null;
    }
}
