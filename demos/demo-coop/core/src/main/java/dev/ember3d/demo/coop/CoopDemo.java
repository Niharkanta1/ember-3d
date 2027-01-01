package dev.ember3d.demo.coop;

import dev.ember3d.app.EngineConfig;
import java.util.List;
import java.util.function.Consumer;

/** demo-coop's setup (F3-182), shared by the desktop and Android launchers. */
public final class CoopDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-coop";

    /** What a launcher was asked for; the defaults show the lobby. */
    public static final class Options {
        /** With {@link #auto}: so many scripted people, 1 to 4. */
        public int players = 2;
        /** Scripted people play it through, without the lobby. */
        public boolean auto;
        /** Whether they help each other up. */
        public boolean help = true;
        /** A part of the screen for each, instead of one picture. */
        public boolean split;
        /** Without the see-through window, to measure what it costs. */
        public boolean plain;
        /** The scripted people cannot be hurt and stay apart, and the waves do not stop: for measuring. */
        public boolean measure;
        /** With {@link #measure}: how long, in seconds. */
        public float seconds = 60f;
        /** With {@link #measure}: enemies; 0 for {@link CoopGame#MEASURED}, or more for more than two people. */
        public int enemies;
        public long seed = 1L;
        /** The demo ends with the script. */
        public boolean exit;
        /** Gets the script's lines, to write them down; null for the log only. */
        public Consumer<List<String>> keep;
        /** The volume of everything, 0 to 1; the lobby changes it. */
        float volume = 1f;
    }

    private CoopDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start, but not in a script. */
    public static EngineConfig config(boolean devMode, Options options) {
        if (options.players < 1 || options.players > 4) {
            throw new IllegalArgumentException("players must be 1 to 4 (was " + options.players + ")");
        }
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.13f, 0.16f, 0.22f, 1f);
        config.debugOverlayVisibleAtStart = devMode && !options.auto;
        config.components = new CoopComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.coop";
        config.firstScene = () -> options.auto ? new CoopScene(options) : new LobbyScene(options);
        return config;
    }
}
