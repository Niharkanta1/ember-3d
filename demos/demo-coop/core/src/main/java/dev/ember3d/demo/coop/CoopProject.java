package dev.ember3d.demo.coop;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the co-op demo (F3-182); named in {@code project.json}. */
public final class CoopProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return CoopDemo.config(devMode, new CoopDemo.Options());
    }
}
