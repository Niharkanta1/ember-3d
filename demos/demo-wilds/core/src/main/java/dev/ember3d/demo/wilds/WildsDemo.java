package dev.ember3d.demo.wilds;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** The Wilds demo's setup (F3-185), shared by the desktop and Android launchers. */
public final class WildsDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-wilds";
    static final String LAND = "land.wilds";

    /** What a script plays: {@code drive}, {@code walk} or {@code far}; null: a person plays. */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };
    /** The bytes that the program holds, as a launcher knows them. */
    public static LongSupplier memory = () -> Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();

    private WildsDemo() {
    }

    /** The land with the player in one of its pieces, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new WildsScene(map, true);
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.80f, 0.88f, 0.93f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new WildsComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.wilds";
        config.saveFolder = NAME;
        config.saveSlots = 1;
        // a run or a picture always begins anew; a person goes on where they were
        boolean anew = run != null || System.getProperty("view") != null || System.getProperty("map") != null;
        String first = run != null ? null : System.getProperty("map");
        config.firstScene = () -> new WildsScene(first, anew);
        return config;
    }
}
