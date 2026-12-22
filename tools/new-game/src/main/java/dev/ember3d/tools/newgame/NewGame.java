package dev.ember3d.tools.newgame;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The project generator (F3-007; Ember2D F-027): writes a game into {@code games/<name>} from a template, and adds it
 * to {@code settings.gradle}. The {@code blank} template's core comes from {@code tools/new-game/templates/blank}; its
 * desktop and Android launchers are copied from {@code demos/demo-empty} (F3-009) with renames. Run through
 * {@code ./gradlew newGame}.
 */
public final class NewGame {

    /** Templates: only {@code blank}; genre templates arrive with the games and demos that define them (ADR3-007). */
    public static final List<String> TEMPLATES = List.of("blank");

    /** The demo whose desktop and Android launchers the blank template uses. */
    static final String BLANK_LAUNCHERS = "demo-empty";

    /** The folder new games are written into (ADR3-007). */
    static final String GAMES = "games";

    private static final String LAUNCHER_PACKAGE = "dev.ember3d.demo.empty";
    private static final String LAUNCHER_CONFIG_CLASS = "EmptyDemo";
    private static final String LAUNCHER_COMPONENTS_CLASS = "DemoComponents";

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
    private static final Pattern SEGMENT = Pattern.compile("[a-z][a-z0-9_]*");
    private static final int MAX_NAME = 40;
    private static final int MAX_TITLE = 60;
    private static final String TITLE_FORBIDDEN = "\"'\\<>&";

    private static final Set<String> KEYWORDS = Set.of("abstract", "assert", "boolean", "break", "byte", "case",
            "catch", "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends",
            "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "native", "new", "package", "private", "protected", "public", "return", "short",
            "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try",
            "void", "volatile", "while", "true", "false", "null", "var", "record", "yield", "sealed", "permits",
            "_");

    /** Text files get the renames; everything else is copied as is. */
    private static final Set<String> TEXT_EXTENSIONS = Set.of("java", "gradle", "xml", "pro", "txt", "md",
            "properties");

    private NewGame() {
    }

    /** The generator's options; build them with {@link #of}. */
    public record Options(String name, String pkg, String title, String template) {

        /** Fills the defaults: the title from the name, the {@code blank} template. */
        public static Options of(String name, String pkg, String title, String template) {
            String n = name == null ? "" : name.trim();
            String p = pkg == null ? "" : pkg.trim();
            String t = title == null || title.isBlank() ? defaultTitle(n) : title.trim();
            String tm = template == null || template.isBlank() ? "blank" : template.trim().toLowerCase(Locale.ROOT);
            return new Options(n, p, t, tm);
        }

        /** Every rule the options break; empty when they are valid. */
        public List<String> problems() {
            List<String> problems = new ArrayList<>();
            if (name.isEmpty()) {
                problems.add("gameName is required (for example -PgameName=my-game)");
            } else if (!NAME.matcher(name).matches()) {
                problems.add("gameName '" + name + "' must be lower-case words joined by '-' (letters and digits, "
                        + "starting with a letter), for example my-game");
            } else if (name.length() > MAX_NAME) {
                problems.add("gameName '" + name + "' is longer than " + MAX_NAME + " characters");
            }
            if (pkg.isEmpty()) {
                problems.add("gamePackage is required (for example -PgamePackage=com.example.mygame)");
            } else {
                String[] segments = pkg.split("\\.", -1);
                if (segments.length < 2) {
                    problems.add("gamePackage '" + pkg + "' needs at least two parts, for example com.example.mygame");
                }
                for (String segment : segments) {
                    if (!SEGMENT.matcher(segment).matches()) {
                        problems.add("gamePackage '" + pkg + "': part '" + segment + "' must be lower-case letters, "
                                + "digits and '_', starting with a letter");
                    } else if (KEYWORDS.contains(segment)) {
                        problems.add("gamePackage '" + pkg + "': part '" + segment + "' is a Java keyword");
                    }
                }
                // The repository's own demos and games (F3-044) may use dev.ember3d.demo.* and dev.ember3d.games.*.
                if ((pkg.equals("dev.ember3d") || pkg.startsWith("dev.ember3d."))
                        && !pkg.startsWith("dev.ember3d.demo.") && !pkg.startsWith("dev.ember3d.games.")) {
                    problems.add("gamePackage '" + pkg + "' is inside the engine's package dev.ember3d; use your own");
                }
                if (pkg.equals(LAUNCHER_PACKAGE)) {
                    problems.add("gamePackage '" + pkg + "' is the template's own package");
                }
            }
            if (title.isEmpty()) {
                problems.add("gameTitle must not be empty");
            } else {
                if (title.length() > MAX_TITLE) {
                    problems.add("gameTitle is longer than " + MAX_TITLE + " characters");
                }
                for (int i = 0; i < title.length(); i++) {
                    char c = title.charAt(i);
                    if (Character.isISOControl(c) || TITLE_FORBIDDEN.indexOf(c) >= 0) {
                        problems.add("gameTitle must not contain line breaks or any of " + TITLE_FORBIDDEN);
                        break;
                    }
                }
            }
            if (!TEMPLATES.contains(template)) {
                problems.add("template '" + template + "' is unknown; use one of " + String.join(", ", TEMPLATES));
            }
            return problems;
        }

        /** The words of the name, capitalised and joined: {@code my-game} gives {@code MyGame}. */
        public String pascalName() {
            StringBuilder out = new StringBuilder();
            for (String word : name.split("-")) {
                if (!word.isEmpty()) {
                    out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
                }
            }
            return out.toString();
        }

        /** The config class: {@code forest-run} gives {@code ForestRunGame}, {@code space-game} gives {@code SpaceGame}. */
        public String className() {
            String pascal = pascalName();
            return pascal.endsWith("Game") ? pascal : pascal + "Game";
        }

        /** The component setup class: {@code forest-run} gives {@code ForestRunComponents}. */
        public String componentsClassName() {
            return pascalName() + "Components";
        }

        /** What tells the editor about the game (F3-102): {@code forest-run} gives {@code ForestRunProject}. */
        public String projectClassName() {
            return pascalName() + "Project";
        }
    }

    static String defaultTitle(String name) {
        StringBuilder out = new StringBuilder();
        for (String word : name.split("-")) {
            if (!word.isEmpty()) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }

    /** Thrown when the options or the target folder are refused; nothing was written. */
    public static final class GeneratorException extends Exception {
        private static final long serialVersionUID = 1L;
        private final List<String> problems;

        GeneratorException(List<String> problems) {
            super("Cannot create the game:\n  " + String.join("\n  ", problems));
            this.problems = List.copyOf(problems);
        }

        public List<String> problems() {
            return problems;
        }
    }

    /**
     * Writes a game from {@code repo}'s templates and {@code demo-empty} launchers into
     * {@code target}/games/&lt;name&gt; and adds it to {@code target}/settings.gradle. {@code target} is usually
     * {@code repo} itself.
     *
     * @return the files written, relative to {@code target}
     * @throws GeneratorException listing every problem, before anything is written
     */
    public static List<Path> generate(Path repo, Path target, Options options) throws IOException, GeneratorException {
        List<String> problems = new ArrayList<>(options.problems());
        Path game = target.resolve(GAMES).resolve(options.name());
        Path settings = target.resolve("settings.gradle");
        Path launchers = repo.resolve("demos").resolve(BLANK_LAUNCHERS);
        Path templates = repo.resolve("tools/new-game/templates").resolve(options.template());
        if (problems.isEmpty()) {
            if (Files.exists(game)) {
                problems.add(GAMES + "/" + options.name() + " already exists");
            }
            if (!Files.isRegularFile(settings)) {
                problems.add("settings.gradle not found in " + target);
            } else if (Files.readString(settings, StandardCharsets.UTF_8)
                    .contains("'" + GAMES + ":" + options.name() + ":core'")) {
                problems.add("settings.gradle already includes " + GAMES + ":" + options.name());
            }
            if (!Files.isDirectory(launchers)) {
                problems.add("template folder " + launchers + " not found");
            }
            if (!Files.isDirectory(templates)) {
                problems.add("template folder " + templates + " not found");
            }
        }
        if (!problems.isEmpty()) {
            throw new GeneratorException(problems);
        }

        List<Path> written = new ArrayList<>();
        Renamer renamer = new Renamer(options);
        copyTree(launchers.resolve("desktop"), game.resolve("desktop"), renamer, target, written);
        copyTree(launchers.resolve("android"), game.resolve("android"), renamer, target, written);
        writeTemplates(templates, game, options, target, written);   // the core, and project.json (F3-102)
        register(settings, options.name());
        written.add(target.relativize(settings));
        return written;
    }

    /** The renaming rules for demo-empty's launchers (F3-007, "Renaming rules for the launchers"), in order. */
    static final class Renamer {
        private final Map<String, String> text = new LinkedHashMap<>();
        private final Map<String, String> paths = new LinkedHashMap<>();

        Renamer(Options options) {
            String gameDir = GAMES + "/" + options.name();
            // 1. The package.
            text.put(LAUNCHER_PACKAGE, options.pkg());
            // 2. The config and component setup classes.
            text.put(LAUNCHER_CONFIG_CLASS, options.className());
            text.put(LAUNCHER_COMPONENTS_CLASS, options.componentsClassName());
            // 3. Titles and descriptions.
            text.put("Ember3D Empty Scene", options.title());
            text.put("Empty Scene", options.title());   // the Android name, without "Ember3D"
            text.put("Empty 3D scene demo (F3-009)", options.title());
            text.put("the empty 3D scene demo", "the game");
            text.put("Starts the demo.", "Starts the game.");
            text.put("The demo's", "The game's");
            text.put("the demo's", "the game's");
            // 4. Module paths, folders and the log name.
            text.put(":demos:" + BLANK_LAUNCHERS, ":" + GAMES + ":" + options.name());
            text.put("demos/" + BLANK_LAUNCHERS, gameDir);
            text.put(BLANK_LAUNCHERS, options.name());

            paths.put(LAUNCHER_PACKAGE.replace('.', '/'), options.pkg().replace('.', '/'));
        }

        String apply(String content) {
            String out = content;
            for (Map.Entry<String, String> rule : text.entrySet()) {
                out = out.replace(rule.getKey(), rule.getValue());
            }
            return out;
        }

        String applyToPath(String relative) {
            String out = relative;
            for (Map.Entry<String, String> rule : paths.entrySet()) {
                out = out.replace(rule.getKey(), rule.getValue());
            }
            return out;
        }
    }

    static boolean skipped(Path relative) {
        for (Path part : relative) {
            String name = part.toString();
            if (name.startsWith(".") || name.equals("build") || name.equals("bin") || name.equals("logs")
                    || name.endsWith(".iml")) {
                return true;
            }
        }
        return false;
    }

    static boolean isText(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot >= 0 && TEXT_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private static void copyTree(Path from, Path to, Renamer renamer, Path target, List<Path> written)
            throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(from)) {
            files = walk.filter(Files::isRegularFile).filter(f -> !skipped(from.relativize(f))).sorted().toList();
        }
        for (Path file : files) {
            String relative = from.relativize(file).toString().replace('\\', '/');
            Path out = to.resolve(renamer.applyToPath(relative));
            Files.createDirectories(out.getParent());
            if (isText(file)) {
                writeText(out, renamer.apply(Files.readString(file, StandardCharsets.UTF_8)));
            } else {
                Files.copy(file, out);
            }
            written.add(target.relativize(out));
        }
    }

    private static void writeTemplates(Path templates, Path game, Options options, Path target, List<Path> written)
            throws IOException {
        String pkgPath = options.pkg().replace('.', '/');
        List<Path> files;
        try (Stream<Path> walk = Files.walk(templates)) {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path file : files) {
            String relative = templates.relativize(file).toString().replace('\\', '/');
            relative = relative.replace("_package_", pkgPath).replace("_Game_", options.className())
                    .replace("_Project_", options.projectClassName())
                    .replace("_Components_", options.componentsClassName());
            if (relative.endsWith(".tmpl")) {
                relative = relative.substring(0, relative.length() - ".tmpl".length());
            }
            Path out = game.resolve(relative);
            String content = Files.readString(file, StandardCharsets.UTF_8)
                    .replace("@PACKAGE@", options.pkg())
                    .replace("@GAME@", options.className())
                    .replace("@PROJECT@", options.projectClassName())
                    .replace("@COMPONENTS@", options.componentsClassName())
                    .replace("@TITLE@", options.title())
                    .replace("@NAME@", options.name());
            writeText(out, content);
            written.add(target.relativize(out));
        }
    }

    private static void writeText(Path out, String content) {
        try {
            Files.createDirectories(out.getParent());
            Files.writeString(out, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void register(Path settings, String name) throws IOException {
        String content = Files.readString(settings, StandardCharsets.UTF_8);
        String nl = content.contains("\r\n") ? "\r\n" : "\n";
        StringBuilder out = new StringBuilder(content);
        if (!content.endsWith("\n")) {
            out.append(nl);
        }
        out.append(nl).append("// ").append(name).append(" (created by newGame, F3-007)").append(nl);
        for (String module : List.of("core", "desktop", "android")) {
            out.append("include '").append(GAMES).append(':').append(name).append(':').append(module).append('\'')
                    .append(nl);
        }
        Files.writeString(settings, out.toString(), StandardCharsets.UTF_8);
    }

    /** {@code --name= --package= --title= --template=}; run from the repository root. */
    public static void main(String[] args) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String arg : args) {
            int eq = arg.indexOf('=');
            if (arg.startsWith("--") && eq > 2) {
                values.put(arg.substring(2, eq), arg.substring(eq + 1));
            }
        }
        Options options = Options.of(values.get("name"), values.get("package"), values.get("title"),
                values.get("template"));
        Path repo = Path.of("").toAbsolutePath();
        try {
            List<Path> written = generate(repo, repo, options);
            String module = ":" + GAMES + ":" + options.name();
            System.out.println("Created " + GAMES + "/" + options.name() + " (core, desktop, android) from the '"
                    + options.template() + "' template (" + written.size() + " files):");
            System.out.println("  package " + options.pkg() + ", classes " + options.className() + " and "
                    + options.componentsClassName() + ", title \"" + options.title() + "\"");
            System.out.println("  added to settings.gradle");
            System.out.println("Run it with:");
            System.out.println("  ./gradlew " + module + ":desktop:run");
            System.out.println("  ./gradlew " + module + ":android:installDebug");
            System.out.println("  ./gradlew " + module + ":core:test");
        } catch (GeneratorException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        } catch (IOException | UncheckedIOException e) {
            System.err.println("Creating the game failed: " + e.getMessage());
            System.exit(2);
        }
    }
}
