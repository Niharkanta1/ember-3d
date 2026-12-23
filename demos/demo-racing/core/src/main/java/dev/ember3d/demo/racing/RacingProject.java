package dev.ember3d.demo.racing;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the racing demo; named in {@code project.json}. */
public final class RacingProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return RacingDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return RacingDemo.mapScene(map);
    }
}
