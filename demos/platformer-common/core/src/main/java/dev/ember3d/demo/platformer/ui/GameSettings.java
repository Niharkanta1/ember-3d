package dev.ember3d.demo.platformer.ui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import dev.ember3d.render.Renderer;
import dev.ember3d.save.SaveData;

/** The demos' own settings, kept beside the engine's volumes and keys. */
public final class GameSettings {

    private static final String RESOLUTION_KEY = "platformer.resolution";
    private static final String SHADOWS_KEY = "platformer.shadows";
    private static final int FULL_RESOLUTION = 100;
    private static final int PHONE_RESOLUTION = 75;
    private static final int LOWEST_RESOLUTION = 50;
    private static final int RESOLUTION_STEP = 25;

    /** The share of the window the world is drawn at, in per cent. */
    private int resolution;
    private boolean shadows;

    private GameSettings(int resolution, boolean shadows) {
        this.resolution = resolution;
        this.shadows = shadows;
    }

    /** The saved settings, or the device's defaults for what is missing or wrong. */
    public static GameSettings read(SaveData store) {
        int resolution = store.getInt(RESOLUTION_KEY, 0);
        boolean valid = resolution >= LOWEST_RESOLUTION && resolution <= FULL_RESOLUTION
                && resolution % RESOLUTION_STEP == 0;
        return new GameSettings(valid ? resolution : defaultResolution(), store.getBool(SHADOWS_KEY, true));
    }

    private static int defaultResolution() {
        return Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android ? PHONE_RESOLUTION
                : FULL_RESOLUTION;
    }

    void write(SaveData store) {
        store.set(RESOLUTION_KEY, resolution);
        store.set(SHADOWS_KEY, shadows);
    }

    public void apply(Renderer renderer) {
        renderer.setRenderScale(resolution / 100f);
        renderer.lighting().shadows = shadows;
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
