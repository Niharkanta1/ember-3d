package dev.ember3d.demo.levels;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the editor demo; named in {@code project.json}. */
public final class LevelsProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return LevelsDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return LevelsDemo.mapScene(map);
    }
}
