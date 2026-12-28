package dev.ember3d.demo.navmesh.desktop;

import dev.ember3d.demo.navmesh.NavDemoRun;
import dev.ember3d.demo.navmesh.NavMeshDemo;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Dev launcher ({@code gradlew :demos:demo-navmesh:desktop:run}): the desktop launcher plus hot reload and the dev
 * tools (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by the Gradle
 * {@code run} task) and watches it. Not part of release builds.
 *
 * <p>Options (F3-101): {@code --scene tower|crowd|ground} starts in a scene; {@code --run tower|crowd|ground} plays a
 * budget run, {@code --agents <n>} in the crowd, {@code --minutes <m>} long; it logs its lines under {@code budget} and
 * appends them to {@value #RUN_LINES} in the working folder; {@code --exit} quits when it ends.
 * With {@code --plan-every <n>} each agent of a crowd plans in every n-th step only (F3-174).
 */
public final class DevLauncher {

    /** The file the runs' lines are appended to. */
    static final String RUN_LINES = "budget-runs.txt";

    private DevLauncher() {
    }

    public static void main(String[] args) {
        NavMeshDemo.Options options = new NavMeshDemo.Options();
        NavDemoRun.Kind run = null;
        int agents = 50;
        float minutes = 0f;
        boolean exit = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--scene" -> options.scene = NavDemoRun.Kind.of(args[++i]);
                case "--run" -> run = NavDemoRun.Kind.of(args[++i]);
                case "--agents" -> agents = Integer.parseInt(args[++i]);
                case "--minutes" -> minutes = Float.parseFloat(args[++i]);
                case "--plan-every" -> options.planEvery = Integer.parseInt(args[++i]);
                case "--exit" -> exit = true;
                default -> throw new IllegalArgumentException("Unknown option " + args[i]
                        + " (use --scene <scene>, --run <scene>, --agents <n>, --minutes <m>, --plan-every <n>,"
                        + " --exit)");
            }
        }
        if (run != null) {
            options.run = new NavDemoRun(run, agents, minutes, exit, DevLauncher::keepRunLines);
            options.collector = new Beans();
        }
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

    /** The JVM's own collectors. */
    private static final class Beans implements NavMeshDemo.Collector {
        private final List<GarbageCollectorMXBean> beans = ManagementFactory.getGarbageCollectorMXBeans();

        @Override
        public long count() {
            return beans.stream().mapToLong(b -> Math.max(0L, b.getCollectionCount())).sum();
        }

        @Override
        public long millis() {
            return beans.stream().mapToLong(b -> Math.max(0L, b.getCollectionTime())).sum();
        }
    }
}
