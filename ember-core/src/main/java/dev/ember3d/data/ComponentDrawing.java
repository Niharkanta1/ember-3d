package dev.ember3d.data;

import dev.ember3d.assets.Assets;
import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.World;

/**
 * Draws a component's outline in the dev tools and the editor (F3-062), from the component's data alone: the editor's
 * world has no game systems. Added with {@link ComponentRegistry#registerDrawing}.
 */
@PublicApi
public interface ComponentDrawing<T> {

    /**
     * Draws one component; called every frame for every entity that has one, so it should keep what it read.
     *
     * @return null, or why there is nothing to draw, for the editor to show
     */
    String draw(World world, int entity, T component, Assets assets, DebugOverlay debug);
}
