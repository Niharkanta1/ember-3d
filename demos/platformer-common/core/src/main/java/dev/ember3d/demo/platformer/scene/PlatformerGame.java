package dev.ember3d.demo.platformer.scene;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer.component.PlatformerComponents;
import dev.ember3d.save.SaveStore;
import dev.ember3d.ui.RebindMenu;
import java.util.List;
import java.util.function.Function;

/**
 * What makes one of the platformer demos itself.
 *
 * @param name for log files and the app-data folder, for example {@code demo-platformer25d}
 * @param title on the title screen
 * @param goal one line under the title that says what to do
 * @param map the level's asset ID
 * @param inputBindings the input file's asset ID
 * @param keys what the player can bind to other keys
 * @param turnsCamera whether the player turns the camera, and the settings have a page for it
 * @param levelScene makes the scene that plays a map
 */
public record PlatformerGame(String name, String title, String goal, String map, String inputBindings,
        List<RebindMenu.Entry> keys, boolean turnsCamera, Function<String, Scene> levelScene) {

    private static final String BEST_TIME_SUFFIX = ".bestSeconds";

    /** The configuration of all launchers of this demo, starting at the title. */
    public EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.35f, 0.55f, 0.8f, 1f);
        config.components = new PlatformerComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = inputBindings;
        config.saveFolder = name;
        config.firstScene = () -> new TitleScene(this);
        return config;
    }

    Scene playLevel() {
        return levelScene.apply(map);
    }

    /** The best time through the level in seconds, or 0 without one. */
    float bestSeconds(SaveStore saves) {
        return saves.global().getFloat(name + BEST_TIME_SUFFIX, 0f);
    }

    /** Saves a time if it is the best one; returns whether it is. */
    boolean recordTime(SaveStore saves, float seconds) {
        float best = bestSeconds(saves);
        if (best > 0f && best <= seconds) {
            return false;
        }
        saves.global().set(name + BEST_TIME_SUFFIX, seconds);
        saves.flush();
        return true;
    }
}
