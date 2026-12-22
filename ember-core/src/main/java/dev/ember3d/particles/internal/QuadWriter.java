package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import dev.ember3d.render.internal.BillboardSource;

/** Writes particles as quads that face the camera, in the form {@link BillboardSource#write} asks for. */
final class QuadWriter {

    /** Below this speed (m/s) a stretched particle is drawn as a plain quad. */
    private static final float STILL = 1e-3f;

    // the view: forward, right and up
    private float fx;
    private float fy;
    private float fz;
    private float rx;
    private float ry;
    private float rz;
    private float ux;
    private float uy;
    private float uz;
    // the sides of the picture: metres right and up of its middle, at depth 0 and more for each metre of depth
    private float wide;
    private float wider;
    private float high;
    private float higher;
    private float middleX;
    private float middleY;

    void look(Camera camera) {
        fx = camera.direction.x;
        fy = camera.direction.y;
        fz = camera.direction.z;
        // right = forward x up, up = right x forward
        rx = fy * camera.up.z - fz * camera.up.y;
        ry = fz * camera.up.x - fx * camera.up.z;
        rz = fx * camera.up.y - fy * camera.up.x;
        float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rl < 1e-6f) {
            rx = 1f;
            ry = 0f;
            rz = 0f;
        } else {
            rx /= rl;
            ry /= rl;
            rz /= rl;
        }
        ux = ry * fz - rz * fy;
        uy = rz * fx - rx * fz;
        uz = rx * fy - ry * fx;
        float[] m = camera.projection.val;
        boolean flat = m[Matrix4.M33] != 0f;   // orthographic
        float w = 1.05f / m[Matrix4.M00];
        float h = 1.05f / m[Matrix4.M11];
        wide = flat ? w : 0f;
        wider = flat ? 0f : w;
        high = flat ? h : 0f;
        higher = flat ? 0f : h;
        middleX = camera.position.x * rx + camera.position.y * ry + camera.position.z * rz;
        middleY = camera.position.x * ux + camera.position.y * uy + camera.position.z * uz;
    }

    /** Whether something within {@code reach} of a place can be in the picture; {@code depth} is in front of the eye. */
    boolean seen(float x, float y, float z, float depth, float reach) {
        return Math.abs(x * rx + y * ry + z * rz - middleX) <= wide + wider * depth + reach
                && Math.abs(x * ux + y * uy + z * uz - middleY) <= high + higher * depth + reach;
    }

    /**
     * One particle as quad number {@code quad} of {@code out}.
     *
     * @param stretch seconds of its motion it is drawn out by, 0 for none
     * @param half half of its size
     * @param angle in degrees, for one that is not drawn out
     */
    void write(float[] out, int quad, float px, float py, float pz, float vx, float vy, float vz, float stretch,
            float half, float angle, float r, float g, float b, float a) {
        float ax = 0f;
        float ay = 0f;
        float az = 0f;
        float bx = 0f;
        float by = 0f;
        float bz = 0f;
        boolean stretched = false;
        if (stretch > 0f) {
            // the motion across the view
            float along = vx * fx + vy * fy + vz * fz;
            float sx = vx - fx * along;
            float sy = vy - fy * along;
            float sz = vz - fz * along;
            float across = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (across > STILL) {
                float speed = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
                float length = half + 0.5f * speed * stretch;
                sx /= across;
                sy /= across;
                sz /= across;
                ax = sx * length;
                ay = sy * length;
                az = sz * length;
                // across the motion, in the view plane: d × s
                bx = (fy * sz - fz * sy) * half;
                by = (fz * sx - fx * sz) * half;
                bz = (fx * sy - fy * sx) * half;
                stretched = true;
            }
        }
        if (!stretched) {
            float cos = MathUtils.cosDeg(angle);
            float sin = MathUtils.sinDeg(angle);
            ax = (rx * cos + ux * sin) * half;
            ay = (ry * cos + uy * sin) * half;
            az = (rz * cos + uz * sin) * half;
            bx = (ux * cos - rx * sin) * half;
            by = (uy * cos - ry * sin) * half;
            bz = (uz * cos - rz * sin) * half;
        }
        corners(out, quad, px, py, pz, ax, ay, az, bx, by, bz, r, g, b, a);
    }

    private void corners(float[] out, int quad, float px, float py, float pz, float ax, float ay, float az, float bx,
            float by, float bz, float r, float g, float b, float a) {
        int o = quad * 4 * BillboardSource.VERTEX_FLOATS;
        o = vertex(out, o, px - ax - bx, py - ay - by, pz - az - bz, u0, v1, r, g, b, a);
        o = vertex(out, o, px + ax - bx, py + ay - by, pz + az - bz, u1, v1, r, g, b, a);
        o = vertex(out, o, px + ax + bx, py + ay + by, pz + az + bz, u1, v0, r, g, b, a);
        vertex(out, o, px - ax + bx, py - ay + by, pz - az + bz, u0, v0, r, g, b, a);
    }

    // the part of the texture that is drawn (F3-120)
    private float u0;
    private float v0;
    private float u1 = 1f;
    private float v1 = 1f;

    void wholePicture() {
        u0 = 0f;
        v0 = 0f;
        u1 = 1f;
        v1 = 1f;
    }

    /** One picture of a sheet, counted row by row from the top left. */
    void picture(int number, int columns, int rows) {
        u0 = (float) (number % columns) / columns;
        v0 = (float) (number / columns) / rows;
        u1 = u0 + 1f / columns;
        v1 = v0 + 1f / rows;
    }

    /** A quad that lies flat, or stands upright and turns to the camera only round its height (F3-120). */
    void standing(float[] out, int quad, float px, float py, float pz, float half, float angle, boolean flat, float r,
            float g, float b, float a) {
        float cos = MathUtils.cosDeg(angle) * half;
        float sin = MathUtils.sinDeg(angle) * half;
        if (flat) {
            corners(out, quad, px, py, pz, cos, 0f, sin, sin, 0f, -cos, r, g, b, a);
            return;
        }
        float l = (float) Math.sqrt(rx * rx + rz * rz);
        float sx = l < 1e-5f ? 1f : rx / l;
        float sz = l < 1e-5f ? 0f : rz / l;
        corners(out, quad, px, py, pz, sx * half, 0f, sz * half, 0f, half, 0f, r, g, b, a);
    }

    /** A quad without a size, so that nothing is drawn. */
    static void none(float[] out, int quad) {
        int o = quad * 4 * BillboardSource.VERTEX_FLOATS;
        for (int i = 0; i < 4; i++, o += BillboardSource.VERTEX_FLOATS) {
            out[o] = 0f;
            out[o + 1] = 0f;
            out[o + 2] = 0f;
            out[o + 8] = 0f;
        }
    }

    private static int vertex(float[] out, int o, float x, float y, float z, float u, float v, float r, float g,
            float b, float a) {
        out[o] = x;
        out[o + 1] = y;
        out[o + 2] = z;
        out[o + 3] = u;
        out[o + 4] = v;
        out[o + 5] = r;
        out[o + 6] = g;
        out[o + 7] = b;
        out[o + 8] = a;
        return o + BillboardSource.VERTEX_FLOATS;
    }
}
