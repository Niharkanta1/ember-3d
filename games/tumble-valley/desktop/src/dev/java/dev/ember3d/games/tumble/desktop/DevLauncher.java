package dev.ember3d.games.tumble.desktop;

import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import dev.ember3d.games.tumble.TumbleGame;
import dev.ember3d.games.tumble.scene.DevRun;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Dev launcher ({@code gradlew :games:tumble-valley:desktop:run}): the desktop launcher plus hot reload and the dev tools
 * (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by the Gradle
 * {@code run} task) and watches it. Not part of release builds.
 *
 * <p>Options (F3-091, F3-094): {@code --seed <n>} a fixed seed for New game; {@code --play} starts playing without the
 * title; {@code --walk} plays and walks the player to the boss's arena; {@code --run walk|fights|boss|still} one of
 * the budget runs, {@code --level low|medium|high} its graphics level, {@code --minutes <m>} how long its fights or
 * standing go on; each logs its frames against the budgets under {@code budget} and appends the lines to
 * {@value #RUN_LINES} in the working folder; {@code --exit} quits when it ends.
 */
public final class DevLauncher {

    /** The file the budget runs' lines are appended to (F3-094). */
    static final String RUN_LINES = "budget-runs.txt";

    private DevLauncher() {
    }

    public static void main(String[] args) {
        TumbleGame.Options options = new TumbleGame.Options();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--seed" -> options.seed = Long.parseLong(args[++i]);
                case "--play" -> options.play = true;
                case "--walk" -> options.run = DevRun.Kind.WALK;
                case "--run" -> options.run = DevRun.Kind.of(args[++i]);
                case "--level" -> options.level = DevRun.level(args[++i]);
                case "--minutes" -> options.minutes = Float.parseFloat(args[++i]);
                case "--exit" -> options.exitAfterRun = true;
                default -> throw new IllegalArgumentException("Unknown option " + args[i]
                        + " (use --seed <n>, --play, --walk, --run <kind>, --level <level>, --minutes <m>, --exit)");
            }
        }
        options.keepRunLines = DevLauncher::keepRunLines;
        DesktopLauncher.launch(options, config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
            }
        }, DevTools::wrap);
    }

    private static void keepRunLines(List<String> lines) {
        try {
            Files.write(Path.of(RUN_LINES), lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
