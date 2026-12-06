package dev.ember3d.spike.s307;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;

/** No components of its own; the Android build's keep-rules task needs a setup class. */
public final class SpikeComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        // nothing beyond the engine's components
    }
}
