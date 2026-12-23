package dev.ember3d.demo.levels;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import java.util.List;
import java.util.function.Consumer;

/** The editor demo's setup (F3-117), shared by the desktop and Android launchers. */
public final class LevelsDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-editor";
    static final String HOUSE = "map.house";
    static final String CRYPT = "map.crypt";
    static final String VALLEY = "map.valley";
    static final String DUNGEON = "dungeon.crypt";
    private static final List<String> MEASURED = List.of(HOUSE, CRYPT, VALLEY);

    /** Where the measurement's lines go. */
    public static Consumer<String> out = line -> { };
    /** Begins with this map or dungeon instead of the title; null for the title. */
    public static String map;
    /** A script plays the three levels, or only {@link #map}, and the frame times are written. */
    public static boolean measure;

    private LevelsDemo() {
    }

    /** The scene that plays a map or a dungeon, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new LevelScene(map, null);
    }

    /** Writes a line of the measurement and goes on with the next level. */
    static void next(EngineContext context, String line) {
        out.accept(line);
        int next = map != null ? MEASURED.size() : MEASURED.indexOf(line.substring(0, line.indexOf(':'))) + 1;
        if (next < MEASURED.size()) {
            context.scenes().replace(mapScene(MEASURED.get(next)));
        } else {
            out.accept("done");
        }
    }

    /** The configuration both launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.10f, 0.12f, 0.17f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new LevelsComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.levels";
        config.firstScene = () -> map != null ? mapScene(map) : measure ? mapScene(HOUSE) : new TitleScene();
        return config;
    }
}
