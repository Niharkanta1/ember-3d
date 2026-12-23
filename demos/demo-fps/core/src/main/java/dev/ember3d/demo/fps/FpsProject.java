package dev.ember3d.demo.fps;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the first-person demo; named in {@code project.json}. */
public final class FpsProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return FpsDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return FpsDemo.mapScene(map);
    }
}
