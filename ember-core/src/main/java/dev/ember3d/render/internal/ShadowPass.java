package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;

/** One drawing of the things that cast a shadow (F3-155): a cascade of the sun, a spot light, or a side of a lamp. */
final class ShadowPass {

    final Camera camera;
    /** Its square in the picture, in points. */
    int x;
    int y;
    int size;
    /** It is drawn in this frame. */
    boolean draw;

    ShadowPass(Camera camera) {
        this.camera = camera;
    }

    /** Whether something of this size can cast a shadow into it. */
    boolean reaches(float x, float y, float z, float radius) {
        return camera.frustum.sphereInFrustum(x, y, z, radius);
    }
}
