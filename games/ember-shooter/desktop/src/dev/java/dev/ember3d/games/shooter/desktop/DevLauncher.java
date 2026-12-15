package dev.ember3d.games.shooter.desktop;

import dev.ember3d.games.shooter.ShooterGame;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import dev.ember3d.devtools.EditorOptions;
import java.nio.file.Path;

/**
 * Dev launcher ({@code gradlew :games:ember-shooter:desktop:run}): the desktop launcher plus hot reload and the dev tools
 * (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by the Gradle
 * {@code run} task) and watches it. Not part of release builds.
 *
 * <p>Options (F3-043, F3-044): {@code --slot <1-3>} the slot the other options use (default 1); {@code --seed <n>} a
 * fixed seed for New world; {@code --walk <rooms>} starts a fresh world and
 * walks the player through that many rooms for the measurements ({@code -Dember.exitAfterWalk=true} quits after);
 * {@code --fresh} starts a fresh world without the title; {@code --continue} takes the title's Continue at once; {@code --map} opens the full
 * map at start; {@code --boss <1-3>} starts in the boss room, one hit before that phase (F3-049).
 */
public final class DevLauncher {

    private DevLauncher() {
    }

    public static void main(String[] args) {
        ShooterGame.Options options = new ShooterGame.Options();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--seed" -> options.seed = Long.parseLong(args[++i]);
                case "--walk" -> options.walk = Integer.parseInt(args[++i]);
                case "--fresh" -> options.fresh = true;
                case "--continue" -> options.resume = true;
                case "--map" -> options.map = true;
                case "--boss" -> options.boss = Integer.parseInt(args[++i]);
                case "--slot" -> options.slot = Integer.parseInt(args[++i]);
                default -> throw new IllegalArgumentException("Unknown option " + args[i]
                        + " (use --slot <1-3>, --seed <n>, --walk <rooms>, --fresh, --continue, --map, --boss <1-3>)");
            }
        }
        DesktopLauncher.launch(options, config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
            }
        }, game -> {
            EditorOptions editor = new EditorOptions();
            editor.mapScene = ShooterGame::mapScene;
            editor.roomCell = ShooterGame.CELL;
            return DevTools.wrap(game, editor);
        });
    }
}
