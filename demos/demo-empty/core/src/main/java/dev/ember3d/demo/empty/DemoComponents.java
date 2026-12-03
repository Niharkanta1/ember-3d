package dev.ember3d.demo.empty;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;

/** The demo's components, also read at build time for the R8 keep rules and the component schema (F3-003). */
public final class DemoComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        registry.register(ReferenceGrid.class, ReferenceGrid::new);
    }
}
