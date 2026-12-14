package dev.ember3d.demo.world.desktop;

import dev.ember3d.demo.world.WorldDemo;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import java.nio.file.Path;

/**
 * Dev launcher ({@code gradlew :demos:demo-world:desktop:run}): the desktop launcher plus hot reload and the dev tools
 * (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by the Gradle
 * {@code run} task) and watches it. Not part of release builds.
 *
 * <p>Options (F3-043): {@code --seed <n>} a fixed seed for New world; {@code --walk <rooms>} starts a fresh world and
 * walks the player through that many rooms for the measurements ({@code -Dember.exitAfterWalk=true} quits after);
 * {@code --fresh} starts a fresh world without the title; {@code --continue} takes the title's Continue at once; {@code --map} opens the full
 * map at start.
 */
public final class DevLauncher {

    private DevLauncher() {
    }

    public static void main(String[] args) {
        WorldDemo.Options options = new WorldDemo.Options();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--seed" -> options.seed = Long.parseLong(args[++i]);
                case "--walk" -> options.walk = Integer.parseInt(args[++i]);
                case "--fresh" -> options.fresh = true;
                case "--continue" -> options.resume = true;
                case "--map" -> options.map = true;
                default -> throw new IllegalArgumentException("Unknown option " + args[i]
                        + " (use --seed <n>, --walk <rooms>, --fresh, --continue, --map)");
            }
        }
        DesktopLauncher.launch(options, config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
            }
        }, DevTools::wrap);
    }
}
