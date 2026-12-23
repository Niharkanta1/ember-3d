package dev.ember3d.demo.strategy;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.selection.SelectionKit;
import dev.ember3d.kit.strategy.StrategyKit;

/** The demo's components: the engine's and the kits'. */
public final class StrategyComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        CommonKit.register(registry);
        SelectionKit.register(registry);
        StrategyKit.register(registry);
    }
}
