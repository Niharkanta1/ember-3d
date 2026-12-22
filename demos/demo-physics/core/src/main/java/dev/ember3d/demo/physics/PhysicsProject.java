package dev.ember3d.demo.physics;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the Physics demo (F3-102); named in {@code project.json}. */
public final class PhysicsProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return PhysicsDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return PhysicsDemo.mapScene(map);
    }
}
