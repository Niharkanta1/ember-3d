package dev.ember3d.demo.tps;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.shooter.GpuTimes;
import dev.ember3d.render.QualityTier;
import java.util.function.Consumer;

/** The third-person demo's setup (F3-164), shared by its launchers. */
public final class TpsDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-tps";
    static final String DOCK = "map.dock";

    /** What a script plays: {@code tour}, {@code fight} or {@code play}, or {@code look:x,y,z,x,y,z} for a camera that
     * stands still; null: a person plays. */
    public static String run;
    /** Where a run's lines go. */
    public static Consumer<String> out = line -> { };

    /** Set by a launcher that can measure the graphics card. */
    public static GpuTimes gpu;

    private TpsDemo() {
    }

    /** The scene that plays a map, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new DockScene(map, null);
    }

    /** The configuration all launchers use; {@code devMode} is for the dev tools. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.qualityTier = QualityTier.SEMIREALISTIC;
        config.backgroundColor.set(0.02f, 0.02f, 0.03f, 1f);
        config.debugOverlayVisibleAtStart = false;
        config.components = new TpsComponents();
        config.inputBindings = "input.tps";
        config.saveFolder = NAME;
        config.saveSlots = 1;
        config.firstScene = () -> mapScene(DOCK);
        return config;
    }
}
