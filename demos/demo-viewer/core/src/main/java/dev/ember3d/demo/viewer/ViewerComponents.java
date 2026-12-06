package dev.ember3d.demo.viewer;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;

/**
 * The demo's components for data: none of its own (it uses engine components only). It exists because the Android
 * build's keep-rules task runs with a game's setup class.
 */
public final class ViewerComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        // nothing beyond the engine's components
    }
}
