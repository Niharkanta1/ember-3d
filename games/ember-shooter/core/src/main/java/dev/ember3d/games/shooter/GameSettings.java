package dev.ember3d.games.shooter;

import dev.ember3d.kit.character.TwinStickControl;
import dev.ember3d.render.Lighting;
import dev.ember3d.save.SaveData;

/**
 * The game's own settings (F3-051), next to the engine's (volumes, bindings, the touch layout) in the save store's
 * settings and shared by all slots.
 */
final class GameSettings {

    static final String SHADOWS = "game.shadows";
    static final String AIM_HELP = "game.aimHelp";
    /** Shadow map size of the low setting; high uses the quality tier's. */
    static final int LOW_SHADOW_MAP = 512;

    /** 0 off, 1 low, 2 high. */
    int shadows = 2;
    /** Stick aim pulls towards enemies. */
    boolean aimHelp = true;

    static GameSettings read(SaveData store) {
        GameSettings s = new GameSettings();
        int shadows = store.getInt(SHADOWS, s.shadows);
        if (shadows >= 0 && shadows <= 2) {
            s.shadows = shadows;
        }
        s.aimHelp = store.getBool(AIM_HELP, s.aimHelp);
        return s;
    }

    void write(SaveData store) {
        store.set(SHADOWS, shadows);
        store.set(AIM_HELP, aimHelp);
    }

    void apply(Lighting lighting) {
        lighting.shadows = shadows > 0;
        lighting.shadowMapSize = shadows == 1 ? LOW_SHADOW_MAP : 0;
    }

    void apply(TwinStickControl stick) {
        stick.snapStrength = aimHelp ? new TwinStickControl().snapStrength : 0f;
    }

    String shadowsText() {
        return "Shadows: " + new String[] {"off", "low", "high"}[shadows];
    }

    String aimHelpText() {
        return "Aim help: " + (aimHelp ? "on" : "off");
    }
}
