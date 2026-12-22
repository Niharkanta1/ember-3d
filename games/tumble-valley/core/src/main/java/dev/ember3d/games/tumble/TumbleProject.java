package dev.ember3d.games.tumble;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of Tumble Valley (F3-102); named in {@code project.json}. */
public final class TumbleProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return TumbleGame.config(devMode);
    }
}
