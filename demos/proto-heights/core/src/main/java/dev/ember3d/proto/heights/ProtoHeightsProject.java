package dev.ember3d.proto.heights;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;

/** What the editor needs to know of the Heights Prototype demo (F3-102); named in {@code project.json}. */
public final class ProtoHeightsProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return ProtoHeights.config(devMode);
    }
}
