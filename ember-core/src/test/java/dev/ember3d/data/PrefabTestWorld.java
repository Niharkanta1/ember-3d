package dev.ember3d.data;

import dev.ember3d.data.PrefabLibraryTest.FakeAssets;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;

/** A world and the prefabs of {@link PrefabChildrenTest}. */
class PrefabTestWorld {

    final ComponentRegistry registry = new ComponentRegistry();
    final FakeAssets assets = new FakeAssets();
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
    final World world = new World(false);

    PrefabTestWorld() {
        new TestComponents.Setup().register(registry);
        assets.put("post", PrefabChildrenTest.POST);
        assets.put("sign", PrefabChildrenTest.SIGN);
    }
}
