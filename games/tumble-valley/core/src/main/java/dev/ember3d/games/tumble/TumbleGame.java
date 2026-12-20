package dev.ember3d.games.tumble;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.games.tumble.scene.DevRun;
import dev.ember3d.games.tumble.scene.TitleScene;
import dev.ember3d.games.tumble.scene.ValleyScene;
import dev.ember3d.render.GraphicsLevel;
import java.util.List;
import java.util.function.Consumer;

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
     * Dev options from the dev launcher and the Android dev and profile builds' extras: {@code --seed <n>} a fixed seed
     * for New game, {@code --play} starts playing without the title, {@code --walk} plays and walks the player from the
     * safe place to the arena, {@code --run walk|fights|boss|still} one of F3-094's budget runs, at {@code --level
     * low|medium|high} if given, the fights or standing for {@code --minutes <m>}; {@code --exit} quits after the run.
     */
    public static final class Options {
        /** The seed of a new game, or null for a fresh one. */
        public Long seed;
        public boolean play;
        /** The run to make (as {@code --walk} for the walk), or null. */
        public DevRun.Kind run;
        /** The run's graphics level, or null for the player's setting. */
        public GraphicsLevel level;
        public float minutes;
        public boolean exitAfterRun;
        /** Where the launcher keeps the run's budget lines (a file of its own), or null to only log them. */
        public Consumer<List<String>> keepRunLines;

        /** The run these options make, or null. */
        public DevRun devRun() {
            return run == null ? null : new DevRun(run, level, exitAfterRun, minutes, keepRunLines);
        }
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
        DevRun run = options.devRun();
        config.firstScene = options.play || run != null
                ? () -> new ValleyScene(seed != null ? seed : TitleScene.freshSeed(), run)
                : () -> new TitleScene(seed, null);
        config.inputBindings = "input";
        config.saveFolder = NAME;
        config.components = new TumbleComponents();
        return config;
    }
}
