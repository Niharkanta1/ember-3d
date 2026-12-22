package dev.ember3d.tools.assets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Finds the user's own Blender (F3-106): where they said, else in {@code BLENDER}, else where it is installed. */
public final class BlenderFinder {

    private static final Pattern COMMAND = Pattern.compile("\"([^\"]+\\.exe)\"", Pattern.CASE_INSENSITIVE);

    private BlenderFinder() {
    }

    /** @param chosen the program that the user chose, or null. Returns null when there is none. */
    public static Path find(String chosen) {
        List<String> places = new ArrayList<>();
        places.add(chosen);
        places.add(System.getenv("BLENDER"));
        for (String place : places) {
            if (place != null && !place.isBlank() && Files.isRegularFile(Path.of(place.trim()))) {
                return Path.of(place.trim());
            }
        }
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
        String path = System.getenv("PATH");
        for (String folder : path == null ? new String[0] : path.split(java.io.File.pathSeparator)) {
            try {
                Path file = Path.of(folder.replace("\"", ""), windows ? "blender.exe" : "blender");
                if (Files.isRegularFile(file)) {
                    return file;
                }
            } catch (RuntimeException e) {
                continue;   // no path at all
            }
        }
        return windows ? onWindows() : elsewhere();
    }

    private static Path onWindows() {
        // How Windows opens .blend files: also right for a Blender from Steam or unpacked anywhere.
        for (String key : new String[] {"HKCR\\Applications\\blender.exe\\shell\\open\\command",
            "HKCR\\blendfile\\shell\\open\\command"}) {
            Matcher m = COMMAND.matcher(output("reg", "query", key, "/ve"));
            if (m.find()) {
                Path file = Path.of(m.group(1)).resolveSibling("blender.exe");   // not its launcher
                if (Files.isRegularFile(file)) {
                    return file;
                }
            }
        }
        String programs = System.getenv("ProgramFiles");
        return programs == null ? null : newest(Path.of(programs, "Blender Foundation"), "blender.exe");
    }

    private static Path elsewhere() {
        for (String place : new String[] {"/Applications/Blender.app/Contents/MacOS/Blender", "/snap/bin/blender"}) {
            if (Files.isRegularFile(Path.of(place))) {
                return Path.of(place);
            }
        }
        return null;
    }

    private static Path newest(Path folder, String name) {
        if (!Files.isDirectory(folder)) {
            return null;
        }
        try (Stream<Path> versions = Files.list(folder)) {
            return versions.map(v -> v.resolve(name)).filter(Files::isRegularFile)
                    .max(Comparator.comparing(Path::toString)).orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static String output(String... command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            process.getOutputStream().close();
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            process.waitFor(5, TimeUnit.SECONDS);
            return out;
        } catch (IOException e) {
            return "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
    }
}
