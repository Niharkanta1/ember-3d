package dev.ember3d.demo.viewer;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the Viewer demo (F3-102); named in {@code project.json}. */
public final class ViewerProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return ViewerDemo.config(devMode);
    }
}
