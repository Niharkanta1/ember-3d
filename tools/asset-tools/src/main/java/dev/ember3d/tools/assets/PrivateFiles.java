package dev.ember3d.tools.assets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The files that {@code .gitignore} keeps out of git, such as those of a pack one may not pass on (F3-106). */
public final class PrivateFiles {

    private PrivateFiles() {
    }

    /** Those of {@code paths}, relative to {@code folder} and with '/', that git ignores; none without git. */
    public static Set<String> of(Path folder, Collection<String> paths) {
        Set<String> out = new HashSet<>();
        if (paths.isEmpty()) {
            return out;
        }
        Path in = null;
        Path found = null;
        try {
            in = Files.createTempFile("ember-paths", ".txt");
            found = Files.createTempFile("ember-ignored", ".txt");
            Files.writeString(in, String.join("\0", paths));   // through files: neither side can wait for the other
            Process git = new ProcessBuilder(List.of("git", "check-ignore", "-z", "--stdin"))
                    .directory(folder.toFile()).redirectInput(in.toFile()).redirectOutput(found.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            git.waitFor();
            for (String path : Files.readString(found, StandardCharsets.UTF_8).split("\0")) {
                if (!path.isEmpty()) {
                    out.add(path);
                }
            }
        } catch (IOException e) {
            return out;   // no git here
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            delete(in);
            delete(found);
        }
        return out;
    }

    private static void delete(Path file) {
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            file.toFile().deleteOnExit();
        }
    }
}
