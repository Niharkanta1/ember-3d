package dev.ember3d.demo.arena;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the Arena demo (F3-102); named in {@code project.json}. */
public final class ArenaProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return ArenaDemo.config(devMode);
    }
}
