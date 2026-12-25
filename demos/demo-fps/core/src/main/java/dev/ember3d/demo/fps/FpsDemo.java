package dev.ember3d.demo.fps;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.shooter.LevelPlay;
import java.util.function.Consumer;

/** The first-person demo's setup (F3-131), shared by the desktop and Android launchers. */
public final class FpsDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-fps";
    static final String DEPOT = "map.depot";

    /** What a script plays: {@code range}, {@code fight} or {@code walk}, or {@code look:} and places for pictures
     * ({@link dev.ember3d.demo.shooter.StillViews}); null: a person plays. */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };

    private FpsDemo() {
    }

    /** The scene that plays a map, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new DepotScene(map);
    }

    /** The player's weapons and the soldiers' one. */
    static LevelPlay.Cast cast() {
        return new LevelPlay.Cast(FpsGuns.all(), 1, "prefab.player", "prefab.held", null);
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.60f, 0.72f, 0.82f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new FpsComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.fps";
        config.firstScene = () -> mapScene(DEPOT);
        return config;
    }
}
