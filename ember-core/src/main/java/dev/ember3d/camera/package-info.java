/**
 * Camera rigs (F3-019): components on a camera entity that aim the renderer's camera every frame in {@code LATE}.
 * {@link dev.ember3d.camera.TopDownCamera} follows a target from above with a dead zone, smoothing, look-ahead and
 * bounds; {@link dev.ember3d.camera.OrbitCamera} circles a target and takes drag, pinch and wheel input;
 * {@link dev.ember3d.camera.CameraShake} adds trauma shake to either. Both rigs can snap to the pixelate effect's
 * pixel grid. The systems take a libGDX {@code PerspectiveCamera}; the game passes {@code renderer.camera()}.
 */
package dev.ember3d.camera;
