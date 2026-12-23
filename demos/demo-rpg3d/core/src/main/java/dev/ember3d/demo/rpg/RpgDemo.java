package dev.ember3d.demo.rpg;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import java.util.function.Consumer;

/** The RPG demo's setup (F3-137), shared by the desktop and Android launchers. */
public final class RpgDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-rpg3d";
    static final String VILLAGE = "map.hollow";

    /**
     * What a script plays: {@code walk}, {@code talk}, {@code fight}, {@code day} or {@code quest};
     * null: a person plays.
     */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };

    private RpgDemo() {
    }

    /** The scene that plays a map, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new RpgScene(map, null, "player");
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.60f, 0.72f, 0.82f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new RpgComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.rpg";
        config.saveFolder = NAME;
        config.saveSlots = 1;
        // a run or a picture always begins anew; a person goes on where they were
        boolean anew = run != null || System.getProperty("view") != null || System.getProperty("map") != null;
        String first = run != null ? Run.map(run) : System.getProperty("map", VILLAGE);
        config.firstScene = () -> anew ? mapScene(first)
                : new RpgScene(null, null, "player");
        return config;
    }
}
