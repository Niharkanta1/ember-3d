package dev.ember3d.demo.strategy;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import java.util.function.Consumer;

/** The strategy demo's setup (F3-151), shared by the desktop and Android launchers. */
public final class StrategyDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-strategy";

    /**
     * What a run plays: {@code crowd}, 200 units at war in view; {@code match}, a whole match in which a script plays
     * for the player; {@code build}, fingers that build a barracks, make five swordsmen and attack. Null: a person
     * plays.
     */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };

    private StrategyDemo() {
    }

    /** The scene that plays a map, for the editor's Play button: a match at once. */
    public static Scene mapScene(String map) {
        return new MatchScene(Setup.of(map), null);
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.60f, 0.72f, 0.82f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new StrategyComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.strategy";
        config.saveFolder = NAME;
        config.saveSlots = 1;
        String map = System.getProperty("map");
        config.firstScene = () -> run != null ? new MatchScene(new Setup(map == null ? Setup.FORDS : map, 0, 0), null)
                : map != null ? mapScene(map) : new TitleScene();
        return config;
    }
}
