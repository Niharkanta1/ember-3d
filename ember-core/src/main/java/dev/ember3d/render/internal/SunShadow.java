package dev.ember3d.render.internal;

import com.badlogic.gdx.math.Matrix4;
import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;

/**
 * The sun's light with its shadow map, which can be without effect for one view (F3-123). Taking the map out of the
 * environment is not enough: shaders made for shadows are used without one too, and go on reading the last.
 */
final class SunShadow extends DirectionalShadowLight {

    /** Puts every point in the middle of the map and in front of all that is in it: lit. */
    static final Matrix4 LIT = new Matrix4(new float[] {
            0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f,
            0f, 0f, -3f, 1f});

    boolean off;

    SunShadow(int width, int height) {
        super(width, height);
    }

    @Override
    public Matrix4 getProjViewTrans() {
        return off ? LIT : super.getProjViewTrans();
    }
}
