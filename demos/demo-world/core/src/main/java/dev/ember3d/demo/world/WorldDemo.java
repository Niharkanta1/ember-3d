package dev.ember3d.demo.world;

import dev.ember3d.app.EngineConfig;

/** demo-world's setup (F3-043), shared by the desktop and Android launchers. */
public final class WorldDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-world";
    /** Room cells, metres (GD3-001). */
    static final float CELL = 12f;

    /** Dev options from the desktop dev launcher ({@code --seed}, {@code --walk}, {@code --fresh}); unset on Android. */
    public static final class Options {
        /** A fixed seed for New world, or null for a random one. */
        public Long seed;
        /** Rooms for the scripted walk ({@link WorldWalk}); 0 for none. */
        public int walk;
        /** Start a new world without the title and ignore the slot. */
        public boolean fresh;
        /** Take the title's Continue at once (scripted checks of a resumed world). */
        public boolean resume;
        /** Open the full map when the world starts (screenshots). */
        public boolean map;
    }

    private WorldDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    /** The save folder: without one the engine keeps saves in memory only. */
    static final String SAVE_FOLDER = "demo-world";

    public static EngineConfig config(boolean devMode) {
        return config(devMode, new Options());
    }

    public static EngineConfig config(boolean devMode, Options options) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.10f, 0.11f, 0.15f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new WorldComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.world";
        config.saveFolder = SAVE_FOLDER;   // ~/.ember3d/demo-world on desktop, the app's private saves on Android
        WorldScene.openMapAtStart = options.map;
        config.firstScene = options.fresh || options.walk > 0
                ? () -> new WorldScene(WorldScene.Start.fresh(options.seed), options.walk)
                : () -> new TitleScene(options.seed, null, options.resume);
        return config;
    }
}
