package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the components of this package, so maps and prefabs can use them. */
@PublicApi
public final class StrategyKit {

    private StrategyKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Unit.class, Unit::new)
                .register(UnitFighter.class, UnitFighter::new)
                .register(Armour.class, Armour::new)
                .register(Sight.class, Sight::new)
                .register(Building.class, Building::new)
                .register(Construction.class, Construction::new)
                .register(Builder.class, Builder::new)
                .register(ResourceNode.class, ResourceNode::new)
                .register(Gatherer.class, Gatherer::new)
                .register(Production.class, Production::new)
                .register(StartPlace.class, StartPlace::new)
                .register(Colonist.class, Colonist::new)
                .register(Workplace.class, Workplace::new)
                .register(Comfort.class, Comfort::new)
                .register(Heap.class, Heap::new);
    }
}
