package dev.ember3d.demo.coop.desktop;

import dev.ember3d.demo.coop.CoopDemo;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import java.nio.file.Path;

/**
 * Dev launcher ({@code gradlew :demos:demo-coop:desktop:run}): the desktop launcher plus hot reload and the dev tools
 * (F3-006, F1), and the script (F3-182): {@code --args="--players 4 --auto"} plays it with four, {@code --split} in
 * four parts, {@code --no-help} without helping each other up, {@code --measure 60} measures so many seconds,
 * {@code --seed 3} and {@code --exit}. Not part of release builds.
 */
public final class DevLauncher {

    private DevLauncher() {
    }

    public static void main(String[] args) {
        CoopDemo.Options options = new CoopDemo.Options();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--players" -> options.players = Integer.parseInt(args[++i]);
                case "--auto" -> options.auto = true;
                case "--split" -> options.split = true;
                case "--no-help" -> options.help = false;
                case "--measure" -> {
                    options.auto = true;
                    options.measure = true;
                    options.seconds = Float.parseFloat(args[++i]);
                }
                case "--seed" -> options.seed = Long.parseLong(args[++i]);
                case "--exit" -> options.exit = true;
                default -> throw new IllegalArgumentException("Unknown option " + args[i]);
            }
        }
        DesktopLauncher.launch(options, config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
            }
        }, game -> Shots.wrap(DevTools.wrap(game)));
    }
}
