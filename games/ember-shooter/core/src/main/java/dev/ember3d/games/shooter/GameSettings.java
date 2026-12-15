package dev.ember3d.games.shooter;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import dev.ember3d.kit.character.TwinStickControl;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Renderer;
import dev.ember3d.save.SaveData;

/**
 * The game's own settings (F3-051), next to the engine's (volumes, bindings, the touch layout) in the save store's
 * settings and shared by all slots.
 */
final class GameSettings {

    static final String SHADOWS = "game.shadows";
    static final String RESOLUTION = "game.resolution";
    static final String AIM_HELP = "game.aimHelp";
    /** Shadow map size of the low setting; high uses the quality tier's. */
    static final int LOW_SHADOW_MAP = 512;

    /** The share of the window the world is drawn at, per cent: 50, 75 or 100. Phones start at 75 (F3-052). */
    int resolution;
    /** 0 off, 1 low, 2 high. */
    int shadows = 2;
    /** Stick aim pulls towards enemies. */
    boolean aimHelp = true;

    private GameSettings(int resolution) {
        this.resolution = resolution;
    }

    static GameSettings read(SaveData store) {
        GameSettings s = new GameSettings(defaultResolution());
        int resolution = store.getInt(RESOLUTION, s.resolution);
        if (resolution == 50 || resolution == 75 || resolution == 100) {
            s.resolution = resolution;
        }
        int shadows = store.getInt(SHADOWS, s.shadows);
        if (shadows >= 0 && shadows <= 2) {
            s.shadows = shadows;
        }
        s.aimHelp = store.getBool(AIM_HELP, s.aimHelp);
        return s;
    }

    static int defaultResolution() {
        return Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android ? 75 : 100;
    }

    void write(SaveData store) {
        store.set(RESOLUTION, resolution);
        store.set(SHADOWS, shadows);
        store.set(AIM_HELP, aimHelp);
    }

    void apply(Renderer renderer) {
        renderer.setRenderScale(resolution / 100f);
        apply(renderer.lighting());
    }

    void apply(Lighting lighting) {
        lighting.shadows = shadows > 0;
        lighting.shadowMapSize = shadows == 1 ? LOW_SHADOW_MAP : 0;
    }

    void apply(TwinStickControl stick) {
        stick.snapStrength = aimHelp ? new TwinStickControl().snapStrength : 0f;
    }

    String resolutionText() {
        return "Resolution: " + resolution + "%";
    }

    /** 100, 75, 50, then 100 again. */
    void nextResolution() {
        resolution = resolution == 50 ? 100 : resolution - 25;
    }

    String shadowsText() {
        return "Shadows: " + new String[] {"off", "low", "high"}[shadows];
    }

    String aimHelpText() {
        return "Aim help: " + (aimHelp ? "on" : "off");
    }
}
