package dev.ember3d.demo.sim;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import java.util.function.Consumer;

/** The colony demo's setup (F3-152), shared by the desktop and Android launchers. */
public final class SimDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-sim";

    static final String MAP = "map.valley";
    /** Those of the player; one more is for runs, so that they never write over a game. */
    static final int SLOTS = 3;
    /**
     * What a run plays: {@code village}, 60 people and 60 buildings at speed 1, saved meanwhile; {@code speed}, the
     * same at speed 3; {@code season}, a script that builds at speed 3 until the first summer. Null: a person plays.
     */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };

    private SimDemo() {
    }

    /** The scene that plays a map, for the editor's Play button: a new valley at once. */
    public static Scene mapScene(String map) {
        return new ValleyScene(map, run == null ? 0 : SLOTS, null);
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.60f, 0.72f, 0.82f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new SimComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.sim";
        config.saveFolder = NAME;
        config.saveSlots = SLOTS + 1;
        String map = System.getProperty("map");
        config.firstScene = () -> run != null || map != null ? mapScene(map == null ? MAP : map) : new TitleScene();
        return config;
    }
}
