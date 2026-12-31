package dev.ember3d.demo.wilds;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the Wilds demo; named in {@code project.json}. */
public final class WildsProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return WildsDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return WildsDemo.mapScene(map);
    }
}
