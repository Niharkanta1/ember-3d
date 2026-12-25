package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/** The user's code editor: which one it is, and how it is told a file and a line (F3-168). */
final class CodeEditor {

    enum Kind {
        VS_CODE("VS Code"),
        /** Android Studio is one as well. */
        INTELLIJ("IntelliJ IDEA"),
        OTHER("Another program"),
        /** What the system has for the ending of a file; it cannot be told a line. */
        SYSTEM("The program your computer has for each kind of file");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /**
     * @param program null only for {@link Kind#SYSTEM}
     * @param arguments only for {@link Kind#OTHER}: with {file}, {line} and {folder}, apart by spaces
     */
    record Choice(Kind kind, Path program, String arguments) {

        static final Choice SYSTEM = new Choice(Kind.SYSTEM, null, "");

        String label() {
            boolean studio = program != null && program.getFileName().toString().startsWith("studio");
            return studio ? "Android Studio" : kind.label;
        }

        JsonValue toJson() {
            JsonValue out = new JsonValue(JsonValue.ValueType.object);
            out.addChild("kind", new JsonValue(kind.name().toLowerCase(Locale.ROOT)));
            out.addChild("program", new JsonValue(program == null ? "" : program.toString()));
            out.addChild("arguments", new JsonValue(arguments));
            return out;
        }

        /** Null when it says nothing that can be used. */
        static Choice read(JsonValue json) {
            if (json == null || !json.isObject()) {
                return null;
            }
            try {
                Kind kind = Kind.valueOf(json.getString("kind", "").toUpperCase(Locale.ROOT));
                String program = json.getString("program", "");
                return kind == Kind.SYSTEM ? SYSTEM : program.isBlank() ? null
                        : new Choice(kind, Path.of(program), json.getString("arguments", ""));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /** What a program of the user's own gets when nothing else is written. */
    static final String USUAL_ARGUMENTS = "{file}";

    private CodeEditor() {
    }

    /** The programs on this computer, the best first. Looks at files only and starts nothing. */
    static List<Choice> find(Map<String, String> environment, boolean windows) {
        Map<String, String> env = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);   // "Path" on Windows
        env.putAll(environment);
        Set<Path> code = new LinkedHashSet<>();
        Set<Path> idea = new LinkedHashSet<>();
        for (String folder : env.getOrDefault("PATH", "").split(File.pathSeparator)) {
            Path at = path(folder.replace("\"", ""));
            if (at == null) {
                continue;
            }
            if (windows) {
                if (Files.isRegularFile(at.resolve("code.cmd")) && at.getParent() != null) {
                    code.add(at.getParent().resolve("Code.exe"));   // not code.cmd, which needs a shell
                }
                idea.add(at.resolve("idea64.exe"));
            } else {
                code.add(at.resolve("code"));
                idea.add(at.resolve("idea"));
            }
        }
        if (windows) {
            Path own = path(env.get("LOCALAPPDATA"));
            Path all = path(env.get("ProgramFiles"));
            for (Path programs : new Path[] {own == null ? null : own.resolve("Programs"), all}) {
                if (programs != null) {
                    code.add(programs.resolve("Microsoft VS Code/Code.exe"));
                    newest(programs, "IntelliJ").forEach(f -> idea.add(f.resolve("bin/idea64.exe")));
                    newest(programs.resolve("JetBrains"), "IntelliJ")
                            .forEach(f -> idea.add(f.resolve("bin/idea64.exe")));
                    idea.add(programs.resolve("Android/Android Studio/bin/studio64.exe"));
                    idea.add(programs.resolve("Android Studio/bin/studio64.exe"));
                }
            }
        } else {
            code.add(Path.of("/Applications/Visual Studio Code.app/Contents/Resources/app/bin/code"));
            idea.add(Path.of("/Applications/IntelliJ IDEA.app/Contents/MacOS/idea"));
        }
        List<Choice> out = new ArrayList<>();
        code.stream().filter(Files::isRegularFile).forEach(p -> out.add(new Choice(Kind.VS_CODE, p, "")));
        idea.stream().filter(Files::isRegularFile).forEach(p -> out.add(new Choice(Kind.INTELLIJ, p, "")));
        return out;
    }

    private static Path path(String text) {
        try {
            return text == null || text.isBlank() ? null : Path.of(text.trim());
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /** The folders of a program that has its version in the name, the highest first. */
    private static List<Path> newest(Path folder, String name) {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> all = Files.list(folder)) {
            return all.filter(f -> f.getFileName().toString().startsWith(name))
                    .sorted(Comparator.comparing((Path f) -> version(f.getFileName().toString())).reversed()).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** With every number as long as the others, so that 2024.10 comes after 2024.9. */
    private static String version(String name) {
        StringBuilder out = new StringBuilder();
        for (String part : name.split("\\D+")) {
            out.append("0".repeat(Math.max(0, 8 - part.length()))).append(part);
        }
        return out.toString();
    }

    /** What the user chose by its file, told by its name. */
    static Choice of(Path program) {
        String name = program.getFileName().toString().toLowerCase(Locale.ROOT).replaceAll("\\.exe$", "");
        return switch (name) {
            case "code", "code - insiders" -> new Choice(Kind.VS_CODE, program, "");
            case "idea", "idea64", "studio", "studio64" -> new Choice(Kind.INTELLIJ, program, "");
            default -> new Choice(Kind.OTHER, program, USUAL_ARGUMENTS);
        };
    }

    /** Why this program cannot be used, or null. */
    static String problem(Choice choice) {
        if (choice.kind() == Kind.SYSTEM) {
            return null;
        }
        String name = choice.program().getFileName() == null ? "" : choice.program().getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).matches(".*\\.(bat|cmd)")) {
            return name + " is a script, which Windows would run in a shell: choose the program's .exe";
        }
        return Files.isRegularFile(choice.program()) ? null
                : choice.label() + " is not at " + choice.program() + " any more";
    }

    /**
     * The command as a list, never one text for a shell.
     *
     * @param repository the folder the code editor shows beside the file
     * @param file null opens only the folder
     * @param line counts from 1; 0 for none
     */
    static List<String> command(Choice choice, Path repository, Path file, int line) {
        List<String> out = new ArrayList<>(List.of(choice.program().toString()));
        switch (choice.kind()) {
            case VS_CODE -> {
                out.add(repository.toString());
                if (file != null) {
                    out.add("--goto");
                    out.add(file + (line > 0 ? ":" + line : ""));
                }
            }
            case INTELLIJ -> {
                out.add(repository.toString());
                if (file != null) {
                    if (line > 0) {
                        out.add("--line");
                        out.add(String.valueOf(line));
                    }
                    out.add(file.toString());
                }
            }
            case OTHER -> {
                for (String part : choice.arguments().trim().split("\\s+")) {   // before the names, which have spaces
                    if (!part.isEmpty() && (file != null || !part.contains("{file}"))) {
                        out.add(filled(part, repository, file, line));
                    }
                }
                if (file == null) {
                    if (!out.contains(repository.toString())) {
                        out.add(repository.toString());
                    }
                }
            }
            case SYSTEM -> throw new IllegalArgumentException("The system opens files by itself");
        }
        return out;
    }

    private static String filled(String part, Path repository, Path file, int line) {
        return part.replace("{line}", String.valueOf(Math.max(1, line)))
                .replace("{folder}", repository.toString())
                .replace("{file}", file == null ? "" : file.toString());
    }

    /** Starts it and does not wait. */
    static void start(List<String> command) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().remove("ELECTRON_RUN_AS_NODE");   // VS Code would be no window but a console
        builder.start().getOutputStream().close();
    }
}
