package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector3;

/**
 * The world pass's view culling (F3-036): whether a model's bounding sphere can be seen by the camera, and whether it
 * can cast into the shadow map. libGDX types only and no GL, so it is tested headless. Allocates nothing per frame.
 */
final class ViewCulling {

    /** Skinned models are culled with this many times their bind-pose radius: animation reaches past it. */
    static final float SKINNED_MARGIN = 2f;

    private final OrthographicCamera shadowView = new OrthographicCamera();
    private boolean enabled = true;
    private Camera camera;
    private boolean shadows;
    private int culled;

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    boolean isEnabled() {
        return enabled;
    }

    /**
     * Starts a frame with the camera's frustum (already updated) and no shadow box; call {@link #shadow} after it when
     * the directional light casts.
     */
    void begin(Camera camera) {
        this.camera = camera;
        this.shadows = false;
        this.culled = 0;
    }

    /**
     * The shadow box of this frame, as gdx-gltf's {@code DirectionalShadowLight} will place it when the shadow pass
     * begins: its camera's viewport, near and far (already set), looking along {@code direction} at {@code center}.
     */
    void shadow(Camera lightCamera, Vector3 direction, Vector3 center) {
        shadowView.viewportWidth = lightCamera.viewportWidth;
        shadowView.viewportHeight = lightCamera.viewportHeight;
        shadowView.near = lightCamera.near;
        shadowView.far = lightCamera.far;
        shadowView.zoom = 1f;
        float halfDepth = shadowView.near + 0.5f * (shadowView.far - shadowView.near);
        shadowView.position.set(direction).scl(-halfDepth).add(center);
        shadowView.direction.set(direction).nor();
        shadowView.up.set(lightCamera.up);
        shadowView.normalizeUp();
        shadowView.update();
        shadows = true;
    }

    /** Whether a sphere may be on screen (always true when culling is off). */
    boolean inView(float x, float y, float z, float radius) {
        return !enabled || camera == null || camera.frustum.sphereInFrustum(x, y, z, radius);
    }

    /** Whether a sphere may cast into the shadow map: false without a shadow box; true when culling is off. */
    boolean castsShadow(float x, float y, float z, float radius) {
        if (!shadows) {
            return false;
        }
        return !enabled || shadowView.frustum.sphereInFrustum(x, y, z, radius);
    }

    /** The culling radius of a model's world sphere. */
    static float radius(float radius, boolean skinned) {
        return skinned ? radius * SKINNED_MARGIN : radius;
    }

    /** Counts one model (or instance) the colour pass skipped. */
    void skipped() {
        culled++;
    }

    int culled() {
        return culled;
    }
}
