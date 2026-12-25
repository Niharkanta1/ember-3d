package dev.ember3d.editor;

import dev.ember3d.core.Log;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds the files that a project's log lines name: its assets by their path, Java files by their name (F3-118). */
final class SourceFiles {

    private static final Log LOG = Log.get("editor");
    /** What a click may open; never anything that could run. */
    private static final Set<String> OPENED = Set.of("java", "json", "txt", "md", "glsl", "vert", "frag", "gltf",
            "png", "jpg", "properties");
    private static final Set<String> PICTURES = Set.of("png", "jpg");
    private static final Set<String> SKIPPED = Set.of("build", "assets", "node_modules", ".gradle", ".git");

    private final Path assets;
    private final List<Path> roots;
    private Map<String, Path> java;   // looked for when the first one is named

    /** @param roots where Java files are, the first to be preferred */
    SourceFiles(Path assets, List<Path> roots) {
        this.assets = assets.toAbsolutePath().normalize();
        this.roots = roots;
    }

    /** Whether it is a text that a code editor may open; only the name is looked at. */
    static boolean isText(Path file) {
        String name = file.getFileName().toString();
        String ending = name.substring(name.lastIndexOf('.') + 1);
        return OPENED.contains(ending) && !PICTURES.contains(ending);
    }

    /** The file, or null when there is none that may be opened. */
    Path find(String name) {
        String ending = name.substring(name.lastIndexOf('.') + 1);
        if (!OPENED.contains(ending)) {
            return null;
        }
        if (name.indexOf(':') == 1 || name.startsWith("/")) {   // a whole path, as the compiler writes it
            return whole(name);
        }
        if (ending.equals("java")) {
            if (java == null) {
                java = new HashMap<>();
                roots.forEach(this::collect);
            }
            return java.get(name);
        }
        try {
            Path file = assets.resolve(name).normalize();
            return file.startsWith(assets) && Files.isRegularFile(file) ? file : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private Path whole(String name) {
        try {
            Path file = Path.of(name).normalize();
            boolean ours = file.startsWith(assets) || roots.stream().anyMatch(file::startsWith);
            return ours && Files.isRegularFile(file) ? file : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private void collect(Path root) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                    return SKIPPED.contains(dir.getFileName().toString()) ? FileVisitResult.SKIP_SUBTREE
                            : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".java")) {
                        java.putIfAbsent(name, file);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOG.warn("Cannot look for Java files in " + root + ": " + e.getMessage());
        }
    }
}
