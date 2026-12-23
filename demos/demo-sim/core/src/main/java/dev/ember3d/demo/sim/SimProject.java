package dev.ember3d.demo.sim;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the colony demo; named in {@code project.json}. */
public final class SimProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return SimDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return SimDemo.mapScene(map);
    }
}
