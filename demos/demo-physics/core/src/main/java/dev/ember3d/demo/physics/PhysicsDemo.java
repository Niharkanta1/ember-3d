package dev.ember3d.demo.physics;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;

/** The physics demo's setup (F3-060), shared by the desktop and Android launchers. */
public final class PhysicsDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-physics";

    /** The map of the second scene (F3-062). */
    static final String YARD = "map.yard";

    /** The map of the third scene (F3-063). */
    static final String WORKS = "map.works";

    private PhysicsDemo() {
    }

    /** The scene that plays a map, for the editor's Play button. */
    public static Scene mapScene(String map) {
        return walkScene(map, null);
    }

    /** The same with the character at a spawn point of the map (F3-126). */
    static YardScene walkScene(String map, String arrival) {
        return WORKS.equals(map) ? new WorksScene(map, arrival) : new YardScene(map, arrival);
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.20f, 0.24f, 0.30f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new PhysicsDemoComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.physics";   // click or tap: throw a ball; R: again; L: the next scene
        config.firstScene = HeapScene::new;
        return config;
    }
}
