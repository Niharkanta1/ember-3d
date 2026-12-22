package dev.ember3d.demo.platformer3d;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the Platformer 3D demo (F3-102); named in {@code project.json}. */
public final class Platformer3dProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return Platformer3dDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return Platformer3dDemo.mapScene(map);
    }
}
