package dev.ember3d.demo.tiles;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** The tiles demo's setup (F3-109), shared by the desktop and Android launchers. */
public final class TilesDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-tiles";
    static final String HOUSE = "map.house";
    /** A cottage with a cellar in a landscape (F3-113). */
    static final String HILLS = "map.hills";

    /** Memory of the process in bytes, for the city's figures; set by the launchers that can tell. */
    public static LongSupplier memory = () -> 0L;
    /** CPU time of the calling thread in nanoseconds. */
    public static LongSupplier cpuNanos = System::nanoTime;
    /** Where the city's figures also go. */
    public static Consumer<String> out = line -> { };
    /** Begins with a dungeon of this seed instead of the house, unless negative. */
    public static long dungeon = -1L;
    /** Begins with this map instead of the house; null for the house. */
    public static String map;
    /** Begins with the city, or the dungeon, and writes its figures. */
    public static boolean measure;

    private TilesDemo() {
    }

    /** The scene that plays a map or a dungeon, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return map.startsWith("dungeon.") ? new DungeonScene(map, null) : new HouseScene(map);
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.20f, 0.24f, 0.30f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new TilesComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.tiles";
        config.firstScene = () -> dungeon >= 0L ? new DungeonScene(dungeon) : map != null && measure
                ? new LandScene(map) : measure ? new CityScene() : mapScene(map == null ? HOUSE : map);
        return config;
    }
}
