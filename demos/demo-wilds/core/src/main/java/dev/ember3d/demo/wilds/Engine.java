package dev.ember3d.demo.wilds;

import dev.ember3d.app.EngineContext;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.i18n.Strings;
import dev.ember3d.input.Input;
import dev.ember3d.save.WorldFlags;

/** What the game needs of the engine; a test makes one without a window. */
record Engine(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Time time, Input input,
        Strings strings, WorldFlags flags) {

    static Engine of(World world, EngineContext context) {
        return new Engine(world, context.assets(), context.prefabs(), context.events(), context.time(),
                context.input(), context.strings(), context.flags());
    }
}
