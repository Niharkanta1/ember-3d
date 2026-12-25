package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector3;

/**
 * Where the maps of the sun's shadow lie (F3-155): each around a part of what the camera sees, the near ones small and
 * so fine. A map keeps its size and moves by whole points only, so that edges stand still when the camera moves or
 * turns. Needs no OpenGL and allocates nothing per frame.
 */
final class Cascades {

    static final int MOST = 4;
    /** Metres towards the sun, beyond a map, from where things still cast into it. */
    static final float DEPTH = 60f;
    /** From here on a map is drawn every second frame. */
    private static final int FAR = 2;
    /** How much larger those are than they must be, for the way the camera goes in between. */
    private static final float SPARE = 1.03f;
    /** Sizes go in steps of this: a field of view that changes does not change a map's points each frame. */
    private static final double STEP = Math.log(1.05);
    private static final float NEAR = 0.1f;
    /** Metres where the first split would begin if all were by ratio. */
    private static final float FIRST = 0.5f;

    final ShadowPass[] passes = new ShadowPass[MOST];
    final float[] radius = new float[MOST];
    int count;

    private final float[] ends = new float[MOST];
    private final Vector3[] centers = new Vector3[MOST];
    private final Vector3 sun = new Vector3();
    private final Vector3 wanted = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private int size;
    private int frame;
    private boolean valid;

    Cascades() {
        for (int i = 0; i < MOST; i++) {
            passes[i] = new ShadowPass(new OrthographicCamera());
            centers[i] = new Vector3();
        }
    }

    /** All maps are drawn in the next frame. */
    void invalidate() {
        valid = false;
    }

    /** Metres from the camera where part {@code i} of {@code count} ends. {@code split}: 0 even, 1 mostly near. */
    static float end(int i, int count, float distance, float split) {
        float part = (i + 1f) / count;
        float near = Math.min(FIRST, distance * 0.5f);
        float ratio = near * (float) Math.pow(distance / near, part);
        return split * ratio + (1f - split) * (near + (distance - near) * part);
    }

    /**
     * Places the maps for this frame.
     *
     * @param tan the tangent of half the camera's vertical field of view
     * @param around lies them around {@code eye} instead of before it (for a probe, F3-154)
     */
    void place(Vector3 eye, Vector3 look, float near, float tan, float aspect, Vector3 direction, int count, int size,
            float distance, float split, boolean around) {
        boolean all = !valid || count != this.count || size != this.size || !direction.epsilonEquals(sun, 1e-6f)
                || around;
        this.count = count;
        this.size = size;
        sun.set(direction);
        valid = !around;
        frame++;
        float slope = tan * tan * (1f + aspect * aspect);
        float from = near;
        for (int i = 0; i < count; i++) {
            float to = Math.max(from + 0.01f, end(i, count, distance, split));
            ends[i] = to;
            // the ball around the part from "from" to "to"
            float ahead = around ? 0f : Math.min(to, (from + to) * 0.5f * (1f + slope));
            float r = around ? to : (float) Math.sqrt(Math.max((to - ahead) * (to - ahead) + to * to * slope,
                    (ahead - from) * (ahead - from) + from * from * slope));
            from = to;
            wanted.set(look).scl(ahead).add(eye);
            ShadowPass pass = passes[i];
            pass.draw = all || i < FAR || (frame + i) % 2 == 0 || wanted.dst(centers[i]) + r > radius[i];
            if (pass.draw) {
                fit(i, r * (i < FAR ? 1f : SPARE));
            }
        }
    }

    private void fit(int i, float needed) {
        float r = (float) Math.exp(Math.ceil(Math.log(needed) / STEP - 1e-3) * STEP);
        radius[i] = r;
        SceneLights.snap(wanted, sun, 2f * r / size, right, up);
        centers[i].set(wanted);
        ShadowPass pass = passes[i];
        pass.size = size;
        pass.x = i % 2 * size;
        pass.y = i / 2 * size;
        OrthographicCamera c = (OrthographicCamera) pass.camera;
        c.viewportWidth = 2f * r;
        c.viewportHeight = 2f * r;
        c.near = NEAR;
        c.far = NEAR + 2f * r + DEPTH;
        c.direction.set(sun);
        c.up.set(SceneLights.above(sun));
        c.normalizeUp();
        c.position.set(sun).scl(-(NEAR + DEPTH + r)).add(wanted);
        c.update();
    }

    float end(int i) {
        return ends[i];
    }

    /** Metres from a map's nearest to its farthest depth. */
    float depth(int i) {
        return 2f * radius[i] + DEPTH;
    }

    /** Metres of one point of a map. */
    float point(int i) {
        return 2f * radius[i] / size;
    }
}
