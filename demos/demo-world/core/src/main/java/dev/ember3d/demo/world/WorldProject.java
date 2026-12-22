package dev.ember3d.demo.world;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the World demo (F3-102); named in {@code project.json}. */
public final class WorldProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return WorldDemo.config(devMode);
    }

    @Override
    public float roomCell() {
        return WorldDemo.CELL;
    }
}
