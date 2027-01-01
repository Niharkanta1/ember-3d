package dev.ember3d.demo.navmesh;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;

/** The navmesh demo's setup (F3-101), shared by the desktop and Android launchers. */
public final class NavMeshDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-navmesh";

    /** What the launcher's platform knows of garbage collections, for the runs. */
    public interface Collector {
        long count();

        /** Milliseconds the game has stood still for them, in all. */
        long millis();
    }

    /** What a launcher was asked for; the defaults show the title. */
    public static final class Options {
        /** Starts in this scene; null for the title. */
        public NavDemoRun.Kind scene;
        /** Plays this run instead. */
        public NavDemoRun run;
        /** In how many steps each agent of a crowd plans once (F3-174): more on phones. */
        public int planEvery = 1;
        /** Whether the Crowd's agents look for shorter ways (F3-179). */
        public boolean shortcuts = true;
        /** Null where the platform does not tell of garbage collections. */
        public Collector collector;
    }

    private NavMeshDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start, but not in a run. */
    public static EngineConfig config(boolean devMode, Options options) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.55f, 0.70f, 0.85f, 1f);
        config.debugOverlayVisibleAtStart = devMode && options.run == null;
        config.components = new NavMeshDemoComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.navmesh";
        NavDemoRun.Kind first = options.run != null ? options.run.kind() : options.scene;
        config.firstScene = () -> first == null ? new TitleScene(options) : scene(first, options);
        return config;
    }

    /** A scene of the demo, by the name in {@code --scene}. */
    static Scene scene(NavDemoRun.Kind kind, Options options) {
        return switch (kind) {
            case TOWER -> new TowerScene(options);
            case CROWD -> new CrowdScene(options);
            case GROUND -> new GroundNavScene(options);
        };
    }
}
