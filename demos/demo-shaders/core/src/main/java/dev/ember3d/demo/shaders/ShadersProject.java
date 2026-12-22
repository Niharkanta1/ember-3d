package dev.ember3d.demo.shaders;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the Shaders demo (F3-102); named in {@code project.json}. */
public final class ShadersProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return ShadersDemo.config(devMode);
    }
}
