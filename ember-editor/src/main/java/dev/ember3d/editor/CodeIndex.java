package dev.ember3d.editor;

import dev.ember3d.core.Log;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The Java files a project is made of (F3-168): where a class is, and where it is used. It never changes and is read and
 * asked on a thread of its own; only {@link #has} is quick enough for a frame.
 */
final class CodeIndex {

    enum Group {
        /** The project's own sources. */
        GAME,
        /** Other modules it is built from, such as one that two demos share. */
        SHARED,
        /** A change there needs the editor to be started again. */
        ENGINE
    }

    /** @param line counts from 1; {@code text} is what stands there, without the spaces around it */
    record Place(Group group, Path file, int line, String text) {
    }

    private record Source(Group group, Path file, String packageName, long time, String text) {
    }

    private static final Log LOG = Log.get("editor");
    private static final Set<String> SKIPPED = Set.of("build", "assets", "test", ".gradle", ".git");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?([\\w.]+(?:\\.\\*)?)\\s*;");

    /** By package and file name, as {@code dev.ember3d.kit.common.Health}: the first of a name is the project's. */
    private final Map<String, Source> sources;

    private CodeIndex(Map<String, Source> sources) {
        this.sources = sources;
    }

    /**
     * @param project the project's folder
     * @param shared folders of other modules' sources
     */
    static CodeIndex read(Path repository, Path project, List<Path> shared) {
        Map<String, Source> out = new LinkedHashMap<>();
        collect(out, Group.GAME, project);
        shared.stream().filter(f -> !f.startsWith(project)).forEach(f -> collect(out, Group.SHARED, f));
        for (Path folder : List.of(repository, repository.resolve("kits"))) {
            try (Stream<Path> modules = Files.isDirectory(folder) ? Files.list(folder) : Stream.empty()) {
                modules.filter(m -> !folder.equals(repository) || m.getFileName().toString().startsWith("ember-"))
                        .sorted().forEach(m -> collect(out, Group.ENGINE, m.resolve("src/main/java")));
            } catch (IOException e) {
                LOG.warn("Cannot look for Java files in " + folder + ": " + e.getMessage());
            }
        }
        return new CodeIndex(out);
    }

    private static void collect(Map<String, Source> out, Group group, Path root) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                    // Below "java" a folder is a package, whatever its name is.
                    return !dir.equals(root) && SKIPPED.contains(dir.getFileName().toString()) && !inJava(root, dir)
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    if (file.toString().endsWith(".java")) {
                        Source source = source(group, file, attributes.lastModifiedTime().toMillis());
                        out.putIfAbsent(name(source), source);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOG.warn("Cannot look for Java files in " + root + ": " + e.getMessage());
        }
    }

    private static boolean inJava(Path root, Path dir) {
        for (Path part : root.relativize(dir).getParent() == null ? List.<Path>of() : root.relativize(dir).getParent()) {
            if (part.toString().equals("java")) {
                return true;
            }
        }
        return root.endsWith("java");
    }

    private static Source source(Group group, Path file, long time) throws IOException {
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        Matcher m = PACKAGE.matcher(text);
        return new Source(group, file, m.find() ? m.group(1) : "", time, text);
    }

    private static String name(Source source) {
        String file = source.file().getFileName().toString();
        String simple = file.substring(0, file.length() - ".java".length());
        return source.packageName().isEmpty() ? simple : source.packageName() + "." + simple;
    }

    /** The same with every changed file read again; files that came or went are noticed by a new index only. */
    CodeIndex refreshed() {
        Map<String, Source> out = null;
        for (var entry : sources.entrySet()) {
            Source s = entry.getValue();
            try {
                long time = Files.getLastModifiedTime(s.file()).toMillis();
                if (time != s.time()) {
                    out = out == null ? new LinkedHashMap<>(sources) : out;
                    out.put(entry.getKey(), source(s.group(), s.file(), time));
                }
            } catch (IOException e) {
                continue;   // deleted: opening it says so
            }
        }
        return out == null ? this : new CodeIndex(out);
    }

    int size() {
        return sources.size();
    }

    // ---- Questions ----

    /** The name of the class in whose file another one is written: {@code a.Outer$Inner} is in {@code a.Outer}. */
    private static String outer(String className) {
        int nested = className.indexOf('$', className.lastIndexOf('.') + 2);
        return nested < 0 ? className : className.substring(0, nested);
    }

    /** Whether the file of a class is known; {@code className} as {@link Class#getName()} gives it. */
    boolean has(String className) {
        return sources.containsKey(outer(className));
    }

    /** The declaration of a class, or null. */
    Place declaration(String className) {
        Source source = sources.get(outer(className));
        if (source == null) {
            return null;
        }
        String simple = className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('$')) + 1);
        Matcher m = Pattern.compile("\\b(?:class|interface|enum|record)\\s+" + Pattern.quote(simple) + "\\b")
                .matcher(code(source.text()));
        return m.find() ? place(source, m.start()) : new Place(source.group(), source.file(), 1, "");
    }

    /**
     * The places that name the class: not its own file, comments, texts in quotes and imports. One for each line, those
     * of the project first.
     */
    List<Place> uses(String className) {
        String outer = outer(className);
        Source own = sources.get(outer);
        String packageName = outer.contains(".") ? outer.substring(0, outer.lastIndexOf('.')) : "";
        String dotted = className.replace('$', '.');
        String inFile = packageName.isEmpty() ? dotted : dotted.substring(packageName.length() + 1);
        String simple = inFile.substring(inFile.lastIndexOf('.') + 1);
        List<Place> out = new ArrayList<>();
        for (Source s : sources.values()) {
            if (s == own || !s.text().contains(simple) || !s.packageName().equals(packageName)
                    && !s.text().contains(outer) && !s.text().contains(packageName + ".*")) {
                continue;   // before its comments are looked for, which takes longer
            }
            String code = code(s.text());
            Set<String> imports = new HashSet<>();
            Matcher m = IMPORT.matcher(code);
            int body = 0;
            while (m.find()) {
                imports.add(m.group(1));
                body = m.end();
            }
            Set<String> names = new HashSet<>();
            names.add(dotted);
            String first = outer.substring(outer.lastIndexOf('.') + 1);
            boolean another = imports.stream().anyMatch(i -> i.endsWith("." + first) && !i.equals(outer));
            if (imports.contains(outer) || !another
                    && (imports.contains(packageName + ".*") || s.packageName().equals(packageName))) {
                names.add(inFile);
            }
            if (!inFile.equals(simple) && (imports.contains(dotted)
                    || imports.contains(dotted.substring(0, dotted.lastIndexOf('.')) + ".*"))) {
                names.add(simple);
            }
            int line = -1;
            Matcher use = Pattern.compile("(?<![\\w.$])(?:" + String.join("|", names.stream().map(Pattern::quote)
                    .toList()) + ")(?![\\w$])").matcher(code);
            for (int from = body; use.find(from); from = use.end()) {
                Place place = place(s, use.start());
                if (place.line() != line) {
                    out.add(place);
                    line = place.line();
                }
            }
        }
        return out;   // the sources are in the order of the groups
    }

    private static Place place(Source source, int at) {
        String text = source.text();
        int line = 1;
        for (int i = 0; i < at; i++) {
            line += text.charAt(i) == '\n' ? 1 : 0;
        }
        int end = text.indexOf('\n', at);
        return new Place(source.group(), source.file(), line,
                text.substring(text.lastIndexOf('\n', at - 1) + 1, end < 0 ? text.length() : end).trim());
    }

    /** The line where a place is now: its own, the nearest with the same text, or 0 when it is gone. */
    static int lineNow(Place place) throws IOException {
        List<String> lines = new String(Files.readAllBytes(place.file()), StandardCharsets.UTF_8).lines().toList();
        for (int away = 0; away < lines.size() + place.line(); away++) {
            for (int line : new int[] {place.line() - away, place.line() + away}) {
                if (line >= 1 && line <= lines.size() && lines.get(line - 1).trim().equals(place.text())) {
                    return line;
                }
            }
        }
        return 0;
    }

    /** The same text with spaces for comments and for what stands in quotes, so that every place stays where it is. */
    static String code(String text) {
        char[] out = text.toCharArray();
        int i = 0;
        while (i < out.length) {
            int end;
            if (text.startsWith("//", i)) {
                end = text.indexOf('\n', i);
            } else if (text.startsWith("/*", i)) {
                end = after(text, "*/", i + 2);
            } else if (text.startsWith("\"\"\"", i)) {
                end = i + 3;
                while (end < out.length && !text.startsWith("\"\"\"", end)) {
                    end += out[end] == '\\' ? 2 : 1;
                }
                end += 3;
            } else if (out[i] == '"' || out[i] == '\'') {
                end = i + 1;
                while (end < out.length && text.charAt(end) != out[i] && text.charAt(end) != '\n') {
                    end += text.charAt(end) == '\\' ? 2 : 1;
                }
                end++;
            } else {
                i++;
                continue;
            }
            end = end < 0 ? out.length : Math.min(end, out.length);
            for (int j = i; j < end; j++) {
                out[j] = out[j] == '\n' || out[j] == '\r' ? out[j] : ' ';
            }
            i = Math.max(end, i + 1);
        }
        return new String(out);
    }

    private static int after(String text, String end, int from) {
        int at = text.indexOf(end, from);
        return at < 0 ? -1 : at + end.length();
    }
}
