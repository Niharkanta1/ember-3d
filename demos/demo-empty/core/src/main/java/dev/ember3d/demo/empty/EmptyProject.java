package dev.ember3d.demo.empty;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the Empty Scene demo (F3-102); named in {@code project.json}. */
public final class EmptyProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return EmptyDemo.config(devMode);
    }
}
