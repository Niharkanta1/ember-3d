package dev.ember3d.demo.platformer.ui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.render.Renderer;
import dev.ember3d.save.SaveData;

/** The demos' own settings, kept beside the engine's volumes and keys. */
public final class GameSettings {

    private static final String RESOLUTION_KEY = "platformer.resolution";
    private static final String SHADOWS_KEY = "platformer.shadows";
    private static final String CAMERA_SPEED_KEY = "platformer.camera.speed";
    private static final String CAMERA_INVERTED_KEY = "platformer.camera.inverted";
    private static final String CAMERA_RETURNS_KEY = "platformer.camera.returns";
    static final int SLOWEST_CAMERA = 50;
    static final int FASTEST_CAMERA = 200;
    static final int CAMERA_SPEED_STEP = 25;
    private static final int FULL_RESOLUTION = 100;
    private static final int PHONE_RESOLUTION = 75;
    private static final int LOWEST_RESOLUTION = 50;
    private static final int RESOLUTION_STEP = 25;

    /** The share of the window the world is drawn at, in per cent. */
    private int resolution;
    private boolean shadows;
    /** How fast the player turns the camera, in per cent of its usual speed. */
    private int cameraSpeed;
    private boolean cameraInverted;
    private boolean cameraReturns;

    private GameSettings(SaveData store) {
        int saved = store.getInt(RESOLUTION_KEY, 0);
        boolean valid = saved >= LOWEST_RESOLUTION && saved <= FULL_RESOLUTION && saved % RESOLUTION_STEP == 0;
        resolution = valid ? saved : defaultResolution();
        shadows = store.getBool(SHADOWS_KEY, true);
        cameraSpeed = MathUtils.clamp(store.getInt(CAMERA_SPEED_KEY, 100), SLOWEST_CAMERA, FASTEST_CAMERA);
        cameraInverted = store.getBool(CAMERA_INVERTED_KEY, false);
        cameraReturns = store.getBool(CAMERA_RETURNS_KEY, true);
    }

    /** The saved settings, or the device's defaults for what is missing or wrong. */
    public static GameSettings read(SaveData store) {
        return new GameSettings(store);
    }

    private static int defaultResolution() {
        return Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android ? PHONE_RESOLUTION
                : FULL_RESOLUTION;
    }

    void write(SaveData store) {
        store.set(RESOLUTION_KEY, resolution);
        store.set(SHADOWS_KEY, shadows);
        store.set(CAMERA_SPEED_KEY, cameraSpeed);
        store.set(CAMERA_INVERTED_KEY, cameraInverted);
        store.set(CAMERA_RETURNS_KEY, cameraReturns);
    }

    public void apply(Renderer renderer) {
        renderer.setRenderScale(resolution / 100f);
        renderer.lighting().shadows = shadows;
    }

    /** Sets what the player chose for a camera that is turned; its other values are the demo's. */
    public void apply(FollowCamera camera) {
        FollowCamera usual = new FollowCamera();
        camera.lookSpeed = usual.lookSpeed * cameraSpeed / 100f;
        camera.dragSpeed = usual.dragSpeed * cameraSpeed / 100f;
        camera.invertPitch = cameraInverted;
        camera.returnSpeed = cameraReturns ? usual.returnSpeed : 0f;
    }

    int cameraSpeed() {
        return cameraSpeed;
    }

    void setCameraSpeed(int percent) {
        cameraSpeed = percent;
    }

    void toggleCameraInverted() {
        cameraInverted = !cameraInverted;
    }

    void toggleCameraReturns() {
        cameraReturns = !cameraReturns;
    }

    String cameraInvertedText() {
        return "Camera up and down: " + (cameraInverted ? "inverted" : "normal");
    }

    String cameraReturnsText() {
        return "Camera returns by itself: " + (cameraReturns ? "on" : "off");
    }

    /** 100, 75, 50, then 100 again. */
    void nextResolution() {
        resolution = resolution == LOWEST_RESOLUTION ? FULL_RESOLUTION : resolution - RESOLUTION_STEP;
    }

    void toggleShadows() {
        shadows = !shadows;
    }

    String resolutionText() {
        return "Resolution: " + resolution + "%";
    }

    String shadowsText() {
        return "Shadows: " + (shadows ? "on" : "off");
    }
}
