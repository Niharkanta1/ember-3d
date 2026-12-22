package dev.ember3d.demo.tiles;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the Tiles demo; named in {@code project.json}. */
public final class TilesProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return TilesDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return TilesDemo.mapScene(map);
    }
}
