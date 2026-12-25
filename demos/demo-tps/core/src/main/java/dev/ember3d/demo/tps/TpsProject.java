package dev.ember3d.demo.tps;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the third-person demo; named in {@code project.json}. */
public final class TpsProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return TpsDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return TpsDemo.mapScene(map);
    }
}
