package dev.ember3d.games.shooter;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;

/** Ember Shooter's setup (F3-044), shared by the desktop and Android launchers. */
public final class ShooterGame {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "ember-shooter";
    /** Room cells, metres (GD3-001). */
    public static final float CELL = 12f;
    /** Save slots on the title (GD3-001, "The run"). */
    static final int SLOTS = 3;
    /** The save folder: ~/.ember3d/ember-shooter on desktop, the app's private saves on Android. */
    static final String SAVE_FOLDER = "ember-shooter";

    /**
     * Dev options from the desktop dev launcher ({@code --seed}, {@code --walk}, {@code --fresh}, {@code --continue},
     * {@code --map}, {@code --boss}, {@code --slot}) and, in debuggable Android builds, intent extras of the same names.
     */
    public static final class Options {
        /** A fixed seed for New world, or null for a random one. */
        public Long seed;
        /** Rooms for the scripted walk ({@link WorldWalk}); 0 for none. Starts a new world in the slot. */
        public int walk;
        /** Start a new world in the slot at once, without the title (overwrites the slot). */
        public boolean fresh;
        /** Take the slot's Continue at once (scripted checks of a resumed world). */
        public boolean resume;
        /** Open the full map when the world starts (screenshots). */
        public boolean map;
        /**
         * Start in the boss room with the Warden one hit before this phase, 1 to 3 (F3-049); 0 for off. With
         * {@link #walk} above 0 the fight is scripted for measuring: the phase starts and the player runs in a circle.
         */
        public int boss;
        /** The slot the options above use, 1 to {@link ShooterGame#SLOTS}. */
        public int slot = 1;
    }

    private ShooterGame() {
    }

    /** The scene that plays a map from the editor (F3-058), for the desktop dev launcher. */
    public static Scene mapScene(String map) {
        return new MapScene(map);
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, new Options());
    }

    /** As {@link #config(boolean)}, with the dev options. */
    public static EngineConfig config(boolean devMode, Options options) {
        if (options.slot < 1 || options.slot > SLOTS) {
            throw new IllegalArgumentException("slot must be 1 to " + SLOTS + " (was " + options.slot + ")");
        }
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.10f, 0.11f, 0.15f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new ShooterComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.world";
        config.saveFolder = SAVE_FOLDER;
        config.saveSlots = SLOTS;
        RunScene.openMapAtStart = options.map;
        RunScene.bossAtStart = options.boss;
        config.firstScene = options.fresh || options.walk > 0
                ? () -> new RunScene(RunScene.Start.fresh(options.slot, options.seed), options.walk)
                : () -> new TitleScene(options, null);
        return config;
    }
}
