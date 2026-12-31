package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.SeeThroughWindow.Style;

/**
 * The see-through window as the shaders of one frame get it (F3-081, {@code ember/see_through.glsl}): the focus on the
 * screen, its distance, and the mask. Allocates nothing.
 */
final class WindowFrame {

    private static final Log LOG = Log.get("render");
    /**
     * Opens up to this share of the focus's distance, so that the player's own surroundings (the ground at the feet, a
     * wall at the back) stay closed (S3-11).
     */
    static final float NEARER = 0.97f;

    /** Whether materials with {@code seeThrough} are drawn with the window's shader variant. */
    boolean active;
    /** Whether it opens round more than one point (F3-181): another shader variant. */
    boolean several;
    /**
     * For each point: its place on the screen, 0 to 1 from the bottom left, the radius, and the depth: fragments nearer
     * than that are opened, in metres along the view; 0 opens nothing.
     */
    final float[] places = new float[4 * SeeThroughWindow.MOST];
    Style style = Style.DITHERED;
    /** Null only where there is no GL (tests). */
    Texture mask;
    private final Vector3 focus = new Vector3();
    private boolean noted;

    /** Takes over the window's state for a frame seen by {@code camera}; null is no window. */
    void prepare(SeeThroughWindow window, Camera camera, MaterialLibrary library) {
        active = window != null && window.isEnabled();
        if (!active) {
            return;
        }
        style = window.effectiveStyle();
        if (style != window.style() && !noted) {
            noted = true;
            if (library.devMode()) {
                LOG.info("The see-through window is drawn " + style + " instead of " + window.style() + " on "
                        + library.tier());
            }
        }
        several = window.focusCount() > 1;
        for (int i = 0; i < SeeThroughWindow.MOST; i++) {
            places[4 * i + 2] = window.radius();
            places[4 * i + 3] = 0f;
            if (i < window.focusCount()) {
                place(window.getFocus(i, focus), camera, 4 * i);
            }
        }
        mask = library.mask(window.mask(), SeeThroughWindow.SOFT_MASK);
    }

    private void place(Vector3 p, Camera camera, int at) {
        float[] m = camera.combined.val;
        // a perspective camera's w is the distance along the view
        float w = p.x * m[Matrix4.M30] + p.y * m[Matrix4.M31] + p.z * m[Matrix4.M32] + m[Matrix4.M33];
        if (!(w > camera.near)) {
            return;   // behind the camera
        }
        float right = p.x * m[Matrix4.M00] + p.y * m[Matrix4.M01] + p.z * m[Matrix4.M02] + m[Matrix4.M03];
        float up = p.x * m[Matrix4.M10] + p.y * m[Matrix4.M11] + p.z * m[Matrix4.M12] + m[Matrix4.M13];
        places[at] = 0.5f + 0.5f * right / w;
        places[at + 1] = 0.5f + 0.5f * up / w;
        places[at + 3] = w * NEARER;
    }
}
