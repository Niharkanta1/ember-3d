package dev.ember3d.demo.navmesh;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the Navmesh demo (F3-102); named in {@code project.json}. */
public final class NavMeshProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return NavMeshDemo.config(devMode, new NavMeshDemo.Options());
    }
}
