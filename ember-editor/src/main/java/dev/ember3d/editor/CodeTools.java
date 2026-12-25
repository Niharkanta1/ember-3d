package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.Tones;
import imgui.ImGui;
import imgui.ImGuiListClipper;
import imgui.callback.ImListClipperCallback;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** From the editor to the code (F3-168): opens files in the user's code editor, and the panel that lists uses. */
final class CodeTools {

    static final String NAME = "Uses";
    private static final String CHOOSE = "Code editor";
    private static final Log LOG = Log.get("editor");
    private static final long NOTE_NANOS = 12_000_000_000L;

    /** What this needs of the program around it. */
    interface Program {
        void openAsset(String id);

        /** Brings the panel Uses to the front. */
        void showUses();

        /** Asks for a program with the system's own window. */
        void chooseProgram(Consumer<Path> then);
    }

    /** Starts a command; the checks write it down instead. */
    interface Starter {
        void start(List<String> command) throws IOException;
    }

    /**
     * A line of the panel.
     *
     * @param group null for a file of the assets
     * @param run opens it
     */
    private record Row(CodeIndex.Group group, String label, String text, String file, Runnable run) {
    }

    private final Path repo;
    private final Workspace workspace;
    private final Program program;
    Starter starter = CodeEditor::start;

    private ProjectFile project;
    private ExecutorService reader;
    private volatile CodeIndex index;       // written by the reader
    private Queue<Runnable> answers = new ConcurrentLinkedQueue<>();
    private String title;
    private List<Row> rows = List.of();
    private Map<CodeIndex.Group, List<Row>> shown = Map.of();   // what the filter lets through
    private List<Row> shownFiles = List.of();
    private final ImString filter = new ImString(80);

    private List<CodeEditor.Choice> found;  // looked for when the first one is needed
    private Runnable waiting;               // what to open once a code editor was chosen
    private String problem;
    private boolean ask;
    private final ImString arguments = new ImString(200);
    private String note;
    private long noteAt;

    CodeTools(Path repo, Workspace workspace, Program program) {
        this.repo = repo.toAbsolutePath().normalize();
        this.workspace = workspace;
        this.program = program;
    }

    /** Reads the Java files of a project, also when its classes were built again. */
    void open(ProjectFile file, List<Path> sources) {
        if (!file.equals(project)) {
            close();
        }
        project = file;
        if (reader == null) {
            reader = Executors.newSingleThreadExecutor(code -> {
                Thread thread = new Thread(code, "editor-code");
                thread.setDaemon(true);
                return thread;
            });
        }
        reader.execute(() -> {
            long start = System.nanoTime();
            CodeIndex now = CodeIndex.read(repo, file.folder(), sources);
            index = now;
            LOG.debug("Read " + now.size() + " Java files in " + (System.nanoTime() - start) / 1_000_000 + " ms");
        });
    }

    void close() {
        if (reader != null) {
            reader.shutdownNow();
            reader = null;
        }
        answers = new ConcurrentLinkedQueue<>();   // what still runs answers to the old one
        project = null;
        index = null;
        title = null;
        rows = List.of();
        filter();
    }

    /** For the scripted checks. */
    Workspace workspace() {
        return workspace;
    }

    CodeIndex index() {
        return index;
    }

    /** Once a frame. */
    void follow() {
        for (Runnable next = answers.poll(); next != null; next = answers.poll()) {
            next.run();
        }
    }

    /** What was just opened, for the status line; null after a while. */
    String note() {
        return note != null && System.nanoTime() - noteAt < NOTE_NANOS ? note : null;
    }

    private void note(String text) {
        note = text;
        noteAt = System.nanoTime();
    }

    /** Works something out on the reader's thread; what it gives runs in {@link #follow}. */
    private void ask(Supplier<Runnable> work) {
        if (reader == null) {
            return;
        }
        Queue<Runnable> to = answers;
        reader.execute(() -> {
            try {
                to.add(work.get());
            } catch (RuntimeException e) {
                LOG.error("The code could not be searched", e);
            }
        });
    }

    private CodeIndex now() {
        CodeIndex now = index.refreshed();
        index = now;
        return now;
    }

    // ---- Classes ----

    /** Why the class cannot be opened, or null. */
    String problem(String className) {
        CodeIndex now = index;
        return now == null ? "The Java files are still being read"
                : now.has(className) ? null : className + " has no Java file in this repository";
    }

    void openClass(String className) {
        ask(() -> {
            CodeIndex.Place place = now().declaration(className);
            return () -> {
                if (place != null) {
                    open(place.file(), place.line());
                    if (place.group() == CodeIndex.Group.ENGINE) {
                        note(place.file().getFileName() + " is part of " + module(place.file())
                                + ": start the editor again after changing it");
                    }
                }
            };
        });
    }

    private String module(Path file) {
        Path inside = repo.relativize(file);
        return inside.getName(inside.startsWith("kits") ? 1 : 0).toString();
    }

    void showUses(String className) {
        String simple = className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('$')) + 1);
        ask(() -> {
            List<Row> now = new ArrayList<>();
            now().uses(className).forEach(p -> now.add(row(p)));
            return () -> show(simple, now);
        });
    }

    /** Where an asset is used, from the index of assets. */
    void showUses(String asset, AssetIndex assets) {
        Path folder = project.folder();
        ask(() -> {
            List<Row> now = new ArrayList<>();
            Map<String, Long> times = assets.usesOf(asset).stream().filter(u -> u.kind() != AssetIndex.Kind.CODE)
                    .collect(Collectors.groupingBy(AssetIndex.Use::file, Collectors.counting()));
            for (AssetIndex.Use use : assets.usesOf(asset)) {
                if (use.kind() == AssetIndex.Kind.CODE) {
                    Path file = folder.resolve(use.file()).normalize();
                    now.add(row(new CodeIndex.Place(file.startsWith(folder) ? CodeIndex.Group.GAME
                            : CodeIndex.Group.SHARED, file, use.line(), textOf(file, use.line()))));
                } else if (times.containsKey(use.file())) {   // one line for each file
                    long count = times.remove(use.file());
                    AssetInfo user = assets.ofFile(use.file());
                    Path file = assets.assets().resolve(use.file());
                    now.add(new Row(null, user == null ? use.file() : user.id(),
                            use + (count > 1 ? " and " + (count - 1) + " more" : ""), use.file(),
                            user != null ? () -> program.openAsset(user.id()) : () -> open(file, use.line())));
                }
            }
            return () -> show(asset, now);
        });
    }

    private static String textOf(Path file, int line) {
        try {
            List<String> lines = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).lines().toList();
            return line <= lines.size() ? lines.get(line - 1).trim() : "";
        } catch (IOException e) {
            return "";
        }
    }

    private Row row(CodeIndex.Place place) {
        return new Row(place.group(), place.file().getFileName() + ":" + place.line(), place.text(),
                repo.relativize(place.file()).toString().replace('\\', '/'), () -> open(place));
    }

    private void show(String what, List<Row> now) {
        title = what;
        rows = now;
        filter.set("");
        filter();
        program.showUses();
    }

    private void filter() {
        String text = filter.get().trim().toLowerCase(Locale.ROOT);
        Map<CodeIndex.Group, List<Row>> groups = new EnumMap<>(CodeIndex.Group.class);
        List<Row> files = new ArrayList<>();
        for (Row row : rows) {
            if ((row.label() + " " + row.text() + " " + row.file()).toLowerCase(Locale.ROOT).contains(text)) {
                (row.group() == null ? files : groups.computeIfAbsent(row.group(), g -> new ArrayList<>())).add(row);
            }
        }
        shown = groups;
        shownFiles = files;
    }

    // ---- Opening ----

    private void open(CodeIndex.Place place) {
        try {
            open(place.file(), CodeIndex.lineNow(place));   // it may have moved since it was listed
        } catch (IOException e) {
            LOG.warn(place.file() + " cannot be read: " + e.getMessage());
        }
    }

    /** Whether the code editor may be asked to open it: a text inside the repository. */
    boolean canOpen(Path file) {
        if (!SourceFiles.isText(file)) {
            return false;
        }
        try {
            return Files.isRegularFile(file) && file.toRealPath().startsWith(repo.toRealPath());
        } catch (IOException e) {
            return false;
        }
    }

    /** @param line counts from 1; 0 for none */
    void open(Path file, int line) {
        if (!canOpen(file)) {
            LOG.warn("Not opened: " + file + " is no text of this repository");
            return;
        }
        start(() -> open(file, line), file, line);
    }

    /** Opens the whole repository, which is what a code editor can read as a Gradle project. */
    void openRepository() {
        start(this::openRepository, null, 0);
    }

    private void start(Runnable again, Path file, int line) {
        CodeEditor.Choice choice = choice();
        String why = choice == null ? "No code editor was found" : CodeEditor.problem(choice);
        if (why != null) {
            problem = why;
            waiting = again;
            ask = true;
            return;
        }
        if (choice.kind() == CodeEditor.Kind.SYSTEM) {
            Gdx.net.openURI((file == null ? repo : file).toUri().toString());
            return;
        }
        try {
            starter.start(CodeEditor.command(choice, repo, file, line));
            note("Opened " + (file == null ? repo : file.getFileName() + (line > 0 ? ":" + line : "")) + " in "
                    + choice.label());
        } catch (IOException e) {
            LOG.error(choice.label() + " does not start: " + e.getMessage(), e);
            problem = choice.label() + " does not start: " + e.getMessage();
            ask = true;
        }
    }

    /** The user's choice, else the first one found, else null. */
    private CodeEditor.Choice choice() {
        return workspace.codeEditor != null ? workspace.codeEditor : found().isEmpty() ? null : found().get(0);
    }

    private List<CodeEditor.Choice> found() {
        if (found == null) {
            found = CodeEditor.find(System.getenv(),
                    System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win"));
        }
        return found;
    }

    // ---- Panels ----

    void askForEditor() {
        problem = null;
        waiting = null;
        ask = true;
    }

    /** The question for the code editor, when it is open. */
    void drawQuestion() {
        if (ask) {
            ask = false;
            found = null;   // one may have been installed meanwhile
            CodeEditor.Choice now = workspace.codeEditor;
            arguments.set(now != null && now.kind() == CodeEditor.Kind.OTHER ? now.arguments()
                    : CodeEditor.USUAL_ARGUMENTS);
            ImGui.openPopup(CHOOSE);
        }
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() / 2f,
                ImGuiCond.Appearing, 0.5f, 0.5f);
        if (!ImGui.beginPopupModal(CHOOSE, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        if (problem != null) {
            Tones.WARNING.text(problem);
        }
        ImGui.text("Open code and text files with");
        CodeEditor.Choice now = choice();
        List<CodeEditor.Choice> all = new ArrayList<>(found());
        if (now != null && !all.contains(now) && now.kind() != CodeEditor.Kind.SYSTEM) {
            all.add(now);
        }
        all.add(CodeEditor.Choice.SYSTEM);
        for (CodeEditor.Choice each : all) {
            if (ImGui.radioButton(each.label() + (each.program() == null ? "" : "   " + each.program()),
                    each.equals(now))) {
                choose(each);
            }
        }
        if (now != null && now.kind() == CodeEditor.Kind.OTHER) {
            ImGui.setNextItemWidth(20f * ImGui.getFontSize());
            if (ImGui.inputText("what it is told", arguments)) {
                choose(new CodeEditor.Choice(now.kind(), now.program(), arguments.get()));
            }
            ImGui.textDisabled("{file}, {line} and {folder} are filled in");
        } else if (now != null && now.kind() == CodeEditor.Kind.SYSTEM) {
            ImGui.textDisabled("It opens the file, but not at a line");
        }
        if (ImGui.button("Choose a program...")) {
            program.chooseProgram(file -> choose(CodeEditor.of(file)));
        }
        ImGui.sameLine();
        ImGui.beginDisabled(now == null || CodeEditor.problem(now) != null);
        if (ImGui.button(waiting == null ? "Done" : "Open")) {
            Runnable next = waiting;
            waiting = null;
            ImGui.closeCurrentPopup();
            if (next != null) {
                next.run();
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            waiting = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void choose(CodeEditor.Choice choice) {
        workspace.codeEditor = choice;
        problem = CodeEditor.problem(choice);
    }

    /** The panel Uses. */
    void draw() {
        if (title == null) {
            ImGui.textWrapped("Press Uses at a component, or \"Where it is used\" at an asset.");
            return;
        }
        ImGui.text(title + (rows.isEmpty() ? " is not used by a file of the project" : ": " + rows.size()
                + (rows.size() == 1 ? " place" : " places")));
        if (rows.isEmpty()) {
            return;
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(16f * ImGui.getFontSize());
        if (ImGui.inputTextWithHint("##usesFilter", "filter", filter)) {
            filter();
        }
        if (ImGui.beginChild("uses", 0f, 0f, 0, ImGuiWindowFlags.HorizontalScrollbar)) {
            group("Files of the game", shownFiles, true, null);
            group("This game's code", shown.get(CodeIndex.Group.GAME), true, null);
            group("Shared code", shown.get(CodeIndex.Group.SHARED), true, null);
            group("Engine and kits", shown.get(CodeIndex.Group.ENGINE), false,
                    "Start the editor again after a change here");
        }
        ImGui.endChild();
    }

    private void group(String name, List<Row> all, boolean open, String hint) {
        if (all == null || all.isEmpty() || !ImGui.collapsingHeader(name + " (" + all.size() + ")###" + title + name,
                open ? ImGuiTreeNodeFlags.DefaultOpen : ImGuiTreeNodeFlags.None)) {
            return;
        }
        if (hint != null) {
            ImGui.textDisabled(hint);
        }
        Row[] clicked = new Row[1];
        ImGuiListClipper.forEach(all.size(), new ImListClipperCallback() {
            @Override
            public void accept(int i) {
                Row row = all.get(i);
                if (ImGui.textLink(row.label() + "##" + name + i)) {
                    clicked[0] = row;
                }
                if (ImGui.isItemHovered()) {
                    ImGui.setTooltip(row.file());
                }
                ImGui.sameLine();
                ImGui.textDisabled(row.text());
            }
        });
        if (clicked[0] != null) {
            clicked[0].run().run();
        }
    }

    /** For the scripted checks: the lines of the panel, as {@code GAME Hud.java:97}. */
    List<String> lines() {
        return rows.stream().map(r -> r.group() + " " + r.label()).toList();
    }

    /** For the scripted checks: clicks the line with this label. */
    void click(String label) {
        rows.stream().filter(r -> r.label().equals(label)).findFirst().orElseThrow().run().run();
    }
}
