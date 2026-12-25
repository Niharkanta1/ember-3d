package dev.ember3d.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** What a game can be exported to, and by which Gradle task (F3-173). Knows nothing of ImGui. */
final class Export {

    enum Target {
        PROGRAM("desktop", "exportDesktop"),
        APK("android", "exportApk"),
        BUNDLE("android", "exportBundle");

        final String module;
        final String task;

        Target(String module, String task) {
            this.module = module;
            this.task = task;
        }

        /** @param system {@code os.name} */
        String title(String system) {
            return switch (this) {
                case PROGRAM -> isWindows(system) ? "Windows program (.exe)" : isMac(system) ? "macOS program (.app)"
                        : "Linux program";
                case APK -> "Android app (.apk)";
                case BUNDLE -> "Android bundle for Google Play (.aab)";
            };
        }

        String about(String system) {
            return switch (this) {
                case PROGRAM -> "Runs on " + (isWindows(system) ? "Windows 10 and 11" : isMac(system) ? "macOS" : "Linux")
                        + " without Java installed. " + (isWindows(system) ? "Send the zip file, or the whole folder."
                                : "Made for the system it is exported on.");
                case APK -> "To install by hand, or to send to testers.";
                case BUNDLE -> "Google Play makes the app for each phone from it. It needs your upload key.";
            };
        }
    }

    /** A file or folder that an export made. @param testKey whether it is signed with Android's test key only */
    record Made(Path path, long bytes, boolean testKey) {
        boolean isProgram() {
            return path.toString().endsWith(".exe");
        }
    }

    private static final String LINE = "Exported: ";

    private Export() {
    }

    static boolean isWindows(String system) {
        return system.toLowerCase(Locale.ROOT).contains("win");
    }

    static boolean isMac(String system) {
        return system.toLowerCase(Locale.ROOT).contains("mac");
    }

    /** The task to run, with its path. */
    static String task(ProjectFile project, Target target) {
        String core = project.core();
        return core.substring(0, core.lastIndexOf(':')) + ":" + target.module + ":" + target.task;
    }

    /**
     * Why a project cannot be exported this way, or null.
     *
     * @param sdk what {@code ANDROID_HOME} says, or null
     */
    static String problem(Path repo, ProjectFile project, Target target, String sdk) {
        if (!Files.isRegularFile(project.folder().resolve(target.module).resolve("build.gradle"))) {
            return "The project has no " + target.module + " module";
        }
        if (target != Target.PROGRAM && sdk == null && !namesSdk(repo.resolve("local.properties"))) {
            return "It needs the Android SDK: write sdk.dir=<its folder> into local.properties";
        }
        return null;
    }

    private static boolean namesSdk(Path file) {
        try {
            return Files.isRegularFile(file) && Files.readAllLines(file).stream()
                    .anyMatch(line -> line.strip().startsWith("sdk.dir"));
        } catch (IOException e) {
            return false;
        }
    }

    /** What an export made, from the lines of its build. */
    static List<Made> made(List<String> lines) {
        List<Made> out = new ArrayList<>();
        for (String line : lines) {
            if (!line.startsWith(LINE)) {
                continue;
            }
            try {
                Path path = Path.of(line.substring(LINE.length()).strip());
                if (Files.exists(path)) {
                    boolean whole = path.toString().endsWith(".exe");   // the folder round it counts
                    out.add(new Made(path, size(whole ? path.getParent() : path),
                            path.getFileName().toString().contains(" test-key.")));
                }
            } catch (InvalidPathException e) {
                continue;   // a line of something else
            }
        }
        return out;
    }

    private static long size(Path path) {
        try (Stream<Path> all = Files.walk(path)) {
            return all.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum();
        } catch (IOException e) {
            return 0L;
        }
    }
}
