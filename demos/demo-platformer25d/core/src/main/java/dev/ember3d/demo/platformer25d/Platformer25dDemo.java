package dev.ember3d.demo.platformer25d;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer.scene.PlatformerGame;
import dev.ember3d.ui.RebindMenu;
import java.util.List;

/** The side-view platformer's setup, shared by the desktop and Android launchers. */
public final class Platformer25dDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-platformer25d";

    private static final PlatformerGame GAME = new PlatformerGame(NAME, "Ember Run",
            "Reach the flag on the ridge, and find the four hidden coins", "map.side-level", "input.side-view",
            List.of(RebindMenu.axis("move", "left", "Run left"), RebindMenu.axis("move", "right", "Run right"),
                    RebindMenu.action("jump", "Jump"), RebindMenu.action("drop", "Let go, drop through"),
                    RebindMenu.action("call", "Call a lift"), RebindMenu.action("pause", "Pause")),
            false, Platformer25dDemo::mapScene);

    private Platformer25dDemo() {
    }

    /** The scene that plays a map, also for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new SideViewScene(GAME, map);
    }

    /** The configuration both launchers use. */
    public static EngineConfig config(boolean devMode) {
        return GAME.config(devMode);
    }
}
