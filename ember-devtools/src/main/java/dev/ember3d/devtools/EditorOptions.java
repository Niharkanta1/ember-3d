package dev.ember3d.devtools;

import dev.ember3d.app.Scene;
import dev.ember3d.core.PublicApi;
import java.util.function.Function;

/**
 * What a game tells the in-game editor about itself (F3-058, F3-059), for
 * {@link DevTools#wrap(dev.ember3d.app.EmberGame, EditorOptions)}. Everything is optional.
 *
 * <pre>{@code
 * EditorOptions options = new EditorOptions();
 * options.mapScene = id -> new MapScene(id);   // loads id with LevelLoader in enter()
 * options.roomCell = 12f;                      // the game's RoomModules use 12 m cells
 * }</pre>
 */
@PublicApi
public final class EditorOptions {

    /** Makes the scene that plays the map with the given ID, for the editor's Play button; null for no Play. */
    public Function<String, Scene> mapScene;
    /** The cell size of the game's room modules in metres; 0 when it has none. */
    public float roomCell;
}
