package dev.ember3d.demo.racing;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import java.util.function.Consumer;

/** The racing demo's setup (F3-142), shared by the desktop and Android launchers. */
public final class RacingDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-racing";

    /**
     * What a run plays, with a driver in the player's car: {@code harbour} or {@code pass}, three laps to the result,
     * or {@code crowd}, the start with all cars close together; null: a person plays.
     */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };

    private RacingDemo() {
    }

    /** The scene that plays a map, for the editor's Play button: a race at once. */
    public static Scene mapScene(String map) {
        return new RaceScene(Setup.of(map), false);
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.60f, 0.72f, 0.82f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new RacingComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.racing";
        config.saveFolder = NAME;
        String map = System.getProperty("map");
        config.firstScene = () -> run != null ? mapScene("pass".equals(run) ? Setup.PASS : Setup.HARBOUR)
                : map != null ? mapScene(map) : new RaceScene(null, true);
        return config;
    }
}
