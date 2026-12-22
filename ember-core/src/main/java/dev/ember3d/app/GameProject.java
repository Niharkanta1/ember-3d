package dev.ember3d.app;

import dev.ember3d.core.PublicApi;

/**
 * What a game tells the editor about itself (F3-102, ADR3-014): how it is set up, and how it plays a map. One class in
 * the game's core implements it and needs a constructor without arguments; {@code project.json} in the game's folder
 * names it. Only {@link #config} is required. Games themselves never use it.
 *
 * <pre>{@code
 * public final class MyProject implements GameProject {
 *     public EngineConfig config(boolean devMode) { return MyGame.config(devMode); }
 *     public Scene mapScene(String map) { return new MapScene(map); }   // loads it with LevelLoader in enter()
 * }
 * }</pre>
 */
@PublicApi
public interface GameProject {

    /** The configuration the game starts with; the editor then sets the assets folder and where saves go. */
    EngineConfig config(boolean devMode);

    /**
     * A new scene that plays the map, or the dungeon (F3-112), with this asset ID; null (the default) if the game has
     * none.
     */
    default Scene mapScene(String map) {
        return null;
    }

    /** The cell size of the game's room modules in metres; 0 (the default) without rooms. */
    default float roomCell() {
        return 0f;
    }

    /**
     * Something a panel of the editor asks the game for, for example {@code PlaceSolids}, with which a hand-made
     * place's Check counts its objects; null (the default) if the game has none.
     */
    default <T> T service(Class<T> type) {
        return null;
    }
}
