package dev.ember3d.demo.platformer25d;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the Platformer 2.5D demo (F3-102); named in {@code project.json}. */
public final class Platformer25dProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return Platformer25dDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return Platformer25dDemo.mapScene(map);
    }
}
