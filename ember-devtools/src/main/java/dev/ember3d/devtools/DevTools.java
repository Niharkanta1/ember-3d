package dev.ember3d.devtools;

import com.badlogic.gdx.ApplicationListener;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.AssetWatcher;
import dev.ember3d.core.PublicApi;
import dev.ember3d.devtools.internal.DevToolsApp;
import dev.ember3d.devtools.internal.ManualReloadWatcher;
import java.util.Objects;
import java.util.function.Function;

/**
 * In-game developer tools for desktop dev builds (F-018, I-160): Dear ImGui panels over the running game, toggled
 * with F1 (F12 saves a screenshot, F2 opens the editor, F3-055): entities, inspector with live editing, animation
 * state, time controls, frame times, debug draw, event log, assets with reload and hot reload status. Never part of
 * release or Android builds.
 *
 * <pre>{@code
 * config.assetsDir = dir;
 * config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));   // optional: Reload buttons
 * new Lwjgl3Application(DevTools.wrap(new EmberGame(config)), windowConfig);
 * }</pre>
 */
@PublicApi
public final class DevTools {

    private DevTools() {
    }

    /** The game with the dev tools drawn after each of its frames, in the same window (LWJGL3 backend only). */
    public static ApplicationListener wrap(EmberGame game) {
        return new DevToolsApp(game, null);
    }

    /**
     * As {@link #wrap(EmberGame)}, and the editor can play maps (F3-058): its Play button saves the open map and starts
     * the scene {@code mapScene} makes for the map's ID, in place of the scene that waits.
     *
     * <pre>{@code
     * DevTools.wrap(game, id -> new MapScene(id));   // loads id with LevelLoader in enter()
     * }</pre>
     */
    public static ApplicationListener wrap(EmberGame game, Function<String, Scene> mapScene) {
        return new DevToolsApp(game, Objects.requireNonNull(mapScene, "mapScene"));
    }

    /** A watcher that also delivers the Assets panel's "Reload" requests; set it as {@code EngineConfig.assetWatcher}. */
    public static AssetWatcher watch(AssetWatcher files) {
        return new ManualReloadWatcher(files);
    }
}
