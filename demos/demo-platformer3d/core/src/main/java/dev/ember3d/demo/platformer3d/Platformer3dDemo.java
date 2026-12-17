package dev.ember3d.demo.platformer3d;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer.scene.PlatformerGame;
import dev.ember3d.ui.RebindMenu;
import java.util.List;

/** The third-person platformer's setup, shared by the desktop and Android launchers. */
public final class Platformer3dDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-platformer3d";

    private static final PlatformerGame GAME = new PlatformerGame(NAME, "Ember Valley",
            "Find the five crystals; they open the gate on the tower", "map.valley", "input.third-person",
            List.of(RebindMenu.axis("move", "up", "Run ahead"), RebindMenu.axis("move", "down", "Run back"),
                    RebindMenu.axis("move", "left", "Run left"), RebindMenu.axis("move", "right", "Run right"),
                    RebindMenu.action("jump", "Jump"), RebindMenu.action("drop", "Let go, drop through"),
                    RebindMenu.action("call", "Call a lift"), RebindMenu.action("pause", "Pause")),
            true, Platformer3dDemo::mapScene);

    private Platformer3dDemo() {
    }

    /** The scene that plays a map, also for the editor's Play button. */
    public static Scene mapScene(String map) {
        return new ValleyScene(GAME, map);
    }

    /** The configuration both launchers use. */
    public static EngineConfig config(boolean devMode) {
        return GAME.config(devMode);
    }
}
