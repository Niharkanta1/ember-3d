package dev.ember3d.kit.travel;

import dev.ember3d.app.Scene;
import dev.ember3d.core.PublicApi;

/** How a game makes the scene of a map (F3-126), for {@link MapExitSystem}. */
@PublicApi
@FunctionalInterface
public interface MapScenes {

    /**
     * A new scene that plays the map. It puts the player at the spawn point with the tag {@code arrival}, and should
     * have a place for them if there is none.
     */
    Scene create(String map, String arrival);
}
