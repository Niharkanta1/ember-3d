package dev.ember3d.games.shooter;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;

/** What the editor needs to know of Ember Shooter (F3-102); named in {@code project.json}. */
public final class ShooterProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return ShooterGame.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return ShooterGame.mapScene(map);
    }

    @Override
    public float roomCell() {
        return ShooterGame.CELL;
    }
}
