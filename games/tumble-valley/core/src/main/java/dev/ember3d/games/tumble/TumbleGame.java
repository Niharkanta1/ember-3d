package dev.ember3d.games.tumble;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.games.tumble.scene.TitleScene;
import dev.ember3d.games.tumble.scene.ValleyScene;

/**
 * Tumble Valley (F3-091, GD3-002): a salvager clears an overgrown valley of old quarries and ruins, area by area, where
 * what is shot tumbles. The engine configuration, shared by the desktop and Android launchers.
 */
public final class TumbleGame {

    /** The name used for log files, the app-data folder and save files. */
    public static final String NAME = "tumble-valley";
    /** The title on the screen. */
    public static final String TITLE = "Tumble Valley";

    /**
     * Dev options from the desktop dev launcher: {@code --seed <n>} a fixed seed for New game, {@code --play} starts
     * playing without the title, {@code --walk} plays and walks the player from the safe place to the arena, logging
     * the frames and streaming steps ({@code --exit} quits after).
     */
    public static final class Options {
        /** The seed of a new game, or null for a fresh one. */
        public Long seed;
        public boolean play;
        public boolean walk;
        public boolean exitAfterWalk;
    }

    private TumbleGame() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, new Options());
    }

    /** As {@link #config(boolean)}, with the dev options. */
    public static EngineConfig config(boolean devMode, Options options) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.55f, 0.70f, 0.85f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.defaultShader = "ember.toon";
        Long seed = options.seed;
        boolean walk = options.walk;
        boolean exit = options.exitAfterWalk;
        config.firstScene = options.play || walk
                ? () -> new ValleyScene(seed != null ? seed : TitleScene.freshSeed(), walk, exit)
                : () -> new TitleScene(seed, null);
        config.inputBindings = "input";
        config.saveFolder = NAME;
        config.components = new TumbleComponents();
        return config;
    }
}
