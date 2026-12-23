package dev.ember3d.demo.strategy;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of the strategy demo; named in {@code project.json}. */
public final class StrategyProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return StrategyDemo.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return StrategyDemo.mapScene(map);
    }
}
