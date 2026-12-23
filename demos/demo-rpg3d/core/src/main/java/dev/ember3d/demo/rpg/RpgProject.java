package dev.ember3d.demo.rpg;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the RPG demo; named in {@code project.json}. */
public final class RpgProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return RpgDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return RpgDemo.mapScene(map);
    }
}
