package dev.ember3d.demo.fpshd;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the semirealistic first-person demo; named in {@code project.json}. */
public final class FpsHdProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return FpsHdDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return FpsHdDemo.mapScene(map);
    }
}
