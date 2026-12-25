package dev.ember3d.demo.fpshd;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.shooter.GpuTimes;
import dev.ember3d.render.QualityTier;
import java.util.function.Consumer;

/** The semirealistic first-person demo's setup (F3-165), shared by its launchers. */
public final class FpsHdDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-fps-hd";
    static final String DEPOT = "map.depot";

    /** What a script plays: {@code range}, {@code fight} or {@code walk}, or {@code look:x,y,z,x,y,z} for eyes that
     * stand still; null: a person plays. */
    public static String run;
    /** Without soldiers, for checks. */
    public static boolean peace;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };
    /** Set by a launcher that can measure the graphics card. */
    public static GpuTimes gpu;

    private FpsHdDemo() {
    }

    /** The scene that plays a map, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new DepotScene(map, false);
    }

    /** The configuration all launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.qualityTier = QualityTier.SEMIREALISTIC;
        config.backgroundColor.set(0.02f, 0.02f, 0.03f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new FpsHdComponents();
        config.inputBindings = "input.fps-hd";
        config.saveFolder = NAME;
        config.saveSlots = 1;
        config.firstScene = () -> mapScene(DEPOT);
        return config;
    }
}
