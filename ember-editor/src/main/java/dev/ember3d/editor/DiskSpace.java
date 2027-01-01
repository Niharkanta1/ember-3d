package dev.ember3d.editor;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Files of the repository that can be made again, and their removal (F3-172). Looks only into the {@code build} and
 * {@code logs} folders of Gradle modules, and there only at what is listed in {@link Kind}.
 */
final class DiskSpace {

    enum Kind {
        ANDROID_STEPS("Steps of Android builds", "The next build for a phone takes a few minutes longer", true, true),
        CHECKS("Reports and pictures of checks", "They are made again by the next check", true, true),
        PICTURES("Pictures of the asset browser", "They are drawn again when you look at them", true, true),
        LOGS("Logs", "They are of earlier runs", true, true),
        ANDROID_APPS("Built phone apps", "Android's own build folders; exports are kept. Building them again takes minutes",
                false, false);

        final String title;
        final String cost;
        /** Whether the button takes it unless the user says otherwise. */
        final boolean chosen;
        /** Whether it is removed by itself when it is old. */
        final boolean byItself;

        Kind(String title, String cost, boolean chosen, boolean byItself) {
            this.title = title;
            this.cost = cost;
            this.chosen = chosen;
            this.byItself = byItself;
        }
    }

    /** One file or folder that would go. @param changed when anything in it was last written, in milliseconds */
    record Piece(Kind kind, Path path, long bytes, long changed) {
    }

    /** What a cleaning did. @param left files that could not be removed, for example because they are in use */
    record Cleaned(long bytes, int left) {
    }

    private static final Set<String> CLOSED = Set.of("src", "assets", "build", "logs", "bin", "node_modules", "exports");
    private static final int DEPTH = 6;

    private final Path repo;

    DiskSpace(Path repo) {
        this.repo = repo.toAbsolutePath().normalize();
    }

    /** Everything that could go, with its size. Takes a second or so; not for the thread that draws. */
    List<Piece> look() throws IOException {
        List<Piece> out = new ArrayList<>();
        modules(repo, 0, out);
        return out;
    }

    private void modules(Path folder, int depth, List<Piece> out) throws IOException {
        if (Files.isRegularFile(folder.resolve("build.gradle"))) {
            module(folder, out);
        }
        if (depth >= DEPTH) {
            return;
        }
        for (Path each : children(folder)) {
            String name = each.getFileName().toString();
            if (isFolder(each) && !name.startsWith(".") && !CLOSED.contains(name)) {
                modules(each, depth + 1, out);
            }
        }
    }

    private void module(Path folder, List<Piece> out) throws IOException {
        Path build = folder.resolve("build");
        if (isFolder(build)) {
            add(out, Kind.ANDROID_STEPS, build.resolve("intermediates"));
            add(out, Kind.ANDROID_APPS, build.resolve("outputs/apk"));
            add(out, Kind.ANDROID_APPS, build.resolve("outputs/bundle"));
            for (String name : List.of("reports", "test-results", "editor-checks", "pictures", "surface-check")) {
                add(out, Kind.CHECKS, build.resolve(name));
            }
        }
        // The editor's pictures of assets are in the build folder of the game, which has a project.json.
        if (isFolder(folder.resolve("logs"))) {
            for (Path log : children(folder.resolve("logs"))) {
                if (log.getFileName().toString().matches(".*\\.log(\\..*)?")) {
                    add(out, Kind.LOGS, log);
                }
            }
        }
        for (Path at : List.of(folder, folder.getParent())) {
            Path thumbs = at.resolve("build/editor/thumbs");
            if (out.stream().noneMatch(p -> p.path().equals(thumbs))) {
                add(out, Kind.PICTURES, thumbs);
            }
        }
    }

    private static void add(List<Piece> out, Kind kind, Path path) throws IOException {
        if (!Files.exists(path) || Files.isSymbolicLink(path)) {
            return;
        }
        long[] sum = new long[2];
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                sum[0] += attributes.size();
                sum[1] = Math.max(sum[1], attributes.lastModifiedTime().toMillis());
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                return FileVisitResult.CONTINUE;   // gone meanwhile
            }
        });
        if (sum[1] > 0) {
            out.add(new Piece(kind, path, sum[0], sum[1]));
        }
    }

    private static List<Path> children(Path folder) throws IOException {
        try (Stream<Path> all = Files.list(folder)) {
            return all.sorted().toList();
        }
    }

    /** A real one: links, which may lead out of the repository, are not followed. */
    private static boolean isFolder(Path path) {
        return Files.isDirectory(path) && !Files.isSymbolicLink(path);
    }

    static Map<Kind, Long> sizes(Collection<Piece> pieces) {
        Map<Kind, Long> out = new EnumMap<>(Kind.class);
        pieces.forEach(p -> out.merge(p.kind(), p.bytes(), Long::sum));
        return out;
    }

    /** What goes by itself: of the kinds that may, and not written for some days. */
    static List<Piece> old(Collection<Piece> pieces, int days, long now) {
        return pieces.stream().filter(p -> p.kind().byItself && now - p.changed() > days * 86_400_000L).toList();
    }

    /**
     * Removes pieces. A file in use stays, and so do the folders it is in.
     *
     * @param until {@link System#nanoTime()} after which nothing more is begun
     * @throws IllegalArgumentException for a path outside the build and logs folders of this repository
     */
    Cleaned clean(Collection<Piece> pieces, long until) throws IOException {
        long[] bytes = new long[1];
        int[] left = new int[1];
        for (Piece piece : pieces) {
            Path inside = repo.relativize(piece.path().toAbsolutePath().normalize());
            boolean own = false;
            for (Path part : inside) {
                own |= part.toString().equals("build") || part.toString().equals("logs");
            }
            if (inside.startsWith("..") || !own) {
                throw new IllegalArgumentException("Not a file that can be made again: " + piece.path());
            }
            if (!Files.exists(piece.path()) || Files.isSymbolicLink(piece.path())) {
                continue;
            }
            Files.walkFileTree(piece.path(), new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (System.nanoTime() - until > 0) {
                        return FileVisitResult.TERMINATE;
                    }
                    try {
                        Files.delete(file);
                        bytes[0] += attributes.size();
                    } catch (IOException e) {
                        left[0]++;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path folder, IOException e) {
                    try {
                        Files.delete(folder);
                    } catch (IOException notEmpty) {
                        return FileVisitResult.CONTINUE;
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        return new Cleaned(bytes[0], left[0]);
    }

    static String size(long bytes) {
        if (bytes >= 1L << 30) {
            return String.format(Locale.ROOT, "%.1f GB", bytes / (double) (1L << 30));
        }
        return bytes >= 1L << 20 ? bytes / (1L << 20) + " MB" : (bytes + 1023) / 1024 + " KB";
    }
}
