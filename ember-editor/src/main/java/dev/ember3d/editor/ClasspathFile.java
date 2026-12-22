package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * What the Gradle task {@code editorProject} wrote about a game (F3-102): where its classes are and what they are made
 * from. The file's time is that of the last build.
 */
record ClasspathFile(Path file, List<Path> folders, List<Path> libraries, List<Path> sources) {

    static final int VERSION = 1;

    static ClasspathFile read(Path file) throws IOException {
        try {
            JsonValue json = new JsonReader().parse(Files.readString(file));
            if (json == null || json.getInt("version", 0) != VERSION) {
                throw new IOException(file + " is from another version; build the project again");
            }
            return new ClasspathFile(file, paths(json, "folders"), paths(json, "libraries"), paths(json, "sources"));
        } catch (RuntimeException e) {
            throw new IOException(file + " cannot be read: " + e.getMessage(), e);
        }
    }

    private static List<Path> paths(JsonValue json, String key) {
        List<Path> out = new ArrayList<>();
        for (JsonValue v = json.require(key).child; v != null; v = v.next) {
            out.add(Path.of(v.asString()));
        }
        return out;
    }

    /** The class folders first, then libraries; the loader asks the engine before all of them. */
    URL[] urls() throws IOException {
        List<URL> out = new ArrayList<>();
        for (List<Path> part : List.of(folders, libraries)) {
            for (Path p : part) {
                out.add(p.toUri().toURL());
            }
        }
        return out.toArray(new URL[0]);
    }

    /**
     * Whether nothing was changed since the build, so that Gradle need not run. Folders count too: their time changes
     * when a file in them is added, renamed or deleted.
     */
    static boolean isCurrent(Path file) {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try {
            ClasspathFile read = read(file);
            long built = Files.getLastModifiedTime(file).toMillis();
            for (Path folder : read.folders) {
                if (!Files.isDirectory(folder)) {
                    return false;
                }
            }
            for (Path source : read.sources) {
                try (Stream<Path> all = Files.walk(source)) {
                    for (Path p : (Iterable<Path>) all::iterator) {
                        if (Files.getLastModifiedTime(p).toMillis() >= built) {
                            return false;
                        }
                    }
                }
            }
            return true;
        } catch (IOException | RuntimeException e) {
            return false;   // building again repairs it
        }
    }
}
