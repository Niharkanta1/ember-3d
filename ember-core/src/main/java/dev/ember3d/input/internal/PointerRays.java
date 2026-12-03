package dev.ember3d.input.internal;

import com.badlogic.gdx.math.collision.Ray;

/**
 * Turns a window pixel into a world-space ray (F3-002). The composition root sets one from the active camera
 * ({@link CameraPointerRays}); replaces Ember2D's 2D screen-to-world hook.
 */
@FunctionalInterface
public interface PointerRays {

    /**
     * Writes the world-space ray through a window pixel (libGDX convention: x right, y down from the top-left
     * corner) into {@code out} and returns it. The direction should have length 1.
     */
    Ray pickRay(float screenX, float screenY, Ray out);
}
