package dev.ember3d.input.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import java.util.Objects;

/**
 * {@link PointerRays} for a libGDX {@link Camera} (perspective or orthographic) and a viewport in window pixels
 * (F3-002). Rays start on the near plane under the pixel and go towards the far plane; they use the camera's
 * matrices as of its last {@code update()}. The caller owns and updates the camera.
 *
 * <p>The viewport is given with y down from the window's top-left corner, like pointer positions. Width 0 (the
 * default) means the whole window ({@code Gdx.graphics} size at the time of the query).
 */
public final class CameraPointerRays implements PointerRays {

    private Camera camera;
    private int viewportX;
    private int viewportY;
    private int viewportWidth;
    private int viewportHeight;
    private final Vector3 near = new Vector3();
    private final Vector3 far = new Vector3();

    public CameraPointerRays(Camera camera) {
        this.camera = Objects.requireNonNull(camera, "camera");
    }

    /** The viewport in window pixels, y down from the top-left corner; width 0 means the whole window. */
    public CameraPointerRays setViewport(int x, int y, int width, int height) {
        if (width < 0 || height < 0 || (width > 0 && height == 0)) {
            throw new IllegalArgumentException("Viewport size must be positive, or width 0 for the whole window (was "
                    + width + " x " + height + ")");
        }
        viewportX = x;
        viewportY = y;
        viewportWidth = width;
        viewportHeight = height;
        return this;
    }

    public Camera camera() {
        return camera;
    }

    public CameraPointerRays setCamera(Camera camera) {
        this.camera = Objects.requireNonNull(camera, "camera");
        return this;
    }

    @Override
    public Ray pickRay(float screenX, float screenY, Ray out) {
        float vx = viewportX;
        float vy = viewportY;
        float vw = viewportWidth;
        float vh = viewportHeight;
        if (viewportWidth == 0) {
            vx = 0f;
            vy = 0f;
            vw = Gdx.graphics.getWidth();
            vh = Gdx.graphics.getHeight();
        }
        // Window pixel (y down) to normalised device coordinates (y up), then through the inverse projection-view.
        float ndcX = 2f * (screenX - vx) / vw - 1f;
        float ndcY = 1f - 2f * (screenY - vy) / vh;
        Matrix4 inverse = camera.invProjectionView;
        near.set(ndcX, ndcY, -1f).prj(inverse);
        far.set(ndcX, ndcY, 1f).prj(inverse);
        out.origin.set(near);
        out.direction.set(far).sub(near).nor();
        return out;
    }
}
