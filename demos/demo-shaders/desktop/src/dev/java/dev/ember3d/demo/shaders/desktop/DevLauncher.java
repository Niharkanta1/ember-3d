package dev.ember3d.demo.shaders.desktop;

import dev.ember3d.demo.shaders.ShadersDemo;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;

/**
 * Dev launcher ({@code gradlew :demos:demo-shaders:desktop:run}): the desktop launcher plus hot reload and the dev tools
 * (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by the Gradle
 * {@code run} task) and watches it. Not part of release builds.
 */
public final class DevLauncher {

    private DevLauncher() {
    }

    public static void main(String[] args) {
        ShadersDemo.effects = Boolean.getBoolean("effects");
        ShadersDemo.trails = Boolean.getBoolean("trails");
        ShadersDemo.graphs = Boolean.getBoolean("graphs");
        ShadersDemo.measure = Boolean.getBoolean("measure");
        ShadersDemo.cpuNanos = ManagementFactory.getThreadMXBean()::getCurrentThreadCpuTime;
        DesktopLauncher.launch(config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
            }
        }, DevTools::wrap);
    }
}
