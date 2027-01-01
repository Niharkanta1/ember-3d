package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.LogLevel;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Editor;
import dev.ember3d.devtools.internal.editor.KeptFile;
import dev.ember3d.devtools.internal.editor.PlayedFiles;
import dev.ember3d.ecs.World;
import dev.ember3d.render.EnvironmentValues;
import dev.ember3d.render.Environments;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.Renderer;
import imgui.ImGui;
import imgui.flag.ImGuiPopupFlags;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCharCallback;
import org.lwjgl.glfw.GLFWKeyCallback;

/**
 * Leads the real editor through every project by a script (F3-102, {@code :ember-editor:runChecks}): opens each,
 * changes one's code and reloads it with a map open, makes the setup, {@code enter} and {@code update} fail, quits, and
 * reloads ten times. Writes numbers and pictures to {@code build/editor-checks}. A source file that it changes is put
 * back, also when a check fails.
 */
public final class EditorChecks {

    private record Step(BooleanSupplier ready, Runnable action) {
    }

    private final Path repo = Path.of(System.getProperty("ember.repo"));
    private final Path out = repo.resolve("ember-editor/build/editor-checks");
    private final Path source = repo.resolve(
            "demos/demo-physics/core/src/main/java/dev/ember3d/demo/physics/PhysicsDemo.java");
    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> problems = new ArrayList<>();
    private final ProjectList projects;
    private EditorProgram program;
    private final String phone = System.getProperty("ember.checks.phone", "");   // a real one, or empty
    private String before;
    private final Map<Path, byte[]> assetsBefore = new HashMap<>();
    private int frames;
    private long started;
    private volatile long lastFrame = System.nanoTime();
    private long heap;

    private EditorChecks() throws IOException {
        Files.createDirectories(out);
        for (String own : List.of("layout.ini", "workspace.json", "open-files.json", "open-list.json",
                "keys.json", "devices.json", "marks.json")) {
            Files.deleteIfExists(out.resolve(own));
        }
        if (Files.isDirectory(out.resolve("recovery"))) {   // of a run that was stopped: it would be asked about
            for (Path left : files(out.resolve("recovery"))) {
                Files.deleteIfExists(left);
            }
        }
        projects = new ProjectList(repo, out.resolve("projects.json"));
        start(null);
    }

    /** A program as the next start of the editor makes it, with what the last one wrote. */
    private void start(String project) {
        program = new EditorProgram(repo, projects, new Workspace(out), project) {
            @Override
            public void render() {
                next();
                super.render();
            }
        };
        program.recoveryDir = p -> out.resolve("recovery").resolve(p.id());
        if (phone.isEmpty()) {
            program.adb = new FakeAdb();
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) {
            crash(Path.of(args[0]));
        }
        DesktopLogging.configure(true, "ember-editor-checks");
        EditorChecks checks = new EditorChecks();
        checks.before = Files.readString(checks.source);
        for (Path file : files(checks.assets())) {
            checks.assetsBefore.put(file, Files.readAllBytes(file));
        }
        try {
            checks.script();
            checks.watch();
            EditorMain.open(checks.program, true);
            boolean all = System.getProperty("ember.checks.part", "").isEmpty();
            if (all && checks.steps.isEmpty()) {
                checks.secondStart();
                EditorMain.open(checks.program, true);
            }
            if (all && checks.steps.isEmpty()) {
                checks.afterCrash();
                EditorMain.open(checks.program, true);
            }
        } finally {   // not reached when ImGui itself fails: it ends the process
            Files.writeString(checks.source, checks.before);
            checks.putAssetsBack();
            Log.get("editor").info("Checks ended");
            DesktopLogging.shutdown();
        }
        if (!checks.steps.isEmpty()) {
            checks.problems.add(checks.steps.size() + " steps were not reached");
        }
        checks.problems.forEach(p -> System.out.println("PROBLEM " + p));
        System.out.println(checks.problems.isEmpty() ? "ALL CHECKS PASSED" : "CHECKS FAILED");
        System.exit(checks.problems.isEmpty() ? 0 : 1);
    }

    // ---- A crash (F3-103) ----

    /** In a process of its own: changes a map and a prefab, plays, and stops dead without any of the usual ends. */
    private static void crash(Path out) throws IOException {
        Path repo = Path.of(System.getProperty("ember.repo"));
        int[] frame = {0};
        ProjectList projects = new ProjectList(repo, out.resolve("projects.json"));
        EditorProgram program = new EditorProgram(repo, projects, new Workspace(out), "demo-physics") {
            @Override
            public void render() {
                super.render();
                if (busy() || host() == null) {
                    return;
                }
                switch (frame[0]++) {
                    case 5 -> activate("map.yard");
                    case 40 -> host().inside(() -> host().tools().openForCheck("map.yard"));
                    case 50 -> commands().find("game.play").run().run();   // writes the copies
                    case 80 -> Runtime.getRuntime().halt(7);
                    default -> { }
                }
            }
        };
        program.recoveryDir = p -> out.resolve("recovery").resolve(p.id());
        EditorMain.open(program, true);
        System.exit(1);
    }

    private void crashInAnotherProcess() {
        try {
            Path own = out.resolve("crash");
            Files.createDirectories(own);
            for (String file : List.of("layout.ini", "workspace.json", "open-files.json", "open-list.json",
                "keys.json", "devices.json", "marks.json")) {
                Files.deleteIfExists(own.resolve(file));
            }
            List<String> command = new ArrayList<>(List.of(
                    ProcessHandle.current().info().command().orElseThrow()));
            for (String property : List.of("ember.repo", "ember.devMode")) {
                if (System.getProperty(property) != null) {
                    command.add("-D" + property + "=" + System.getProperty(property));
                }
            }
            command.addAll(List.of("-cp", System.getProperty("java.class.path"), EditorChecks.class.getName(),
                    own.toString()));
            Process process = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(own.resolve("output.txt").toFile()).start();
            boolean ended = process.waitFor(50, TimeUnit.SECONDS);
            if (!ended) {
                process.destroyForcibly();
            }
            expect(ended && process.exitValue() == 7, "the crashing editor must halt by itself, see " + own);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** What the crash left is offered at the next start, and restored with its step. */
    private void afterCrash() {
        crashInAnotherProcess();
        frames = 0;
        start("demo-physics");
        program.recoveryDir = p -> out.resolve("crash/recovery").resolve(p.id());
        after(30, () -> {
            expect(program.found().size() == 1 && program.found().get(0).id().equals("map.yard"),
                    "the crash must have left the map: " + program.found());
            say("found after the crash: %s", program.found());
        });
        picture("found", 5);
        then(() -> program.answerFound(true));
        after(40, () -> {
            KeptFile file = program.openFile();
            expect(file != null && "map.yard".equals(file.id()) && file.unsaved() && file.steps() == 1
                    && program.host().tools().editing(), "the map must be open again, with its change");
            String undo = program.commands().find("edit.undo").label();
            expect(undo.equals("Undo Changes from before the crash"), "the menu must name the step: " + undo);
        });
        picture("restored", 5);
        then(() -> {
            program.commands().find("edit.undo").run().run();
            expect(program.unsaved().isEmpty(), "undo must lead back to the file: " + program.unsaved());
        });
        then(() -> program.close());
        after(5, () -> {
            try (Stream<Path> left = Files.list(out.resolve("crash/recovery/demo-physics"))) {
                expect(left.noneMatch(f -> f.toString().endsWith(".json")), "a normal end must leave no copies");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            Gdx.app.exit();
        });
    }

    /** Ends the run when no frame has come for a minute, with where it hangs and the source put back. */
    private void watch() {
        Thread main = Thread.currentThread();
        Thread thread = new Thread(() -> {
            while (System.nanoTime() - lastFrame < 60_000_000_000L) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
            System.out.println("PROBLEM no frame for a minute, at:");
            for (StackTraceElement at : main.getStackTrace()) {
                System.out.println("  " + at);
            }
            putBack();
            putAssetsBack();
            Runtime.getRuntime().halt(1);
        }, "checks-watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    /** What every menu asks of its commands as it opens: must work with no map or prefab open too. */
    private void menus(String project) {
        for (Command c : program.commands().all()) {
            try {
                c.label();
                expect(EditorProgram.MENUS.contains(c.menu()), c.id() + " is in no menu: " + c.menu());
                c.allowed().getAsBoolean();
                if (c.checked() != null) {
                    c.checked().getAsBoolean();
                }
            } catch (RuntimeException e) {
                expect(false, project + ": the menu entry " + c.id() + " fails with no file open: " + e);
            }
        }
    }

    // ---- The script ----

    private long shownAfter;   // when the first file of the project was there

    private void script() {
        picture("start-page", 20);
        if ("views".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-123
            open("demo-physics");
            steps.add(new Step(() -> frames >= 20 && "map.yard".equals(program.activeId())
                    && program.host().tools().editing(), this::openMapAndChange));
            after(20, () -> {
                allNames = program.host().tools().objects();
                stepsBefore = program.openFile().steps();
            });
            severalViews();
            secondMap();
            manyObjects();
            cameraPicture();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("phone".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-167
            phone();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("environment".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-124
            environments();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("detail".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-159
            open("demo-physics");
            simplerModels();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("materials".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-160
            open("demo-physics");
            surfaces();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("assets".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-106
            open("demo-physics");
            assetBrowser();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("code".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-168
            code();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("collide".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-169
            collide();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("look".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-171
            looks();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("exits".equals(System.getProperty("ember.checks.part"))
                || "workspace".equals(System.getProperty("ember.checks.part"))) {
            open("demo-physics");
            steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                    () -> openMapAndChange()));
            if ("exits".equals(System.getProperty("ember.checks.part"))) {
                exits();
            } else {
                workspace();
            }
            then(() -> Gdx.app.exit());
            return;
        }
        if ("export".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-173
            exports();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("greybox".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-170
            greybox();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("code-projects".equals(System.getProperty("ember.checks.part"))) {   // every component has its class
            codeOfProjects();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("probes".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-154
            probes();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("tiles".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-110
            tiles();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("terrain".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-114
            terrain();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("lands".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-184
            lands();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("dungeon".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-112
            dungeons();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("effects".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-122
            effects();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("graphs".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-119
            graphs();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("make-levels".equals(System.getProperty("ember.checks.part"))) {   // what only the editor can make of them
            makeLevels();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("make-rpg".equals(System.getProperty("ember.checks.part"))) {   // between demo-rpg3d's two scripts
            makeCrypt();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("rpg".equals(System.getProperty("ember.checks.part"))) {   // F3-137, criterion 4
            villageAndCrypt();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("racing".equals(System.getProperty("ember.checks.part"))) {   // F3-142, criterion 2
            tracks();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("strategy".equals(System.getProperty("ember.checks.part"))) {   // F3-151, criterion 2; F3-148, criterion 5
            strategyMaps();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("wilds".equals(System.getProperty("ember.checks.part"))) {   // F3-185: its land opens and plays
            wilds();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("sim".equals(System.getProperty("ember.checks.part"))) {   // F3-152, criterion 4
            colonyMap();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("make-fps".equals(System.getProperty("ember.checks.part"))) {   // after demo-fps's make_level.py
            depot("demo-fps", "fps", true);
            then(() -> Gdx.app.exit());
            return;
        }
        if ("make-fps-hd".equals(System.getProperty("ember.checks.part"))) {   // after demo-fps-hd's make_depot.py
            depot("demo-fps-hd", "fps-hd", true);
            then(() -> Gdx.app.exit());
            return;
        }
        if ("fps-hd".equals(System.getProperty("ember.checks.part"))) {   // F3-165, criterion 3
            depot("demo-fps-hd", "fps-hd", false);
            then(() -> Gdx.app.exit());
            return;
        }
        if ("make-tps".equals(System.getProperty("ember.checks.part"))) {   // after demo-tps's make_dock.py
            dock(true);
            then(() -> Gdx.app.exit());
            return;
        }
        if ("held".equals(System.getProperty("ember.checks.part"))) {   // F3-163: a weapon as its holder sees it
            heldWeapon();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("tps".equals(System.getProperty("ember.checks.part"))) {
            dock(false);
            then(() -> Gdx.app.exit());
            return;
        }
        if ("fps".equals(System.getProperty("ember.checks.part"))) {   // F3-131, criterion 3
            depot("demo-fps", "fps", false);
            then(() -> Gdx.app.exit());
            return;
        }
        if ("guide".equals(System.getProperty("ember.checks.part"))) {   // the example of guide chapter 07
            firstHouse();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("rooms".equals(System.getProperty("ember.checks.part"))) {   // rooms and places in their games
            roomsAndPlaces();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("budgets".equals(System.getProperty("ember.checks.part"))) {   // EQ-01 to EQ-04, as a table
            budgets();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("nav".equals(System.getProperty("ember.checks.part"))) {   // only what belongs to F3-117
            navigation();
            then(() -> Gdx.app.exit());
            return;
        }
        if ("guess".equals(System.getProperty("ember.checks.part"))) {   // a tile set from models of one's own
            guessed(System.getProperty("ember.checks.guess", ""));
            then(() -> Gdx.app.exit());
            return;
        }
        String only = System.getProperty("ember.checks.projects", "");
        for (ProjectFile p : List.copyOf(projects.projects())) {
            if (!only.isEmpty() && !List.of(only.split(",")).contains(p.id())) {
                continue;
            }
            open(p.id());
            then(() -> {
                say("%s: first frame after %d ms", p.name(), millis());
                expect(program.error() == null && program.host() != null, p.name() + ": " + program.error());
                menus(p.name());
            });
            then(() -> shownAfter = 0);
            for (int i = 0; i < 30; i++) {
                after(1, () -> shownAfter = shownAfter == 0 && program.activeId() != null ? millis() : shownAfter);
            }
            picture(p.id(), 60);
            if (p.id().equals("tumble-valley")) {
                then(() -> program.host().tools().editorForCheck().openFilterForCheck("lob"));
                picture("open-filter", 5);
                then(() -> program.host().tools().editorForCheck().openFilterForCheck(""));
                then(() -> {
                    List<String> toggled = program.workspace().openList(p.folder()).toggled();
                    expect(toggled.isEmpty(), "filtering must not open or close groups for good: " + toggled);
                });
            }
            then(() -> {   // the scene comes first, with the start map or the first one; then the game itself
                String first = p.startMap() != null ? p.startMap() : program.host().tools().firstMap();
                say("%s opens with %s after %d ms", p.name(), first, shownAfter);
                expect(program.host().tools().editing() && Objects.equals(first, program.activeId()),
                        p.name() + " must open in the scene with " + first + ", not " + program.activeId());
                expect(program.host().game().context().scenes().depth() == 2, "nothing of the game may start: "
                        + program.host().game().context().scenes().stack());
            });
            plays(p);
            if (!phone.isEmpty() && p.id().equals("ember-shooter")) {
                gameOnPhone();
            }
        }
        open("demo-physics");
        assetBrowser();
        open("demo-physics");
        simplerModels();
        open("demo-physics");
        after(20, () -> openMapAndChange());
        picture("map-open", 60);
        // The handles: the red arrow of the table begins in the middle of the view, since the map was framed on it.
        then(() -> pointer(handleX(30), handleY(), false));
        after(5, () -> pointer(handleX(30), handleY(), true));
        for (int i = 1; i <= 5; i++) {
            int step = i;
            after(3, () -> pointer(handleX(30 + step * 15), handleY(), true));
        }
        picture("handle-dragged", 5);
        after(3, () -> pointer(handleX(105), handleY(), false));
        after(5, () -> {
            program.beforePanels = null;
            int dragged = program.openFile().steps();
            expect(dragged == 2, "a drag of a handle must be one step, there are " + dragged);
        });
        sceneKeys();
        severalViews();
        secondMap();
        manyObjects();
        hierarchy();
        prefabs();
        playing();
        exits();
        onDevice();
        materials();
        environments();
        tiles();
        firstHouse();
        cameraPicture();
        // The map again, with one change, and its game's own Quit button in another project.
        open("demo-world");
        after(30, () -> program.commands().find("game.start").run().run());
        picture("quit", 60);
        then(() -> clickIn(program.play().view, 0, 57));
        after(20, () -> {
            expect(!program.play().isRunning() && program.play().error() == null && program.host() != null,
                    "a click on Quit must reach the game and end it");
            program.beforePanels = null;
        });
        open("demo-physics");
        after(20, () -> openMapAndChange());
        // Changed code, with the map and its steps kept.
        then(() -> {
            change("backgroundColor.set(0.20f, 0.24f, 0.30f, 1f)", "backgroundColor.set(0.7f, 0.2f, 0.5f, 1f)");
            begin();
            program.reload();
        });
        then(() -> {
            say("changed code taken over after %d ms, Gradle included", millis());
            expect(program.error() == null, "reload: " + program.error());
        });
        after(30, () -> {
            KeptFile file = program.openFile();
            expect(file != null && file.steps() == 1 && file.unsaved() && file.editing(),
                    "the map and its step must be kept: " + (file == null ? null : file.id() + " " + file.steps()));
            Color shown = program.host().game().context().config().backgroundColor;
            expect(shown.r > 0.6f, "the changed colour must show, was " + shown);
        });
        picture("changed-code", 5);
        then(() -> {
            putBack();
            change("config.devMode = devMode;", "config.devMode = devMode");   // does not compile
            program.reload();
        });
        then(() -> {
            say("a build that fails: %s", program.error());
            expect(program.error() != null && program.host() != null, "the old classes must go on");
        });
        picture("build-failed", 10);
        // Errors in the setup, in enter and in update.
        fails("setup", "config.devMode = devMode;",
                "if (devMode) { throw new IllegalStateException(\"broken setup\"); }");
        failsPlaying("enter", "config.devMode = devMode;", "config.devMode = devMode; "
                + scene("throw new IllegalStateException(\"broken enter\");", ""));
        failsPlaying("update", "config.devMode = devMode;", "config.devMode = devMode; " + scene("",
                "throw new IllegalStateException(\"broken update\");"));
        then(() -> {
            putBack();
            program.reload();
        });
        after(20, () -> {
            expect(program.error() == null, "after the repair: " + program.error());
            KeptFile file = program.openFile();
            expect(file != null && file.steps() == 1, "the map must have outlived the errors");
        });
        // Ten reloads.
        then(() -> heap = usedHeap());
        for (int i = 0; i < 10; i++) {
            then(() -> {
                begin();
                program.reload();
            });
            after(5, () -> expect(gone(program.lastClasses()), "the old classes must be let go"));
        }
        then(() -> {
            long now = usedHeap();
            say("ten reloads: heap %d MB before, %d MB after", heap >> 20, now >> 20);
            expect(now - heap < 10L << 20, "the heap grew by " + (now - heap >> 20) + " MB");
        });
        workspace();
        then(() -> Gdx.app.exit());
    }

    // ---- The workspace (F3-118) ----

    private String prefab;
    private String object;
    private String clipboard;
    private int objectsBefore;
    private String logDock;

    /** Two files in tabs, keys, search, a link, text sizes, a panel that fails, and a changed layout. */
    private void workspace() {
        then(() -> {
            expect(program.host().tools().editing(), "the editor must be open");
            object = program.host().tools().objects().get(1);
            prefab = program.host().tools().openable().stream().filter(id -> id.startsWith("prefab.")).findFirst()
                    .orElse(null);
            say("a second file: %s", prefab);
            program.activate(prefab);
        });
        after(10, () -> {
            expect(program.tabs().ids().equals(List.of("map.yard", prefab)), "two tabs: " + program.tabs().ids());
            expect(prefab.equals(program.activeId()), "the prefab must show, not " + program.activeId());
            expect(program.unsaved().equals(List.of("map.yard")), "the map is unsaved: " + program.unsaved());
        });
        picture("tabs", 5);
        after(2, () -> key(GLFW.GLFW_KEY_TAB, GLFW.GLFW_MOD_CONTROL));
        after(20, () -> {
            KeptFile file = program.openFile();
            expect("map.yard".equals(file.id()) && file.steps() == 1, "Ctrl + Tab must show the map with its step: "
                    + file.id() + " " + file.steps());
            pointer(program.view().x + 165f, program.view().y - 56f, false);   // the second tab
        });
        after(5, () -> pointer(program.view().x + 165f, program.view().y - 56f, true));
        after(3, () -> pointer(program.view().x + 165f, program.view().y - 56f, false));
        after(20, () -> {
            expect(prefab.equals(program.activeId()), "a click on its tab must show the prefab");
            key(GLFW.GLFW_KEY_W, GLFW.GLFW_MOD_CONTROL);
        });
        after(20, () -> {
            expect(program.tabs().ids().equals(List.of("map.yard")) && "map.yard".equals(program.activeId())
                    && program.openFile().steps() == 1, "Ctrl + W must close the prefab and show the map: "
                    + program.tabs().ids() + " " + program.activeId());
            program.activate(prefab);
        });
        after(10, () -> key(GLFW.GLFW_KEY_TAB, GLFW.GLFW_MOD_CONTROL));
        after(20, () -> {
            pointer(handleX(200), handleY(), false);
            key(GLFW.GLFW_KEY_F3, 0);
        });
        after(5, () -> {
            expect(ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId), "F3 must open the search");
            key(GLFW.GLFW_KEY_ESCAPE, 0);
        });
        after(5, () -> expect(!ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId), "Escape must close the search"));
        after(5, () -> key(GLFW.GLFW_KEY_N, 0));
        after(5, () -> {
            expect(!isOn("view.panel"), "N over the scene must hide the object's panel");
            key(GLFW.GLFW_KEY_F3, 0);
        });
        after(10, () -> {
            key(GLFW.GLFW_KEY_N, 0);
            type("gri");
        });
        picture("search", 10);
        then(() -> {
            expect(program.search().text().equals("gri"), "N in a text field is a letter: " + program.search().text());
            expect(!isOn("view.panel"), "and nothing else");
            key(GLFW.GLFW_KEY_ENTER, 0);
        });
        after(10, () -> {
            expect(!isOn("scene.grid"), "Enter in the search must run Grid");
            Log.get("editor").warn("map.yard, object \"" + object + "\": a line to click");
            program.follow(new LogLinks.Link(0, 0, "map.yard", object, null, 0));
        });
        after(10, () -> expect(program.log().filtered(LogLevel.WARN, "has no object").isEmpty(),
                "the link must find " + object));
        picture("log-link", 5);
        then(() -> pointer(handleX(-5000), handleY(), false));   // over a panel, not the scene
        after(5, () -> key(GLFW.GLFW_KEY_N, 0));
        after(5, () -> {
            expect(!isOn("view.panel"), "N beside the scene must do nothing");
            for (String id : List.of("view.panel", "scene.grid")) {
                program.commands().find(id).run().run();
            }
            program.beforePanels = null;
            program.inBuildPanel = () -> {
                ImGui.beginChild("left open");
                throw new IllegalStateException("broken panel");
            };
            ImGui.setWindowFocus("Build");   // its tab must be in front to be drawn
        });
        after(10, () -> {
            expect(program.host() != null && program.log().filtered(LogLevel.ERROR, "panel Build failed").size() > 0,
                    "a panel that fails must not end the game");
            program.inBuildPanel = null;
        });
        for (int percent : new int[] {150, 200}) {
            then(() -> program.workspace().scale(percent));
            picture("text-" + percent, 10);
        }
        then(() -> {
            program.workspace().scale(120);
            logDock = dock("Open");
            expect(!logDock.equals(dock("Log")), "the log must stand below at first");
            imgui.internal.ImGui.dockBuilderDockWindow("Log", Integer.decode(logDock));
        });
        after(10, () -> {
            expect(logDock.equals(dock("Log")), "the log must have moved: " + dock("Log"));
            program.commands().find("panel.keys").run().run();
        });
        picture("keys", 10);
    }

    /** The same layout, text size and files after a new start. */
    private void secondStart() {
        frames = 0;
        start("demo-physics");
        after(60, () -> {
            say("after a new start: files %s, in front %s, text %d%%", program.tabs().ids(), program.activeId(),
                    program.workspace().scale);
            expect(program.tabs().ids().equals(List.of("map.yard", prefab)) && "map.yard".equals(program.activeId())
                    && program.host().tools().editing(), "the files must be open again");
            expect(program.workspace().scale == 120, "the text size must stay");
            expect(logDock.equals(dock("Log")), "the log must stand where it was put");
        });
        picture("second-start", 5);
        then(() -> program.commands().find("window.resetLayout").run().run());
        after(10, () -> expect(!dock("Open").equals(dock("Log")), "Reset layout must put the log below again"));
        picture("layout-reset", 5);
        then(() -> program.close());
        after(5, () -> Gdx.app.exit());
    }

    private boolean isOn(String command) {
        return program.commands().find(command).checked().getAsBoolean();
    }

    /** Where a panel is docked, as ImGui writes it down. */
    private static String dock(String panel) {
        String ini = ImGui.saveIniSettingsToMemory();
        int at = ini.indexOf("[Window][" + panel + "]");
        int dock = at < 0 ? -1 : ini.indexOf("DockId=", at);
        return dock < 0 ? "none" : ini.substring(dock + 7, ini.indexOf(',', dock));
    }

    /** Presses a key as the window's own events do, and lets go of it. */
    private void key(int key, int modifiers) {
        long window = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(window, null);
        GLFW.glfwSetKeyCallback(window, callback);
        hold(callback, modifiers, GLFW.GLFW_PRESS);
        callback.invoke(window, key, 0, GLFW.GLFW_PRESS, modifiers);
        List<Step> rest = new ArrayList<>(steps);
        steps.clear();
        after(2, () -> {
            callback.invoke(window, key, 0, GLFW.GLFW_RELEASE, modifiers);
            hold(callback, modifiers, GLFW.GLFW_RELEASE);
        });
        steps.addAll(rest);
    }

    private static void hold(GLFWKeyCallback callback, int modifiers, int action) {
        long window = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
        int[][] keys = {{GLFW.GLFW_MOD_CONTROL, GLFW.GLFW_KEY_LEFT_CONTROL}, {GLFW.GLFW_MOD_SHIFT,
            GLFW.GLFW_KEY_LEFT_SHIFT}, {GLFW.GLFW_MOD_ALT, GLFW.GLFW_KEY_LEFT_ALT}};
        for (int[] each : keys) {
            if ((modifiers & each[0]) != 0) {
                callback.invoke(window, each[1], 0, action, action == GLFW.GLFW_PRESS ? modifiers : 0);
            }
        }
    }

    // ---- Blender's keys in the scene (F3-107) ----

    private Editor.SceneState was;

    private Editor.SceneState scene() {
        return program.host().tools().sceneForCheck();
    }

    /** Presses keys one after the other, and looks at what has come of them. */
    private void keys(String what, Predicate<Editor.SceneState> right, int... keys) {
        after(3, () -> was = scene());
        for (int key : keys) {
            after(4, () -> key(key & 0xFFFF, key >> 16));
        }
        after(5, () -> expect(right.test(scene()), what + ": " + shown(was) + " became " + shown(scene())));
    }

    private static String shown(Editor.SceneState s) {
        return s.selected() + " at " + Arrays.toString(s.position()) + " turned " + Arrays.toString(s.rotation())
                + " size " + Arrays.toString(s.scale()) + " below " + s.parent() + " " + s.mode() + " hidden "
                + s.hidden() + (s.flat() ? " flat " : " ") + s.yaw() + " " + s.pitch() + " " + s.distance();
    }

    private int stepsBefore;
    private List<String> allNames;

    private void sceneKeys() {
        int ctrl = GLFW.GLFW_MOD_CONTROL << 16;
        int shift = GLFW.GLFW_MOD_SHIFT << 16;
        int alt = GLFW.GLFW_MOD_ALT << 16;
        int undo = ctrl | GLFW.GLFW_KEY_Z;
        then(() -> {
            allNames = program.host().tools().objects();
            stepsBefore = program.openFile().steps();
            pointer(handleX(150), handleY() + 60f, false);
        });
        keys("Numpad 1 looks from the front", s -> s.flat() && s.yaw() == 0f && s.pitch() == 0f, GLFW.GLFW_KEY_KP_1);
        picture("view-front", 5);
        keys("Ctrl + Numpad 1 from behind", s -> s.flat() && s.yaw() == 180f, ctrl | GLFW.GLFW_KEY_KP_1);
        keys("Numpad 3 from the right", s -> s.flat() && s.yaw() == -90f, GLFW.GLFW_KEY_KP_3);
        keys("Ctrl + Numpad 3 from the left", s -> s.yaw() == 90f, ctrl | GLFW.GLFW_KEY_KP_3);
        keys("Ctrl + Numpad 7 from below", s -> s.pitch() == 90f, ctrl | GLFW.GLFW_KEY_KP_7);
        keys("Numpad 7 from above", s -> s.flat() && s.pitch() == -90f, GLFW.GLFW_KEY_KP_7);
        picture("view-top", 5);
        keys("Numpad 5 brings the perspective", s -> !s.flat(), GLFW.GLFW_KEY_KP_5);
        keys("Numpad 0 is the game's camera", s -> s.pitch() != was.pitch(), GLFW.GLFW_KEY_KP_0);
        keys("Home shows everything", s -> s.focus().dst(was.focus()) > 0.1f, GLFW.GLFW_KEY_HOME);
        keys("Numpad . shows the selection", s -> s.distance() < was.distance(), GLFW.GLFW_KEY_KP_DECIMAL);
        keys("G Y 1.5 Enter raises by exactly 1.5", s -> s.mode().equals("NONE")
                && Math.abs(s.position()[1] - was.position()[1] - 1.5f) < 1e-6f && s.position()[0] == was.position()[0]
                && s.position()[2] == was.position()[2], GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_Y, GLFW.GLFW_KEY_1,
                GLFW.GLFW_KEY_PERIOD, GLFW.GLFW_KEY_5, GLFW.GLFW_KEY_ENTER);
        after(2, () -> expect(program.openFile().steps() == stepsBefore + 1, "a move with keys must be one step"));
        keys("Ctrl + Z takes it back", s -> s.position()[1] == was.position()[1] - 1.5f, undo);
        keys("G waits for the mouse", s -> s.mode().equals("TRANSFORM"), GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_X);
        after(3, () -> pointer(handleX(260), handleY() + 60f, false));
        after(5, () -> expect(scene().position()[0] != was.position()[0], "the mouse must move the object"));
        picture("moving", 5);
        keys("Esc drops it", s -> s.mode().equals("NONE"), GLFW.GLFW_KEY_ESCAPE);
        after(3, () -> expect(program.openFile().steps() == stepsBefore, "a dropped move must leave no step"));
        after(3, () -> pointer(handleX(150), handleY() + 60f, false));
        keys("G twice X, Shift + Z and a click takes", s -> s.mode().equals("TRANSFORM"), GLFW.GLFW_KEY_G,
                GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_X, shift | GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_2);
        after(3, () -> pointer(handleX(150), handleY() + 60f, true));
        after(3, () -> pointer(handleX(150), handleY() + 60f, false));
        after(5, () -> {
            expect(scene().mode().equals("NONE") && scene().selected().equals(was.selected()),
                    "a click takes the move and selects nothing else: " + shown(scene()));
            expect(program.openFile().steps() == stepsBefore + 1, "and it is one step");
        });
        keys("Alt + G takes the position back", s -> s.position()[0] == 0f && s.position()[1] == 0f,
                alt | GLFW.GLFW_KEY_G);
        keys("undone twice", s -> true, undo, undo);
        keys("R Y 90 turns", s -> Math.abs(Math.abs(s.rotation()[0] - was.rotation()[0]) % 180f - 90f) < 0.01f,
                GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_Y, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_KP_ENTER);
        keys("Alt + R takes the rotation back", s -> s.rotation()[0] == 0f, alt | GLFW.GLFW_KEY_R);
        keys("S 2 scales", s -> Math.abs(s.scale()[1] - 2f * was.scale()[1]) < 1e-4f, GLFW.GLFW_KEY_S,
                GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_ENTER);
        keys("Alt + S takes the scale back", s -> s.scale()[0] == 1f && s.scale()[1] == 1f, alt | GLFW.GLFW_KEY_S);
        keys("undone", s -> true, undo, undo, undo, undo);
        // A corner of the table is over the foot of the ramp, which it comes to stand on.
        keys("G Y 3 Enter, then End lets it fall", s -> s.position()[1] > 0.1f && s.position()[1] < 0.8f,
                GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_Y, GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_END);
        keys("undone", s -> true, undo, undo);
        keys("Shift + D copies and moves", s -> s.mode().equals("TRANSFORM")
                && !s.selected().equals(was.selected()), shift | GLFW.GLFW_KEY_D);
        keys("Esc leaves the copy", s -> s.mode().equals("NONE"), GLFW.GLFW_KEY_ESCAPE);
        after(2, () -> {
            expect(program.host().tools().objects().size() == allNames.size() + 1, "one copy");
            expect(program.openFile().steps() == stepsBefore + 1, "in one step");
        });
        keys("X deletes", s -> s.selected().isEmpty(), GLFW.GLFW_KEY_X);
        keys("undone", s -> true, undo, undo);
        after(3, () -> expect(program.host().tools().objects().equals(allNames), "everything must be as it was"));
        keys("A selects all", s -> s.selected().size() == allNames.size(), GLFW.GLFW_KEY_A);
        keys("Alt + A selects nothing", s -> s.selected().isEmpty(), alt | GLFW.GLFW_KEY_A);
        keys("B starts a box", s -> s.mode().equals("BOX"), GLFW.GLFW_KEY_B);
        after(3, () -> pointer(program.view().x + 5f, program.view().y + 60f, false));
        after(3, () -> pointer(program.view().x + 5f, program.view().y + 60f, true));
        after(3, () -> pointer(program.view().x + program.view().width - 5f,
                program.view().y + program.view().height - 5f, true));
        picture("box-select", 5);
        after(3, () -> pointer(program.view().x + program.view().width - 5f,
                program.view().y + program.view().height - 5f, false));
        after(5, () -> {
            expect(scene().mode().equals("NONE") && !scene().selected().isEmpty(), "the box takes what it touches: "
                    + shown(scene()));
            pointer(handleX(150), handleY() + 60f, false);
            program.host().inside(() -> program.host().tools().selectObject(object()));
        });
        keys("H hides", s -> s.hidden() == 1 && s.selected().isEmpty(), GLFW.GLFW_KEY_H);
        keys("Alt + H shows", s -> s.hidden() == 0, alt | GLFW.GLFW_KEY_H);
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject(object())));
        keys("Shift + H hides the others", s -> s.hidden() == allNames.size() - 1, shift | GLFW.GLFW_KEY_H);
        picture("others-hidden", 5);
        keys("Alt + H shows them", s -> s.hidden() == 0, alt | GLFW.GLFW_KEY_H);
        keys("A and Ctrl + P make a parent", s -> s.selected().size() == allNames.size(), GLFW.GLFW_KEY_A,
                ctrl | GLFW.GLFW_KEY_P);
        after(3, () -> expect(program.openFile().steps() == stepsBefore + 1, "Ctrl + P must be a step"));
        keys("Alt + P clears it", s -> s.parent().isEmpty(), alt | GLFW.GLFW_KEY_P);
        after(3, () -> expect(program.openFile().steps() == stepsBefore + 2, "Alt + P must be a step"));
        keys("undone", s -> true, undo, undo);
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject(object())));
        for (int[] each : new int[][] {{GLFW.GLFW_KEY_N, 0}, {GLFW.GLFW_KEY_T, 1}, {GLFW.GLFW_KEY_PERIOD, 2}}) {
            String id = List.of("view.panel", "view.toolbar", "transform.each").get(each[1]);
            boolean[] on = new boolean[1];
            after(3, () -> on[0] = isOn(id));
            keys(id, s -> isOn(id) != on[0], each[0]);
            keys(id + " again", s -> isOn(id) == on[0], each[0]);
        }
        keys("Shift + ` flies", s -> s.mode().equals("FLY"), shift | GLFW.GLFW_KEY_GRAVE_ACCENT);
        keys("Esc goes back", s -> s.mode().equals("NONE"), GLFW.GLFW_KEY_ESCAPE);
        after(3, () -> key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_SHIFT));
        after(8, () -> expect(ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId), "Shift + A must open a list"));
        picture("add", 5);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> {
            expect(!ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId), "Esc must close the list");
            expect(program.openFile().steps() == stepsBefore, "the keys must leave the map as it was: "
                    + program.openFile().steps() + " steps, " + stepsBefore + " before");
            program.commands().find("scene.figure").run().run();
            program.commands().find("scene.lights").run().run();
            program.commands().find("scene.ruler").run().run();
        });
        after(3, () -> pointer(handleX(100), handleY() + 50f, true));
        after(3, () -> pointer(handleX(100), handleY() + 50f, false));
        after(3, () -> pointer(handleX(-150), handleY() + 80f, false));
        picture("ruler", 5);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> {
            program.commands().find("scene.figure").run().run();
            program.commands().find("scene.lights").run().run();
        });
    }

    // ---- Several views (F3-123) ----

    private void command(String id) {
        program.commands().find(id).run().run();
    }

    private void views(int wait, String wanted) {
        after(wait, () -> {
            String now = program.host().tools().editorForCheck().viewsForCheck();
            expect(now.equals(wanted), "the views must be " + wanted + ", not " + now);
        });
    }

    private void severalViews() {
        int all = (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT) << 16 | GLFW.GLFW_KEY_Q;
        then(() -> pointer(handleX(-200), handleY() - 150f, false));
        after(3, () -> key(all & 0xFFFF, all >> 16));
        views(6, "0 of [Perspective Lit, Top Lit, Front Lit, Right Lit]");
        after(3, () -> pointer(handleX(200), handleY() - 60f, false));
        after(3, () -> key(GLFW.GLFW_KEY_Z, 0));
        views(5, "1 of [Perspective Lit, Top Unlit, Front Lit, Right Lit]");
        after(3, () -> pointer(handleX(-200), handleY() + 150f, false));
        after(3, () -> key(GLFW.GLFW_KEY_Z, 0));
        after(4, () -> key(GLFW.GLFW_KEY_Z, 0));
        views(5, "2 of [Perspective Lit, Top Unlit, Front Wire, Right Lit]");
        picture("views-four", 10);
        // A click selects in the part it is in: the selection is in the middle there after Numpad . .
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        after(5, () -> {
            was = scene();
            key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_ALT);
        });
        after(6, () -> expect(scene().selected().isEmpty(), "nothing may be selected: " + scene().selected()));
        then(() -> pointer(handleX(0) - program.view().width / 4f, handleY() + program.view().height / 4f, false));
        after(4, () -> pointer(handleX(0) - program.view().width / 4f, handleY() + program.view().height / 4f, true));
        after(3, () -> pointer(handleX(0) - program.view().width / 4f, handleY() + program.view().height / 4f, false));
        after(5, () -> expect(!scene().selected().isEmpty(), "a click in the lower left part must select "
                + was.selected() + "; " + program.host().tools().editorForCheck().viewsForCheck()));
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject(object())));
        picture("views-framed", 10);
        then(() -> command("view.parts2"));
        views(4, "0 of [Front Wire, Top Unlit]");
        picture("views-two", 5);
        then(() -> pointer(handleX(200), handleY(), false));
        views(5, "1 of [Front Wire, Top Unlit]");
        after(3, () -> command("view.lookLit"));
        after(3, () -> command("view.parts1"));
        views(4, "0 of [Top Lit]");
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject(object())));
        after(3, () -> { });
    }

    private int objectsThen;
    private int secondThen;

    private static void write(Path file, byte[] bytes) {
        try {
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private void secondShows(String view) {
        String is = program.second().host().tools().editorForCheck().viewsForCheck();
        expect(is.contains(view), "the second map must show " + view + ", not " + is);
    }

    /** Another map beside the edited one: looked at, copied from, and closed without a trace. */
    private void secondMap() {
        then(() -> {
            objectsThen = program.host().tools().objects().size();
            heap = usedHeap();
            command("view.secondMap");
        });
        after(40, () -> {
            expect("map.works".equals(program.second().map()) && program.second().host() != null
                    && "map.works".equals(program.second().host().tools().openId()), "the other map must be open: "
                    + program.second().map());
            program.second().host().inside(() -> program.second().host().tools().selectObject("from-yard"));
        });
        after(3, () -> ImGui.setWindowFocus(program.second().view.window));
        after(5, () -> key(GLFW.GLFW_KEY_KP_7, 0));
        after(5, () -> secondShows("Top Lit"));
        after(1, () -> key(GLFW.GLFW_KEY_Z, 0));
        after(5, () -> secondShows("Top Unlit"));
        after(1, () -> key(GLFW.GLFW_KEY_KP_5, 0));
        after(5, () -> secondShows("Perspective Unlit"));
        for (int i = 0; i < 2; i++) {
            after(1, () -> key(GLFW.GLFW_KEY_Z, 0));
            after(3, () -> { });
        }
        after(1, () -> key(GLFW.GLFW_KEY_HOME, 0));
        picture("second-map", 20);
        // It follows its file, which gets the other map's objects for a while.
        Path file = assets().resolve("maps/works.map.json");
        byte[] works = readBytes(file);
        then(() -> {
            secondThen = program.second().host().tools().objects().size();
            write(file, readBytes(assets().resolve("maps/yard.map.json")));
        });
        after(90, () -> {
            int now = program.second().host().tools().objects().size();
            expect(now != secondThen, "it must follow the file: " + now);
            write(file, works);
        });
        after(90, () -> {
            expect(program.second().host().tools().objects().size() == secondThen, "and back again");
            program.second().host().inside(() -> program.second().host().tools().selectObject("from-yard"));
        });
        after(3, () -> {
            program.second().host().inside(() -> program.second().host().tools().copySelected());
            ImGui.setWindowFocus(program.view().window);
        });
        after(5, () -> command("edit.paste"));
        after(5, () -> {
            expect(program.host().tools().objects().size() == objectsThen + 1 && "map.yard".equals(program.activeId()),
                    "the copied object must be in the edited map");
            command("edit.undo");
        });
        after(5, () -> {
            expect(program.host().tools().objects().size() == objectsThen, "undo takes it away");
            command("view.secondMap");
        });
        after(20, () -> {
            expect(program.second().host() == null, "it must be closed");
            program.host().inside(() -> program.host().tools().selectObject(object()));
        });
        after(20, () -> say("a second map, opened and closed: heap %+d KB", usedHeap() - heap >> 10));
    }

    /** Selecting what says where a camera stands shows its picture. */
    private void cameraPicture() {
        open("demo-platformer3d");
        then(() -> program.host().inside(() -> program.host().tools().open("map.valley")));
        after(30, () -> program.host().inside(() -> program.host().tools().selectObject("view-tower")));
        picture("camera-picture", 20);
        after(3, () -> expect(program.host().tools().editorForCheck().viewsForCheck().endsWith("with a camera"),
                "a selected camera zone must show its picture"));
    }

    // ---- Several objects, and many (F3-107) ----

    private long framesFrom;

    private void manyObjects() {
        after(3, () -> {
            expect(program.openFile().steps() == stepsBefore, "nothing may be left of the keys");
            key(GLFW.GLFW_KEY_A, 0);
        });
        picture("several-objects", 5);
        after(3, () -> program.host().inside(
                () -> program.host().tools().editorForCheck().fillForCheck("prefab.crate", 5000)));
        after(5, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(30, () -> framesFrom = System.nanoTime());
        after(100, () -> {
            double ms = (System.nanoTime() - framesFrom) / 1e8;
            say("5000 objects: %.1f ms a frame", ms);
            expect(ms < 16.7, "5000 objects must run at 60 fps");
        });
        picture("many-objects", 5);
        after(3, () -> command("view.parts4"));
        after(40, () -> framesFrom = System.nanoTime());
        after(100, () -> {
            double ms = (System.nanoTime() - framesFrom) / 1e8;
            say("5000 objects in four views: %.1f ms a frame", ms);
            expect(ms < 16.7, "four views of 5000 objects must run at 60 fps");
        });
        picture("many-objects-views", 5);
        after(3, () -> command("view.parts1"));
        after(3, () -> program.host().inside(() -> {
            Editor editor = program.host().tools().editorForCheck();
            editor.timesForCheck();   // the first makes what is kept
            double[] times = editor.timesForCheck();
            say("5000 objects: a click takes %.1f ms, a box %.1f ms and %d objects", times[0], times[1],
                    editor.stateForCheck().selected().size());
            expect(times[0] < 50 && times[1] < 100, "choosing among 5000 objects must be quick");
        }));
        after(5, () -> framesFrom = System.nanoTime());
        after(20, () -> say("all of them selected: %.1f ms a frame", (System.nanoTime() - framesFrom) / 2e7));
        after(3, () -> program.host().inside(() -> {
            int before = program.openFile().steps();
            long start = System.nanoTime();
            program.host().tools().editorForCheck().setForCheck("RigidBody", "mass", 30f);
            say("a value set on %d objects in %.0f ms", scene().selected().size(), (System.nanoTime() - start) / 1e6);
            expect(program.openFile().steps() == before + 1, "that must be one step");
        }));
        picture("many-changed", 5);
        after(3, () -> key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL));
        after(10, () -> key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL));
        after(10, () -> {
            expect(program.host().tools().objects().equals(allNames) && program.openFile().steps() == stepsBefore,
                    "both must be undone");
            program.host().inside(() -> program.host().tools().selectObject(object()));
        });
        after(5, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        after(5, () -> { });
    }

    private float materialWas;

    /** A material is changed, shows at once in the game's materials, and is given back when its tab closes. */
    private void materials() {
        String id = "material.glow";
        open("demo-shaders");
        after(20, () -> {
            materialWas = game(id);
        });
        after(10, () -> program.activate(id));
        picture("material", 40);
        after(3, () -> program.host().inside(
                () -> program.host().tools().editorForCheck().setForCheck(null, "emissionStrength", 0.25f)));
        picture("material-changed", 10);
        after(3, () -> {
            expect(id.equals(program.activeId()) && program.openFile().steps() == 1,
                    "the material is open and changed");
            expect(game(id) == 0.25f, "the game must show it at once: " + game(id));
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        after(10, () -> {
            expect(game(id) == materialWas, "undone: " + game(id));
            expect(!program.openFile().unsaved(), "nothing is left to save");
        });
        Path assets = repo.resolve("demos/demo-shaders/core/assets");
        Path made = assets.resolve("materials/check-made.material.json");
        after(3, () -> {
            before105 = read(assets.resolve("manifest.json"));
            program.host().inside(() -> program.host().tools().editorForCheck().createMaterial("check-made"));
        });
        after(200, () -> {
            boolean opened = "material.check-made".equals(program.activeId()) && Files.exists(made);
            try {
                Files.writeString(assets.resolve("manifest.json"), before105);
                Files.deleteIfExists(made);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            expect(opened, "a new material must open once the game has loaded it, not " + program.activeId());
        });
    }

    // ---- Environments, lights and areas (F3-124) ----

    private float[] dot;
    private byte[] fileBefore;

    private EnvironmentValues light() {
        return program.host().game().context().renderer().environment().values();
    }

    private void inEditor(Consumer<Editor> action) {
        program.host().inside(() -> action.accept(program.host().tools().editorForCheck()));
    }

    /** The pointer goes to a place in the window, is pressed there, moves on and is let go. */
    private void drag(Supplier<float[]> from, float right, float down) {
        after(3, () -> {
            dot = from.get();
            pointer(dot[0], dot[1], false);
        });
        after(4, () -> pointer(dot[0], dot[1], true));
        for (int i = 1; i <= 5; i++) {
            float part = i / 5f;
            after(2, () -> pointer(dot[0] + right * part, dot[1] + down * part, true));
        }
        after(3, () -> pointer(dot[0] + right, dot[1] + down, false));
        after(4, () -> { });
    }

    private Color centre;

    /** A bit of the chrome ball, beside the arrows in its middle. */
    private void centre() {
        float[] at = new float[2];
        inEditor(e -> System.arraycopy(e.onScreenForCheck(), 0, at, 0, 2));
        Pixmap shot = Pixmap.createFromFrameBuffer(Math.round(at[0]) - 26,
                Gdx.graphics.getHeight() - Math.round(at[1]) - 14, 16, 16);
        centre = new Color(0f, 0f, 0f, 1f);
        for (int i = 0; i < 256; i++) {
            Color c = new Color(shot.getPixel(i % 16, i / 16));
            centre.r += c.r / 256f;
            centre.g += c.g / 256f;
            centre.b += c.b / 256f;
        }
        shot.dispose();
    }

    /** F3-167: what a phone draws, and each part of it by itself. */
    private void phone() {
        then(() -> change("config.devMode = devMode;", "config.devMode = devMode; config.features.addAll("
                + "java.util.EnumSet.complementOf(java.util.EnumSet.of(dev.ember3d.render.RenderFeature.COLOR_TABLE)));"));
        open("demo-physics");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.yard")));
        after(30, () -> {
            Renderer r = program.host().game().context().renderer();
            r.litFog().enabled = true;
            r.litFog().thickness = 0.06f;
            expect(r.has(RenderFeature.LIT_FOG) && !r.has(RenderFeature.COLOR_TABLE), "the game asks for all but one");
            expect(!program.commands().find("phone.color_table").allowed().getAsBoolean()
                    && program.commands().find("phone.lit_fog").allowed().getAsBoolean(), "only what the game asks for can be chosen");
        });
        picture("phone-all", 20);
        after(3, () -> command("phone.level"));
        after(5, () -> expect(program.host().game().context().renderer().graphicsLevel() == GraphicsLevel.MEDIUM,
                "phones start at Medium"));
        after(3, () -> command("phone.lit_fog"));
        after(3, () -> command("phone.sky_light"));
        after(10, () -> {
            Renderer r = program.host().game().context().renderer();
            expect(!r.has(RenderFeature.LIT_FOG) && !r.has(RenderFeature.SKY_LIGHT)
                    && r.has(RenderFeature.MANY_LIGHTS), "two parts must be off, and no other");
        });
        picture("phone-two-off", 20);
        after(3, () -> command("phone.lit_fog"));
        after(3, () -> command("phone.sky_light"));
        after(3, () -> command("phone.level"));
        after(5, () -> {
            Renderer r = program.host().game().context().renderer();
            expect(r.has(RenderFeature.LIT_FOG) && r.has(RenderFeature.SKY_LIGHT)
                    && r.graphicsLevel() == GraphicsLevel.HIGH, "and on again");
        });
        for (boolean down : new boolean[] {false, true, false}) {   // the menu
            after(3, () -> pointer(588f, 12f, down));
        }
        picture("phone-menu", 20);
    }

    /** F3-154, criterion 4: the yard's cave gets a probe, on the tier that has them. */
    private void probes() {
        then(() -> change("config.devMode = devMode;", "config.devMode = devMode; "
                + "config.qualityTier = dev.ember3d.render.QualityTier.SEMIREALISTIC;"));
        open("demo-physics");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.yard")));
        after(30, () -> {
            expect(program.host().game().context().renderer().qualityTier() == QualityTier.SEMIREALISTIC,
                    "the game must run on SEMIREALISTIC");
            int lamps = program.host().game().context().renderer().mostLampsLastFrame();
            say("%d lamps at most on one part of the picture", lamps);
            expect(lamps >= 1 && lamps <= 2, "the yard has two lamps, and the Map panel counts them: " + lamps);
            stepsBefore = program.openFile().steps();
            inEditor(e -> e.placeForCheck("(fog volume)"));   // F3-166
        });
        clickAt(560f, 330f);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> expect(program.openFile().steps() == stepsBefore + 1
                && scene().selected().equals(List.of("fog-volume-1")), "a click must place a fog volume: "
                + scene().selected()));
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        drag(() -> dotAt(0), 60f, 20f);
        picture("fog-volume", 20);
        after(5, () -> {
            float now = dotAt(0)[2];
            say("a side of the fog volume was dragged from %.2f to %.2f m", dot[2], now);
            expect(Math.abs(now - dot[2]) > 0.2f && program.openFile().steps() == stepsBefore + 2,
                    "a drag of a dot must change its size in one step: " + program.openFile().steps());
            program.commands().find("edit.undo").run().run();
        });
        after(8, () -> program.commands().find("edit.undo").run().run());
        after(8, () -> {
            stepsBefore = program.openFile().steps();
            inEditor(e -> e.placeForCheck("(reflection probe)"));
        });
        clickAt(560f, 330f);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> {
            expect(program.openFile().steps() == stepsBefore + 1
                    && scene().selected().equals(List.of("reflection-probe-1")),
                    "a click must place a probe: " + scene().selected());
            inEditor(e -> e.moveForCheck(-14f, 1.2f, 13f));
        });
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject("cave-roof")));
        after(3, () -> key(GLFW.GLFW_KEY_H, 0));   // hidden, to see into the cave
        after(5, () -> program.host().inside(() -> program.host().tools().selectObject("reflection-probe-1")));
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        for (int i = 0; i < 5; i++) {   // nearer
            after(3, () -> {
                long window = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
                var wheel = GLFW.glfwSetScrollCallback(window, null);
                GLFW.glfwSetScrollCallback(window, wheel);
                pointer(783f, 400f, false);
                wheel.invoke(window, 0, 1);
            });
        }
        drag(() -> dotAt(0), 40f, 10f);
        after(5, () -> {
            float now = dotAt(0)[2];
            say("half of the box was dragged from %.2f to %.2f m", dot[2], now);
            expect(dot[2] == 3f && Math.abs(now - 3f) > 0.05f, "a drag of a dot must change the size: " + now);
        });
        picture("probe", 20);
        after(3, () -> {
            centre();
            dot = new float[] {centre.r, centre.g, centre.b};
            inEditor(e -> e.chromeForCheck(false));
        });
        after(5, () -> {
            float[] ball = dot;
            centre();
            float off = Math.abs(ball[0] - centre.r) + Math.abs(ball[1] - centre.g) + Math.abs(ball[2] - centre.b);
            say("the ball's colour is %.3f off from what is behind it", off);
            expect(off > 0.1f, "the ball must be where it is looked at");
            inEditor(e -> e.chromeForCheck(true));
            inEditor(Editor::takeProbe);
        });
        steps.add(new Step(() -> frames >= 400 || frames >= 5 && named(), () -> {
            expect(named(), "the probe must name its picture");
            Path file = assets().resolve("probes/yard-reflection-probe-1.probe.hdr");
            expect(Files.exists(file), "the picture must be a file: " + file);
            fileBefore = readBytes(file);
            say("the picture has %d kB", fileBefore.length / 1024);
        }));
        picture("probe-taken", 30);
        after(3, () -> {
            float[] taken = dot;
            centre();
            say("the ball: %.3f %.3f %.3f before, %.3f %.3f %.3f from the file", taken[0], taken[1], taken[2], centre.r,
                    centre.g, centre.b);
            expect(Math.abs(taken[0] - centre.r) + Math.abs(taken[1] - centre.g) + Math.abs(taken[2] - centre.b)
                    < 0.02f, "the picture must look the same from the file");
            inEditor(Editor::takeProbe);
        });
        after(200, () -> {
            byte[] again = readBytes(assets().resolve("probes/yard-reflection-probe-1.probe.hdr"));
            expect(Arrays.equals(again, fileBefore), "a second picture of the same room must be the same file");
        });
    }

    private boolean named() {
        String[] picture = new String[1];
        inEditor(e -> picture[0] = e.probeForCheck());
        return "probe.yard-reflection-probe-1".equals(picture[0]);
    }

    private static final List<String> NIGHT = List.of("\"litFog\"", "\"occlusion\"", "\"moon\"", "\"stars\"", "\"clouds\"");

    private void environments() {
        open("demo-physics");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.yard")));
        after(30, () -> {
            stepsBefore = program.openFile().steps();
            inEditor(e -> e.placeForCheck("(point light)"));
        });
        clickAt(560f, 330f);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(10, () -> {
            expect(program.openFile().steps() == stepsBefore + 1 && scene().selected().equals(List.of("point-light-1")),
                    "a click must place a light: " + scene().selected());
            int[] lights = new int[2];
            inEditor(e -> System.arraycopy(e.lightsForCheck(), 0, lights, 0, 2));
            say("%d point lights, %d on the object lit by most", lights[0], lights[1]);
            expect(lights[0] == 3 && lights[1] >= 1, "the yard's two and this one: " + lights[0]);
        });
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        picture("light-placed", 20);
        drag(() -> dotAt(0), 60f, 20f);
        after(5, () -> {
            float before = dot[2];
            float now = dotAt(0)[2];
            say("the light's range was dragged from %.2f to %.2f m", before, now);
            expect(before == 8f && Math.abs(now - before) > 0.2f && program.openFile().steps() == stepsBefore + 2,
                    "a drag of a dot must change the range in one step: " + program.openFile().steps());
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        after(8, () -> {
            expect(dotAt(0)[2] == 8f, "undone");
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        after(8, () -> program.host().inside(() -> program.host().tools().selectObject("cave")));
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        picture("area", 20);
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject("walker")));
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));   // out of the cave
        // The environment of the map, shown in it.
        after(3, () -> program.activate("env.day"));
        after(20, () -> {
            String shown = program.host().tools().editorForCheck().environmentForCheck();
            expect(shown != null && shown.startsWith("map.yard\n"), "it must be shown in the map: " + shown);
            expect(light().fogEnd == 120f, "the day's fog: " + light().fogEnd);
        });
        picture("environment", 20);
        for (int y : new int[] {180, 124}) {   // the headers of the fog and the sun
            after(3, () -> pointer(1450f, y, false));
            after(3, () -> pointer(1450f, y, true));
            after(3, () -> pointer(1450f, y, false));
        }
        after(3, () -> inEditor(e -> e.setForCheck("fog", "end", 30f)));
        after(5, () -> {
            expect(light().fogEnd == 30f, "a change must show at once: " + light().fogEnd);
            command("environment.sun");
        });
        after(3, () -> dot = new float[] {light().sunDirection.x, light().sunDirection.y});
        drag(() -> new float[] {handleX(0), handleY(), light().sunDirection.x}, 150f, 40f);
        picture("environment-sun", 10);
        after(3, () -> {
            expect(Math.abs(light().sunDirection.x - dot[2]) > 0.1f && program.openFile().steps() == 2,
                    "dragging must turn the sun in one step: " + light().sunDirection + ", "
                    + program.openFile().steps());
            command("environment.sun");
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        after(8, () -> {
            expect(light().sunDirection.x == dot[2] && program.openFile().steps() == 1, "the turn must be undone");
            inEditor(e -> e.addEffectForCheck("ember.vignette", 0));
            inEditor(e -> e.addEffectForCheck("ember.glow", -1));
            fileBefore = readBytes(assets().resolve("environments/day.env.json"));
        });
        picture("environment-post", 30);
        after(3, () -> {
            String text = program.host().tools().editorForCheck().environmentForCheck();
            expect(text.contains("\"version\": 2") && text.indexOf("ember.glow") < text.indexOf("ember.vignette"),
                    "bloom must come first: " + text);
            inEditor(e -> e.setForCheck("exposure", "stops", 0.5f));   // F3-153
            inEditor(e -> e.toneMapForCheck("filmic"));
        });
        after(5, () -> {
            String text = program.host().tools().editorForCheck().environmentForCheck();
            expect(light().stops == 0.5f && text.contains("\"toneMap\": \"filmic\""),
                    "exposure and tone map must be set: " + light().stops + ", " + text);
        });
        for (boolean down : new boolean[] {false, true, false}) {   // the header of the exposure
            after(3, () -> pointer(1450f, 601f, down));
        }
        picture("environment-exposure", 10);
        after(3, () -> program.commands().find("edit.undo").run().run());
        after(5, () -> program.commands().find("edit.undo").run().run());
        after(5, () -> {
            String text = program.host().tools().editorForCheck().environmentForCheck();
            expect(light().stops == 0f && !text.contains("toneMap") && !text.contains("exposure"),
                    "both must be undone: " + light().stops + ", " + text);
            program.commands().find("edit.redo").run().run();
        });
        after(5, () -> program.commands().find("edit.redo").run().run());
        // A foggy night (F3-166): each value set, all undone in one row, and done again.
        after(5, () -> {
            stepsBefore = program.openFile().steps();
            inEditor(e -> {
                e.setForCheck("litFog", "thickness", 0.06f);
                e.setForCheck("occlusion", "radius", 1.2f);   // F3-157
                e.setForCheck("moon", "yaw", 200f);
                e.setForCheck("moon", "pitch", 35f);
                e.setForCheck("moon", "intensity", 0.8f);
                e.setForCheck("stars", "amount", 0.7f);
                e.setForCheck("clouds", "cover", 0.6f);
            });
        });
        after(5, () -> {
            String text = program.host().tools().editorForCheck().environmentForCheck();
            for (String each : NIGHT) {
                expect(text.contains(each), each + " must be in the file: " + text);
            }
            expect(program.openFile().steps() == stepsBefore + 7, "seven steps: " + program.openFile().steps());
        });
        for (boolean down : new boolean[] {false, true, false}) {   // the header of the lit fog
            after(3, () -> pointer(1450f, 474f, down));
        }
        picture("environment-night", 10);
        for (int i = 0; i < 7; i++) {
            after(3, () -> program.commands().find("edit.undo").run().run());
        }
        after(3, () -> {
            String text = program.host().tools().editorForCheck().environmentForCheck();
            for (String each : NIGHT) {
                expect(!text.contains(each), each + " must be undone: " + text);
            }
        });
        for (int i = 0; i < 7; i++) {
            after(3, () -> program.commands().find("edit.redo").run().run());
        }
        after(5, () -> {
            expect(light().stops == 0.5f, "and done again: " + light().stops);
            program.activate("map.yard");   // which shows it, unsaved
        });
        after(20, () -> {
            expect(light().fogEnd == 30f, "the map must show the unsaved environment: " + light().fogEnd);
            program.activate("env.day");
        });
        after(20, () -> command("file.save"));
        after(20, () -> {
            say("saved: %s", new String(readBytes(assets().resolve("environments/day.env.json")),
                    StandardCharsets.UTF_8).lines().filter(l -> l.contains("post") || l.contains("ember.")).toList());
            program.activate("map.yard");
        });
        after(20, () -> key(GLFW.GLFW_KEY_F5, 0));
        picture("environment-played", 120);
        after(3, () -> {
            Environments played = program.play().game().game().context().renderer().environment();
            expect(played.values().fogEnd == 30f, "the game must have what was saved: " + played.values().fogEnd);
            expect(played.values().stops == 0.5f, "with its exposure: " + played.values().stops);
            String file = new String(readBytes(assets().resolve("environments/day.env.json")), StandardCharsets.UTF_8);
            expect(NIGHT.stream().allMatch(file::contains), "with its night: " + file);
            walkerTo(-14f, 0.6f, 13f);
        });
        picture("cave-played", 90);
        after(3, () -> {
            Environments played = program.play().game().game().context().renderer().environment();
            expect(Math.abs(played.values().fogEnd - 22f) < 0.01f, "the cave's fog: " + played.values().fogEnd);
            walkerTo(-9.7f, 0.6f, 13f);
        });
        after(20, () -> {
            float half = program.play().game().game().context().renderer().environment().values().fogEnd;
            say("the fog ends at 22 m in the cave, at %.1f m on the way out, at 30 m outside", half);
            expect(half > 22.1f && half < 29.9f, "outside it goes over: " + half);
            walkerTo(0f, 0.6f, 0f);
        });
        after(20, () -> {
            float out = program.play().game().game().context().renderer().environment().values().fogEnd;
            expect(out == 30f, "and is gone: " + out);
            program.play().stop();
            write(assets().resolve("environments/day.env.json"), fileBefore);
        });
        after(90, () -> {
            expect(light().fogEnd == 120f, "a file changed outside must show again: " + light().fogEnd);
            program.activate("env.day");
        });
        after(20, () -> command("file.close"));
        after(20, () -> expect("map.yard".equals(program.activeId()), "only the map stays: " + program.activeId()));
        // An effect of the game's own, before the bloom.
        open("demo-shaders");
        after(20, () -> program.activate("env.monitor"));
        picture("environment-own", 40);
        after(3, () -> {
            float[] took = {-1f};
            program.host().inside(() -> took[0] = program.host().game().context().renderer().environment()
                    .milliseconds(0));
            say("the scanlines take %.3f ms here", took[0]);
            expect(took[0] >= 0f, "each effect's time must be measured");
            inEditor(e -> e.addEffectForCheck("shader.scanlines", -2));
        });
        after(5, () -> {
            String text = program.host().tools().editorForCheck().environmentForCheck();
            expect(text.lastIndexOf("shader.scanlines") < text.indexOf("ember.glow"),
                    "moved before the bloom: " + text);
            program.commands().find("edit.undo").run().run();
        });
        Path demo = repo.resolve("demos/demo-shaders/core/assets");
        Path made = demo.resolve("environments/check-made.env.json");
        after(3, () -> {
            before105 = read(demo.resolve("manifest.json"));
            inEditor(e -> e.createEnvironment("check-made"));
        });
        after(200, () -> {
            boolean opened = "env.check-made".equals(program.activeId()) && Files.exists(made);
            try {
                Files.writeString(demo.resolve("manifest.json"), before105);
                Files.deleteIfExists(made);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            expect(opened, "a new environment must open once the game has loaded it, not " + program.activeId());
        });
    }

    // ---- The tile builder (F3-110) ----

    private String textBefore;
    private double slowest;

    private Path tiled(String path) {
        return repo.resolve("demos/demo-tiles/core/assets").resolve(path);
    }

    private List<String> mapProblems() {
        List<String> out = new ArrayList<>();
        inEditor(e -> out.addAll(e.problemsToPlay()));
        return out;
    }

    private String tileText() {
        String[] text = new String[1];
        inEditor(e -> text[0] = e.tilesForCheck());
        return text[0];
    }

    private float[] cell(float x, float z) {
        float[][] at = new float[1][];
        inEditor(e -> at[0] = e.cellForCheck(x, z));
        return at[0];
    }

    /** Drags the mouse from one place of the tile map to another, each counted in cells. */
    private void stroke(String tool, String group, String piece, int storey, float x0, float z0, float x1, float z1) {
        after(2, () -> inEditor(e -> e.paintForCheck(tool, group, piece, storey)));
        drag(x0, z0, x1, z1);
    }

    private void drag(float x0, float z0, float x1, float z1) {
        after(3, () -> pointer(cell(x0, z0)[0], cell(x0, z0)[1], false));
        after(3, () -> pointer(cell(x0, z0)[0], cell(x0, z0)[1], true));
        for (int i = 1; i <= 6; i++) {
            float part = i / 6f;
            after(1, () -> {
                float[] at = cell(x0 + (x1 - x0) * part, z0 + (z1 - z0) * part);
                pointer(at[0], at[1], true);
            });
        }
        after(2, () -> pointer(cell(x1, z1)[0], cell(x1, z1)[1], false));
        after(3, () -> { });
    }

    private void door(String piece, int storey, float x, float z) {
        stroke("BRUSH", "wall", piece, storey, x, z, x, z);
    }

    private static int count(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    /** A house of two storeys with six rooms, doors, windows, stairs and a roof, by mouse and keys only. */
    private void tiles() {
        yard();
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.house")));
        after(20, () -> program.host().inside(() -> program.host().tools().selectObject("house")));
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        picture("tiles-in-map", 20);
        after(3, () -> {
            expect(mapProblems().isEmpty(), "the map: " + mapProblems());
            pointer(program.view().x + 300f, program.view().y + 300f, false);
        });
        after(3, () -> key(GLFW.GLFW_KEY_TAB, 0));
        after(20, () -> {
            expect("tilemap.house".equals(program.activeId()), "Tab must open the tiles: " + program.activeId());
            key(GLFW.GLFW_KEY_TAB, 0);
        });
        after(20, () -> {
            expect("map.house".equals(program.activeId()) && scene().selected().equals(List.of("house")),
                    "and go back: " + program.activeId() + " " + scene().selected());
            program.activate("map.check-yard");
        });
        after(20, () -> inEditor(e -> e.createTilesForCheck("check-house", "tileset.stone")));
        steps.add(new Step(() -> frames >= 200 || "tilemap.check-house".equals(program.activeId()), () ->
                expect("tilemap.check-house".equals(program.activeId()), "a new tile map must open: "
                        + program.activeId())));
        after(10, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(3, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(3, () -> key(GLFW.GLFW_KEY_KP_7, 0));
        after(10, () -> { });
        stroke("RECTANGLE", "grass", null, 0, -0.5f, -0.5f, 9.5f, 5.5f);
        rooms();
        after(3, () -> {
            String text = tileText();
            expect(count(text, "\"door\"") == 5 && count(text, "\"window\"") == 5
                    && count(text, "\"piece\": \"stairs\"") == 1, "all doors and windows: " + text);
            List<String> wrong = new ArrayList<>();
            inEditor(e -> wrong.addAll(e.tileProblemsForCheck()));
            expect(wrong.isEmpty(), "nothing may be wrong: " + wrong);
        });
        stroke("RECTANGLE", "floor", null, 2, 0.5f, 0.5f, 8.5f, 2.5f);
        after(3, () -> {
            expect(program.openFile().steps() == 19, "each stroke is one step: " + program.openFile().steps());
            key(GLFW.GLFW_KEY_PAGE_DOWN, 0);
        });
        after(5, () -> key(GLFW.GLFW_KEY_PAGE_DOWN, 0));
        after(5, () -> inEditor(e -> e.lookForCheck(-35f, -40f)));
        picture("tiles-ground", 20);
        after(3, () -> key(GLFW.GLFW_KEY_PAGE_UP, 0));
        after(3, () -> pointer(program.view().x + 60f, program.view().y + 460f, false));
        picture("tiles-upstairs", 20);
        after(3, () -> key(GLFW.GLFW_KEY_PAGE_UP, 0));
        picture("tiles-roof", 20);
        // A wall is erased from its corner; undo brings all back.
        after(3, () -> key(GLFW.GLFW_KEY_PAGE_DOWN, 0));
        after(5, () -> key(GLFW.GLFW_KEY_PAGE_DOWN, 0));
        after(5, () -> key(GLFW.GLFW_KEY_KP_7, 0));
        after(10, () -> {
            textBefore = tileText();
            inEditor(e -> e.paintForCheck("LINE", "wall", null, 0));
            hold(true, GLFW.GLFW_KEY_LEFT_CONTROL);
        });
        drag(0f, 0f, 2f, 0f);
        after(3, () -> {
            hold(false, GLFW.GLFW_KEY_LEFT_CONTROL);
            expect(!tileText().equals(textBefore), "Ctrl must erase the walls");
        });
        after(3, () -> key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL));
        after(5, () -> {
            expect(tileText().equals(textBefore), "undo must bring all back");
            key(GLFW.GLFW_KEY_C, 0);
        });
        // The first room with its two doors is copied, turned and put down beside the house.
        drag(0.5f, 0.5f, 2.5f, 2.5f);
        after(3, () -> key(GLFW.GLFW_KEY_D, GLFW.GLFW_MOD_SHIFT));
        after(5, () -> key(GLFW.GLFW_KEY_Q, 0));
        after(5, () -> pointer(cell(4.5f, 4.5f)[0], cell(4.5f, 4.5f)[1], false));
        after(5, () -> pointer(cell(4.5f, 4.5f)[0], cell(4.5f, 4.5f)[1], true));
        after(3, () -> pointer(cell(4.5f, 4.5f)[0], cell(4.5f, 4.5f)[1], false));
        picture("tiles-copied", 10);
        after(3, () -> {
            String text = tileText();
            // -X follows -Z and +X +Z: the front door is at +X now, the one to the next room at -Z.
            expect(text.contains("{ \"x\": 6, \"z\": 4, \"wall\": \"z\", \"piece\": \"door\"")
                    && text.contains("{ \"x\": 4, \"z\": 3, \"wall\": \"x\", \"piece\": \"door\""),
                    "the copy's doors must be at the right sides: "
                    + text.lines().filter(l -> l.contains("door")).toList());
            inEditor(e -> e.stampForCheck("check-room", true));
            expect(Files.exists(tiled("tilemaps/stamps/check-room.stamp.json")), "the stamp must be kept");
            inEditor(e -> e.stampForCheck("check-room", false));
        });
        after(5, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> {
            expect(program.openFile().steps() == 20, "a stamp that is not put down is no step: "
                    + program.openFile().steps());
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        after(5, () -> expect(tileText().equals(textBefore), "undone"));
        // A large one: how long a stroke takes until it is seen.
        after(3, () -> {
            double[] took = new double[3];
            inEditor(e -> System.arraycopy(e.largeTilesForCheck(), 0, took, 0, 3));
            say("10,000 cells: a stroke is seen after %.1f ms, undone after %.1f ms, first %.0f ms", took[0], took[1],
                    took[2]);
            expect(took[0] < 33 && took[1] < 50, "a stroke on 10,000 cells must be quick");
        });
        after(5, () -> {
            expect(tileText().equals(textBefore), "the house is there again");
            key(GLFW.GLFW_KEY_TAB, 0);
        });
        after(20, () -> {
            expect("map.check-yard".equals(program.activeId()) && scene().selected().equals(List.of("check-house-1")),
                    "back in the map, which has it: " + program.activeId() + " " + scene().selected());
            inEditor(e -> e.lookForCheck(-35f, -30f));
        });
        picture("tiles-back", 30);
        after(3, () -> expect(mapProblems().isEmpty(), "with changes that are not saved: "
                + mapProblems()));
        after(3, () -> command("file.saveAll"));
        after(20, () -> {
            expect(read(tiled("maps/check-yard.map.json")).contains("\"map\": \"tilemap.check-house\"")
                    && read(tiled("tilemaps/check-house.tilemap.json")).equals(textBefore), "both must be saved");
            command("edit.undo");
        });
        after(10, () -> command("edit.redo"));
        // Tile sets.
        after(10, () -> program.activate("tileset.stone"));
        for (boolean down : new boolean[] {false, true, false}) {   // the header of the walls
            after(down ? 3 : 20, () -> pointer(1450f, 270f, down));
        }
        picture("tileset", 40);
        after(3, () -> {
            List<String> wrong = new ArrayList<>();
            inEditor(e -> wrong.addAll(e.tileProblemsForCheck()));
            expect("tileset.stone".equals(program.activeId()) && wrong.isEmpty(), "the set: " + wrong);
            program.activate("map.check-yard");
        });
        after(20, () -> inEditor(e -> e.createTileSetForCheck("check-set")));
        steps.add(new Step(() -> frames >= 200 || "tileset.check-set".equals(program.activeId()), () ->
                expect("tileset.check-set".equals(program.activeId()), "a new tile set must open: "
                        + program.activeId())));
        after(5, () -> inEditor(e -> e.guessForCheck("")));
        picture("tileset-guessed", 30);
        after(3, () -> {
            String text = tileText();
            List<String> wrong = new ArrayList<>();
            inEditor(e -> wrong.addAll(e.tileProblemsForCheck()));
            say("guessed: %d pieces, problems %s", count(text, "\"role\""), wrong);
            expect(wrong.isEmpty() && text.contains("\"model.wall\"") && text.contains("\"opens\": true"),
                    "the demo's models must make a set: " + text);
        });
        cleanTiles();
    }

    private float[] plan(float x, float z) {
        float[][] at = new float[1][];
        inEditor(e -> at[0] = e.planForCheck(x, z));
        return at[0];
    }

    private List<String> dungeonProblems() {
        List<String> out = new ArrayList<>();
        inEditor(e -> out.addAll(e.dungeonProblemsForCheck()));
        return out;
    }

    private String dungeonText() {
        String[] text = new String[1];
        inEditor(e -> text[0] = e.dungeonTextForCheck());
        return text[0];
    }

    /** What the panel of the open dungeon does. */
    private void dungeon(String what, String name, long number) {
        after(2, () -> inEditor(e -> e.dungeonForCheck(what, name, number)));
    }

    /** What the mouse does in the plan. */
    private void draw(String tool, int storey, float x0, float z0, float x1, float z1) {
        after(1, () -> {
            inEditor(e -> e.drawForCheck(tool, storey, x0, z0, x1, z1, false));
            List<String> cannot = dungeonProblems().stream().filter(p -> p.startsWith("There is no way for")
                    || p.contains(" is at ") || p.startsWith("They are")).toList();
            expect(cannot.isEmpty(), tool + " " + x0 + ", " + z0 + ": " + cannot);
        });
    }

    /** A dungeon by seed with rooms that stay, then one of ten rooms by hand, turned into a map and played. */
    private void dungeons() {
        yard();
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("dungeon.crypt")));
        after(20, () -> expect("dungeon.crypt".equals(program.activeId()) && dungeonProblems().isEmpty(),
                "the crypt must open: " + program.activeId() + " " + dungeonProblems()));
        after(3, () -> inEditor(e -> e.lookForCheck(-35f, -50f)));
        picture("dungeon-crypt", 30);
        dungeon("create", "check-crypt", 0);
        steps.add(new Step(() -> frames >= 200 || "dungeon.check-crypt".equals(program.activeId()), () ->
                expect("dungeon.check-crypt".equals(program.activeId()), "a new dungeon must open: "
                        + program.activeId())));
        after(10, () -> {
            double[] worst = new double[3];
            for (int seed = 20; seed < 26; seed++) {
                int each = seed;
                inEditor(e -> {
                    double[] took = e.dungeonTimesForCheck(each);
                    for (int i = 0; i < 3; i++) {
                        worst[i] = Math.max(worst[i], took[i]);
                    }
                });
            }
            say("a seed is in the plan after %.1f ms, built after %.0f ms (%.0f rooms)", worst[0], worst[1], worst[2]);
            expect(worst[0] < 50 && worst[1] < 1000, "the next seed must be there at once");
        });
        dungeon("pin", "", 0);
        dungeon("pin", "", 3);
        dungeon("look", "", 3);
        picture("dungeon-pinned", 10);
        after(3, () -> {
            textBefore = room(dungeonText(), 3);
            inEditor(e -> e.dungeonForCheck("generate", "", 31));
        });
        after(3, () -> expect(room(dungeonText(), 1).equals(textBefore), "the pinned room must stay: " + textBefore
                + " became " + room(dungeonText(), 1)));
        picture("dungeon-pinned-next", 10);
        after(3, () -> command("edit.undo"));
        after(5, () -> expect(room(dungeonText(), 3).equals(textBefore), "undo brings the seed before back"));
        // By hand: the first room with the mouse.
        dungeon("clear", "", 0);
        after(5, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(5, () -> inEditor(e -> e.toolForCheck("ROOM")));
        after(3, () -> pointer(plan(2.5f, 2.5f)[0], plan(2.5f, 2.5f)[1], false));
        after(4, () -> pointer(plan(2.5f, 2.5f)[0], plan(2.5f, 2.5f)[1], true));
        for (int i = 1; i <= 5; i++) {
            float to = 2.5f + i;
            after(2, () -> pointer(plan(to, to)[0], plan(to, to)[1], true));
        }
        after(3, () -> pointer(plan(7.5f, 7.5f)[0], plan(7.5f, 7.5f)[1], false));
        after(5, () -> expect(room(dungeonText(), 0).startsWith("{ \"storey\": 0, \"x\": 2, \"z\": 2, \"width\": 6, "
                + "\"depth\": 6, \"role\": \"start\""), "the mouse must draw the start: " + dungeonText()));
        int[][] rooms = {{12, 2, 6, 5}, {22, 2, 6, 6}, {2, 12, 6, 6}, {12, 12, 6, 6}, {22, 12, 6, 6}, {2, 24, 6, 6},
            {14, 26, 7, 6}};
        for (int[] r : rooms) {
            draw("ROOM", 0, r[0] + 0.5f, r[1] + 0.5f, r[0] + r[2] - 0.5f, r[1] + r[3] - 0.5f);
        }
        draw("ROOM", 1, 4.5f, 4.5f, 9.5f, 9.5f);
        draw("ROOM", 1, 22.5f, 20.5f, 29.5f, 27.5f);
        draw("STAIRS", 0, 32.5f, 20.5f, 32.5f, 20.5f);
        draw("CELLS", 0, 14.5f, 16.5f, 15.5f, 19.5f);
        dungeon("role", "boss", 9);
        dungeon("role", "vault", 6);
        int[][] ways = {{5, 5, 15, 4}, {15, 4, 25, 5}, {5, 5, 5, 15}, {5, 15, 13, 15}, {13, 15, 25, 15}, {5, 15, 5, 27},
            {5, 27, 17, 29}, {25, 15, 32, 20}};
        for (int[] w : ways) {
            draw("CORRIDOR", 0, w[0] + 0.5f, w[1] + 0.5f, w[2] + 0.5f, w[3] + 0.5f);
        }
        draw("CORRIDOR", 1, 32.5f, 20.5f, 25.5f, 25.5f);
        dungeon("keys", "", 5);
        dungeon("contents", "", 5);
        after(3, () -> {
            List<String> wrong = dungeonProblems();
            expect(wrong.stream().anyMatch(p -> p.startsWith("Room 8") || p.contains("room 8")), "the room without a "
                    + "door must be reported: " + wrong);
            inEditor(e -> e.dungeonForCheck("look", "", 8));
        });
        picture("dungeon-no-door", 10);
        draw("CORRIDOR", 1, 25.5f, 25.5f, 6.5f, 6.5f);
        after(3, () -> expect(dungeonProblems().isEmpty(), "nothing may be wrong: " + dungeonProblems()));
        dungeon("look", "", 9);
        picture("dungeon-by-hand-up", 20);
        dungeon("look", "", 4);
        after(3, () -> inEditor(e -> e.lookForCheck(-35f, -50f)));
        picture("dungeon-by-hand", 20);
        // As it is, without a map; then as a map.
        dungeonPlays("dungeon.check-crypt", "dungeon-plays");
        after(3, () -> command("file.save"));
        dungeon("map", "check-crypt", 0);
        steps.add(new Step(() -> frames >= 200 || "map.check-crypt".equals(program.activeId()), () ->
                expect("map.check-crypt".equals(program.activeId()) && mapProblems().isEmpty(), "the map must open: "
                        + program.activeId() + " " + mapProblems())));
        after(5, () -> program.host().inside(() -> program.host().tools().selectObject("room-9-boss")));
        after(3, () -> inEditor(e -> e.lookForCheck(-35f, -50f)));
        picture("dungeon-map", 30);
        dungeonPlays("map.check-crypt", "dungeon-map-plays");
        after(3, () -> {
            textBefore = read(tiled("maps/check-crypt.map.json"));
            command("edit.delete");
        });
        after(5, () -> {
            expect(program.openFile().steps() == 1, "a room goes in one step: " + program.openFile().steps());
            command("file.save");
        });
        after(10, () -> {
            expect(!read(tiled("maps/check-crypt.map.json")).equals(textBefore), "the map is saved");
            command("edit.undo");
        });
        after(5, () -> command("file.save"));
        after(10, () -> expect(read(tiled("maps/check-crypt.map.json")).equals(textBefore), "undone and saved"));
        after(3, () -> program.activate("dungeon.check-crypt"));
        after(20, () -> expect(dungeonProblems().isEmpty() && dungeonText().contains("\"map\": \"check-crypt\""),
                "the dungeon knows its map: " + dungeonProblems()));
        cleanTiles();
    }

    private void effect(String what, String name, String value) {
        after(1, () -> inEditor(e -> e.effectForCheck(what, name, value)));
    }

    private void effectOpens(String id) {
        steps.add(new Step(() -> frames >= 300 || id.equals(program.activeId()), () ->
                expect(id.equals(program.activeId()), id + " must open, not " + program.activeId())));
        after(10, () -> inEditor(e -> expect(e.effectProblemForCheck() == null, id + ": "
                + e.effectProblemForCheck())));
    }

    private String effectText() {
        String[] out = new String[1];
        inEditor(e -> out[0] = e.effectTextForCheck());
        return out[0];
    }

    /** A campfire from an empty effect, saved, placed in a map and played; then a blast, a blade and lightning. */
    private void effects() {
        yard("{ \"name\": \"player\", \"prefab\": \"prefab.player\", \"position\": [19, 0.05, 28.4] } ], "
                + "\"tiles\": [ { \"name\": \"house\", \"map\": \"tilemap.house\" }");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-yard")));
        after(20, () -> inEditor(e -> e.effectForCheck("new", "check-camp", "0")));
        effectOpens("effect.check-camp");
        picture("effect-empty", 60);
        effect("rename", "flames", "0");
        effect("set", "rate", "45");
        effect("set", "shape.type", "\"cone\"");
        effect("set", "shape.radius", "0.28");
        effect("set", "shape.angle", "8");
        effect("set", "lifetime", "[0.5, 0.95]");
        effect("set", "speed", "[1.1, 1.9]");
        effect("set", "size", "{ \"value\": [0.55, 0.85], \"curve\": [[0, 0.5], [0.25, 1], [1, 0.1]] }");
        effect("set", "color", "{ \"gradient\": [[0, \"#ffd27a\"], [0.35, \"#ff8a2a\"], [0.8, \"#c0301080\"], "
                + "[1, \"#40100000\"]] }");
        effect("set", "alpha", "{ \"curve\": [[0, 0], [0.15, 0.4], [1, 0.3]] }");
        effect("on", "Turbulence", "");
        effect("set", "turbulence.strength", "0.3");
        effect("on", "Light", "");
        effect("add", "", "");
        effect("choose", "", "1");
        effect("rename", "smoke", "1");
        effect("set", "rate", "7");
        effect("set", "offset", "[0, 0.9, 0]");
        effect("set", "lifetime", "[2.5, 4]");
        effect("set", "size", "{ \"value\": [1, 1.5], \"curve\": [[0, 0.35], [1, 1.5]] }");
        effect("set", "color", "\"#55504c\"");
        effect("set", "alpha", "{ \"curve\": [[0, 0], [0.2, 0.3], [1, 0]] }");
        effect("set", "blend", "\"alpha\"");
        effect("choose", "", "0");
        after(5, () -> {
            expect(program.openFile().steps() == 22, "every change is one step: " + program.openFile().steps());
            inEditor(e -> expect(e.effectProblemForCheck() == null, "the campfire: " + e.effectProblemForCheck()));
        });
        picture("effect-campfire", 200);
        effect("at", "", "2.5");
        picture("effect-at", 10);
        after(3, () -> {
            textBefore = effectText();
            command("edit.undo");
        });
        after(3, () -> {
            expect(!effectText().equals(textBefore), "undo takes the last change back");
            command("edit.redo");
        });
        after(3, () -> expect(effectText().equals(textBefore), "redo brings it back"));
        effect("set", "shape.type", "\"model\"");
        after(3, () -> inEditor(e -> {
            String problem = e.effectProblemForCheck();
            expect(problem != null && problem.contains("model"), "a shape without its model must be told: " + problem);
        }));
        after(3, () -> command("edit.undo"));
        after(3, () -> command("file.save"));
        after(10, () -> {
            expect(read(tiled("effects/check-camp.effect.json")).contains("\"name\": \"smoke\""), "it is saved");
            program.activate("map.check-yard");
        });
        after(20, () -> {
            stepsBefore = program.openFile().steps();
            program.host().inside(() -> program.host().tools().selectObject("player"));
        });
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        after(20, () -> inEditor(e -> e.placeForCheck("effect.check-camp")));
        clickAt(640f, 300f);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> expect(program.openFile().steps() == stepsBefore + 1, "a click must place the effect: "
                + program.openFile().steps()));
        picture("effect-in-map", 150);
        after(3, () -> command("file.save"));
        after(10, () -> expect(read(tiled("maps/check-yard.map.json")).contains("effect.check-camp"),
                "the map has it: " + read(tiled("maps/check-yard.map.json"))));
        dungeonPlays("map.check-yard", "effect-plays");
        after(5, () -> inEditor(e -> e.effectForCheck("new", "check-blast", "5")));
        effectOpens("effect.check-blast");
        effect("at", "", "0.35");
        picture("effect-blast", 10);
        after(5, () -> inEditor(e -> e.effectForCheck("new", "check-sword", "10")));
        effectOpens("trail.check-sword");
        effect("as", "", "BLADE");
        effect("speed", "", "0.1");
        picture("trail-sword", 150);   // in the middle of a swing
        after(5, () -> inEditor(e -> e.effectForCheck("new", "check-bolt", "12")));
        effectOpens("trail.check-bolt");
        effect("as", "", "BEAM");
        picture("trail-bolt", 30);
        cleanTiles();
    }

    // ---- Navmeshes (F3-117) ----

    private void nav(Runnable action) {
        after(3, () -> program.host().inside(action));
    }

    private void navBuilt() {
        steps.add(new Step(() -> frames > 900 || frames > 3 && !program.navPanel().isBuilding(), () ->
                expect(program.navPanel().problem() == null && program.navPanel().mesh() != null
                        && program.navPanel().mesh().polygonCount() > 5, "the mesh is built: "
                        + program.navPanel().problem())));
    }

    /**
     * The house's mesh is built and shown, a way up its stairs is found, a link is made with two clicks, it is baked.
     */
    private void navigation() {
        yard("{ \"name\": \"player\", \"prefab\": \"prefab.player\", \"position\": [19, 0.05, 28.4] } ], "
                + "\"tiles\": [ { \"name\": \"house\", \"map\": \"tilemap.house\" }");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-yard")));
        after(20, () -> command("panel.navigation"));
        nav(() -> {
            program.navPanel().settings().cellSize = 0.2f;
            program.navPanel().settings().agentHeight = 1.7f;
            program.host().tools().selectObject("player");
            program.navPanel().build(false);
        });
        after(3, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(3, () -> command("scene.grid"));
        navBuilt();
        nav(() -> {
            program.navPanel().testWay(new Vector3(15f, 0f, 17f), new Vector3(15f, 3f, 17f));
            expect(program.navPanel().way().size() > 2 && !program.navPanel().way().partial(),
                    "a way leads up the stairs: " + program.navPanel().way().size());
        });
        picture("nav-way", 20);
        after(3, () -> stepsBefore = program.openFile().steps());
        nav(() -> program.navPanel().newLink());
        clickAt(500f, 420f);
        clickAt(640f, 420f);
        after(5, () -> {
            expect(program.openFile().steps() == stepsBefore + 1, "two clicks make a link, one step: "
                    + program.openFile().steps());
            program.host().inside(() -> expect(program.host().tools().marked("navLink").size() == 1,
                    "the link is in the map"));
        });
        nav(() -> program.navPanel().moveEnd(program.host().tools().marked("navLink").get(0).number(), "end"));
        clickAt(700f, 380f);
        picture("nav-link", 10);
        after(3, () -> expect(program.openFile().steps() == stepsBefore + 2, "an end is moved with a click"));
        after(3, () -> command("file.save"));
        nav(() -> program.navPanel().build(true));
        navBuilt();
        after(10, () -> {
            expect(program.navPanel().baked() == NavPanel.Baked.CURRENT, "it is baked");
            expect(java.nio.file.Files.exists(tiled("maps/check-yard.navmesh")), "the file is there");
            expect(read(tiled("nav/bake.json")).contains("maps/check-yard.map.json"), "the task knows it");
        });
        after(3, () -> command("edit.undo"));
        after(3, () -> command("file.save"));
        after(10, () -> expect(program.navPanel().baked() == NavPanel.Baked.OLD, "the map has changed since: "
                + program.navPanel().baked()));
        picture("nav-old", 5);
        after(3, () -> command("panel.navigation"));
        after(3, () -> command("scene.grid"));
        cleanTiles();
    }

    private void clickWindow(float x, float y) {
        after(3, () -> pointer(x, y, false));
        after(3, () -> pointer(x, y, true));
        after(3, () -> pointer(x, y, false));
        after(4, () -> { });
    }

    private void words(String text) {
        after(3, () -> ImGui.getIO().addInputCharactersUTF8(text));
        after(4, () -> { });
    }

    private void playerTo(float x, float z) {
        after(10, () -> program.play().inside(() -> {
            World world = playedWorld();
            com.badlogic.gdx.utils.IntArray all = new com.badlogic.gdx.utils.IntArray();
            world.entities(all);
            for (int i = 0; i < all.size; i++) {
                var model = world.get(all.get(i), dev.ember3d.render.Model.class);
                if (model != null && "model.pawn-player".equals(model.asset)) {
                    world.get(all.get(i), dev.ember3d.ecs.Transform.class).teleport(x, 0.05f, z);
                }
            }
        }));
        after(20, () -> { });
    }

    /** A property for the game: its name, Add, a click into its field, the value, Enter. */
    private void property(float y, String name, String value) {
        clickWindow(1330f, y);
        words(name);
        clickWindow(1424f, y);
        clickWindow(1330f, y);
        words(value);
        after(3, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        after(5, () -> { });
    }

    private void clickWorld(float x, float z) {
        for (int press = 0; press < 3; press++) {
            boolean down = press == 1;
            after(3, () -> {
                float[][] at = new float[1][];
                inEditor(e -> at[0] = e.pointForCheck(x, 0f, z));
                pointer(at[0][0], at[0][1], down);
            });
        }
        after(4, () -> { });
    }

    /** Shift + A, a word, the first of the list, a click on the ground, Esc. */
    private void add(String word, float x, float z) {
        then(() -> pointer(program.view().x + 100f, program.view().y + 60f, false));
        after(3, () -> key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_SHIFT));
        after(8, () -> ImGui.getIO().addInputCharactersUTF8(word));
        picture("guide-add-" + word, 8);
        clickAt(220f, 145f);
        clickWorld(x, z);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        after(5, () -> { });
    }

    /** What chapter 07 has its reader build, by the same clicks and keys. */
    private void firstHouse() {
        then(() -> before105 = read(repo.resolve("demos/demo-editor/core/assets/manifest.json")));
        open("demo-editor");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.host().tools().editing(),
                () -> command("window.resetLayout")));
        after(20, () -> { });
        clickWindow(157f, 558f);
        words("first-house");
        picture("guide-new-map", 5);
        clickWindow(200f, 695f);
        after(30, () -> expect("map.first-house".equals(program.activeId()), "a new map is open: "
                + program.activeId()));
        clickWindow(154f, 42f);
        clickWindow(182f, 102f);
        words("house");
        picture("guide-environment", 5);
        clickWindow(250f, 157f);
        picture("guide-environment-set", 10);
        clickWindow(67f, 636f);
        clickWindow(779f, 423f);
        words("first-house");
        picture("guide-new-tiles", 5);
        clickWindow(695f, 501f);
        steps.add(new Step(() -> frames >= 200 || "tilemap.first-house".equals(program.activeId()), () ->
                expect("tilemap.first-house".equals(program.activeId()), "a new tile map is open: "
                        + program.activeId())));
        after(10, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(3, () -> key(GLFW.GLFW_KEY_KP_7, 0));
        after(10, () -> { });
        stroke("RECTANGLE", "grass", null, 0, 0.5f, 0.5f, 9.5f, 9.5f);
        after(5, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(20, () -> { });
        stroke("ROOM", "floor", null, 0, 2.5f, 2.5f, 4.5f, 4.5f);
        stroke("ROOM", "floor", null, 0, 5.5f, 2.5f, 7.5f, 4.5f);
        door("door", 0, 3.5f, 4.98f);
        door("door", 0, 5.02f, 3.5f);
        door("window", 0, 6.5f, 4.98f);
        picture("guide-tiles", 10);
        after(3, () -> {
            List<String> wrong = new ArrayList<>();
            inEditor(e -> wrong.addAll(e.tileProblemsForCheck()));
            expect(wrong.isEmpty() && program.openFile().steps() == 6, "six strokes, all well: "
                    + program.openFile().steps() + " " + wrong);
        });
        after(3, () -> command("file.save"));
        after(5, () -> key(GLFW.GLFW_KEY_TAB, 0));
        after(20, () -> {
            expect("map.first-house".equals(program.activeId()), "Tab leads back to the map: " + program.activeId());
            command("scene.snap");
            key(GLFW.GLFW_KEY_KP_7, 0);
        });
        after(60, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(5, () -> key(GLFW.GLFW_KEY_HOME, 0));
        picture("guide-home2", 20);
        clickWindow(1487f, 42f);
        clickWindow(1418f, 138f);
        clickWorld(24f, 37f);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        add("prefab.lamp", 29f, 32f);
        add("prefab.beacon", 34f, 27f);
        picture("guide-beacon", 5);
        add("prefab.key", 38f, 26f);
        picture("guide-key", 5);
        add("prefab.gate", 30f, 27f);
        after(3, () -> key(GLFW.GLFW_KEY_R, 0));
        after(5, () -> key(GLFW.GLFW_KEY_Y, 0));
        after(5, () -> key(GLFW.GLFW_KEY_9, 0));
        after(5, () -> key(GLFW.GLFW_KEY_0, 0));
        after(5, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        picture("guide-gate", 5);
        after(3, () -> key(GLFW.GLFW_KEY_KP_DECIMAL, 0));
        clickWindow(1335f, 42f);
        property(476f, "lock", "key.house");
        picture("guide-gate-near", 10);
        clickWindow(80f, 240f);
        property(410f, "key", "key.house");
        picture("guide-key-object", 10);
        clickWindow(80f, 214f);
        property(469f, "goal", "Home at last");
        picture("guide-beacon-object", 10);
        clickWindow(1487f, 42f);
        after(3, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(5, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(10, () -> { });
        picture("guide-objects", 10);
        after(3, () -> expect(mapProblems().isEmpty(), "the map: " + mapProblems()));
        after(3, () -> key(GLFW.GLFW_KEY_S, GLFW.GLFW_MOD_CONTROL));
        after(5, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
        picture("guide-played", 200);
        after(3, () -> expect(program.play().isRunning(), "it must play: " + program.play().error()));
        playerTo(34f, 25f);
        playerTo(30.8f, 27f);
        picture("guide-locked", 30);
        playerTo(38f, 26f);
        playerTo(29f, 27f);
        picture("guide-open", 90);
        after(3, () -> {
            World world = playedWorld();
            expect(world.findByName("gate-1") == World.NONE, "the key must open the gate");
        });
        playerTo(34f, 27f);
        picture("guide-won", 30);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        after(20, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(3, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(10, () -> { });
        add("prefab.guard", 38f, 22f);
        clickWindow(1487f, 42f);
        clickWindow(1317f, 138f);
        after(3, () -> key(GLFW.GLFW_KEY_END, 0));
        for (int i = 0; i < "player".length(); i++) {
            after(4, () -> key(GLFW.GLFW_KEY_BACKSPACE, 0));
        }
        after(5, () -> { });
        words("round");
        clickWindow(1418f, 138f);
        clickWorld(38f, 22f);
        clickWorld(22f, 22f);
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        picture("guide-guard", 10);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
        picture("guide-guarded", 120);
        after(3, () -> expect(program.play().isRunning() && playedWorld().findByName("guard-1") != World.NONE,
                "it must play with a guard: " + program.play().error()));
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        after(20, () -> {
            Path assets = repo.resolve("demos/demo-editor/core/assets");
            program.close();
            try {
                Files.deleteIfExists(assets.resolve("maps/first-house.map.json"));
                Files.deleteIfExists(assets.resolve("tilemaps/first-house.tilemap.json"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            write(assets.resolve("manifest.json"), before105.getBytes(StandardCharsets.UTF_8));
        });
    }

    /** The room section with Ember Shooter, whose rooms are models, and the place section with Tumble Valley. */
    private void roomsAndPlaces() {
        Path shooter = repo.resolve("games/ember-shooter/core/assets");
        Path made = shooter.resolve("rooms/check-room.map.json");
        then(() -> {
            before105 = read(shooter.resolve("manifest.json"));
            write(made,
                    "{ \"version\": 1, \"base\": \"room.hall\", \"objects\": [] }".getBytes(StandardCharsets.UTF_8));
            write(shooter.resolve("manifest.json"), before105.replaceFirst("\"assets\": \\[", "\"assets\": [ { \"id\": "
                    + "\"map.check-room\", \"path\": \"rooms/check-room.map.json\", \"type\": \"json\", "
                    + "\"group\": \"global\" },").getBytes(StandardCharsets.UTF_8));
        });
        open("ember-shooter");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.host().tools().editing(),
                () -> program.activate("map.check-room")));
        sections("map.check-room", "room-section");
        then(() -> {
            write(shooter.resolve("manifest.json"), before105.getBytes(StandardCharsets.UTF_8));
            delete(made);
        });
        open("tumble-valley");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.host().tools().editing(),
                () -> program.activate("map.start")));
        sections("map.start", "place-section");
        after(3, () -> inEditor(e -> {
            List<String> said = e.checkPlaceForCheck();
            expect(said.isEmpty(), "the valley's start is well on its ground: " + said);
        }));
    }

    private void sections(String id, String picture) {
        after(40, () -> {
            expect(id.equals(program.activeId()) && mapProblems().isEmpty(), id + " opens: " + program.activeId() + " "
                    + mapProblems());
            inEditor(e -> expect(e.sectionsForCheck(), id + " is a room or a place"));
            ImGui.setWindowFocus("Map###editorMap");   // its tab must be in front to be drawn
        });
        picture(picture, 20);
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private final List<String> table = new ArrayList<>();
    private double took;

    // ---- Placing by what is touched (F3-169) ----

    private void mouse(float x, float y, float z, boolean down) {
        float[][] at = new float[1][];
        inEditor(e -> at[0] = e.pointForCheck(x, y, z));
        pointer(at[0][0], at[0][1], down);
    }

    private void isAt(String what, float x, float y, float z) {
        isAt(what, x, y, z, 0.0011f);
    }

    /** @param near less exact where only the pointer says it, which stands on whole pixels */
    private void isAt(String what, float x, float y, float z, float near) {
        after(5, () -> {
            float[] at = scene().position();
            say("%s: %s at %s", what, scene().selected(), Arrays.toString(at));
            expect(Math.abs(at[0] - x) < near && Math.abs(at[1] - y) < near && Math.abs(at[2] - z) < near,
                    what + " must be at " + x + " " + y + " " + z + ", not " + Arrays.toString(at));
            List<String> deep = new ArrayList<>();
            inEditor(e -> deep.addAll(e.deepForCheck(null)));
            expect(deep.isEmpty(), what + ": nothing may stand in anything: " + deep);
        });
    }

    /** An asset is dragged from the browser to a place of the world and let go there. */
    private void dropped(String asset, float x, float y, float z) {
        for (int i = 0; i < 2; i++) {
            after(3, () -> {
                float[][] at = new float[1][];
                inEditor(e -> at[0] = e.pointForCheck(x, y, z));
                pointer(at[0][0], at[0][1], false);
                String why = program.host().tools().dragOver(asset, at[0][0] - program.view().x,
                        at[0][1] - program.view().y);
                expect(why == null, "it can be put there: " + why);
            });
        }
        after(3, () -> program.host().inside(() -> program.host().tools().endDragOver(true)));
    }

    private void lookAtAll() {
        inEditor(e -> e.lookForCheck(25f, -35f, 0.5f, 0.5f, 0f, 16f));
    }

    /** A barrel dropped in the middle of the view stands on what is there. */
    private void onGround(String what) {
        after(3, () -> pointer(handleX(30), handleY() + 60f, false));
        for (int i = 0; i < 2; i++) {
            after(3, () -> program.host().tools().dragOver("prefab.barrel", program.view().width / 2f + 30f,
                    program.view().height / 2f + 60f));
        }
        after(3, () -> program.host().inside(() -> program.host().tools().endDragOver(true)));
        after(10, () -> {
            String name = scene().selected().get(0);
            List<String> deep = new ArrayList<>();
            double[] below = new double[1];
            inEditor(e -> {
                deep.addAll(e.deepForCheck(name));
                below[0] = e.belowForCheck();
            });
            say("on %s: %s at %s, %.4f m above it, in something: %s", what, name,
                    Arrays.toString(scene().position()), below[0], deep);
            expect(deep.isEmpty() && Math.abs(below[0]) < 0.002, "it must stand on the " + what);
        });
        picture("collide-" + what, 5);
    }

    private void choose(String object) {
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject(object)));
        after(5, this::lookAtAll);   // choosing has gone near to it
        after(5, () -> { });
    }

    /** The physics demo as a program and as an app, made by the panel (F3-173). */
    private void exports() {
        open("demo-physics");
        after(60, () -> command("project.export"));
        picture("export", 20);
        for (Export.Target target : List.of(Export.Target.PROGRAM, Export.Target.APK)) {
            after(5, () -> program.export().start(target));
            after(20, () -> expect(program.export().isRunning(), target + " must be running"));
            steps.add(new Step(() -> !program.export().isRunning(), () -> {
                expect(program.export().failed() == null, target + ": " + program.export().failed());
                expect(program.export().made().size() == (target == Export.Target.PROGRAM ? 2 : 1),
                        target + " made " + program.export().made());
                say("exported: %s", program.export().made());
            }));
            picture("export-" + target.task, 10);
        }
    }

    /** The same map in every theme, in large letters and in ImGui's own (F3-171). */
    private void looks() {
        open("demo-editor");
        steps.add(new Step(() -> frames >= 60 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.greybox")));
        after(30, this::lookAtAll);
        choose("wall-middle");
        for (Theme theme : Theme.ALL) {
            after(5, () -> command("theme." + theme.id()));
            after(5, () -> expect(program.workspace().theme.equals(theme.id()) && isOn("theme." + theme.id()),
                    theme.id() + " must be on"));
            picture("look-" + theme.id(), 5);
        }
        after(5, () -> command("theme.ember"));
        after(5, () -> command("panel.disk-space"));
        steps.add(new Step(() -> !program.disk().isBusy(), () -> say("disk: %s", program.disk().sizes())));
        picture("disk-space", 10);
        after(5, () -> command("panel.disk-space"));
        after(5, () -> program.workspace().scale(150));
        picture("look-large", 10);
        after(5, () -> program.workspace().scale(100));
        after(5, () -> command("window.systemLetters"));
        picture("look-letters", 10);
        after(5, () -> command("window.systemLetters"));
        picture("look-again", 10);
    }

    /** A floor, two walls, a table and a crate; everything is placed at them by the mouse. */
    private void greybox() {
        Path file = repo.resolve("demos/demo-editor/core/assets/maps/greybox.map.json");
        String[] before = {null};
        open("demo-editor");
        steps.add(new Step(() -> frames >= 60 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.greybox")));
        after(30, () -> {
            expect("map.greybox".equals(program.activeId()), "map.greybox must open: " + program.activeId());
            before[0] = read(file);
            lookAtAll();
        });
        choose("wall-middle");
        picture("greybox", 20);
        isAt("the wall", 0f, 0f, 3f);
        after(10, () -> pointer(handleX(-300), handleY(), false));   // keys go to what is under the mouse
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> key(GLFW.GLFW_KEY_Z, 0));
        after(5, () -> key(GLFW.GLFW_KEY_2, 0));
        after(5, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        isAt("the wall moved", 0f, 0f, 5f);
        picture("greybox-moved", 10);
        after(5, () -> command("file.save"));
        after(20, () -> {
            String now = read(file);
            expect(now.contains("\"version\": 6") && !now.equals(before[0]), "it is saved in version 6");
        });
        after(5, () -> command("edit.undo"));
        isAt("undone", 0f, 0f, 3f);
        after(5, () -> command("file.save"));
        after(20, () -> {
            com.badlogic.gdx.utils.JsonReader reader = new com.badlogic.gdx.utils.JsonReader();
            expect(reader.parse(read(file)).toString().equals(reader.parse(before[0]).toString()),
                    "every shape is saved as it was read");
        });
        drawn();
    }

    /** A room with a door, stairs and a box, all with the mouse, on the free ground beside the map (F3-170). */
    private void drawn() {
        after(5, () -> inEditor(e -> e.lookForCheck(0f, -50f, 0f, 0f, 40f, 16f)));
        after(3, () -> ImGui.setWindowFocus("Greybox###editorGreybox"));
        draw("ROOM", -6f, 0f, 36f, 6f, 0f, 44f);
        after(5, () -> {
            expect(scene().selected().equals(List.of("room")), "a room is drawn and selected: " + scene().selected());
            List<String> all = names();
            expect(all.containsAll(List.of("floor-1", "wall-north-1", "wall-south-1", "wall-east-1", "wall-west-1")),
                    "it has a floor and walls: " + all);
        });
        picture("greybox-room", 5);
        // A door in the wall behind, a window beside it.
        after(3, () -> inEditor(e -> e.greyboxForCheck("DOOR")));
        clicked(-2f, 1f, 36f);
        after(5, () -> expect(shape("wall-north-1").contains("\"openings\""), "the door is in: "
                + shape("wall-north-1")));
        after(3, () -> inEditor(e -> e.greyboxForCheck("WINDOW")));
        clicked(3f, 1.5f, 36f);
        after(5, () -> expect(shape("wall-north-1").split("\"at\"").length == 3, "and the window: "
                + shape("wall-north-1")));
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        // Stairs, their height typed; a box beside them whose height the mouse says.
        draw("STAIRS", -4f, 0f, 42f, -2f, 0f, 38.5f);
        after(4, () -> key(GLFW.GLFW_KEY_1, 0));
        after(4, () -> key(GLFW.GLFW_KEY_PERIOD, 0));
        after(4, () -> key(GLFW.GLFW_KEY_5, 0));
        picture("greybox-stairs", 5);
        after(4, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        after(5, () -> expect(shape("stairs-1").contains("1.5") && shape("stairs-1").contains("\"steps\": 8"),
                "1.5 m high in eight steps: " + shape("stairs-1")));
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        draw("BOX", 1f, 0f, 41f, 4f, 0f, 39f);
        after(5, () -> mouse(4f, 1.5f, 39f, false));
        after(4, () -> mouse(4f, 1.5f, 39f, true));
        after(4, () -> mouse(4f, 1.5f, 39f, false));
        after(5, () -> expect(shape("box").contains("1.5"), "the mouse says its height: " + shape("box")));
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        // The box's side is dragged by its dot; the other one stays.
        after(5, () -> expect(scene().selected().equals(List.of("box")), "the box is selected: " + scene().selected()));
        after(5, () -> mouse(4f, 0.75f, 40f, false));
        after(5, () -> mouse(4f, 0.75f, 40f, true));
        after(5, () -> mouse(5f, 0.75f, 40f, true));
        after(5, () -> mouse(5f, 0.75f, 40f, false));
        after(5, () -> expect(shape("box").contains("[4, 1.5, 2]"), "it is a metre wider: " + shape("box")));
        picture("greybox-drawn", 5);
        edited();
        // A wall moved takes its room along.
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject("wall-east-1")));
        after(5, () -> inEditor(e -> e.lookForCheck(0f, -50f, 0f, 0f, 40f, 16f)));
        after(5, () -> mouse(0f, 0f, 40f, false));
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> key(GLFW.GLFW_KEY_X, 0));
        after(5, () -> key(GLFW.GLFW_KEY_2, 0));
        after(5, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        after(5, () -> expect(shape("floor-1").contains("14.4") && shape("wall-north-1").contains("14.4"),
                "the floor and the walls that meet it are longer: " + shape("floor-1") + shape("wall-north-1")));
        picture("greybox-wider", 5);
        // Taken back step by step, it is the map from before.
        for (int i = 0; i < 7; i++) {
            after(4, () -> command("edit.undo"));
        }
        after(5, () -> expect(names().stream().noneMatch(n -> n.equals("room") || n.equals("box")
                || n.startsWith("stairs-1")), "seven steps take it all back: " + names()));
        undoneWhileSelected();
    }

    /** What is selected, and what has its faces open, is taken back while the panel is seen. */
    private void undoneWhileSelected() {
        after(3, () -> inEditor(e -> e.lookForCheck(0f, -50f, 0f, 0f, 40f, 16f)));
        after(3, () -> ImGui.setWindowFocus("Greybox###editorGreybox"));
        draw("BOX", 1f, 0f, 41f, 4f, 0f, 39f);
        after(5, () -> mouse(4f, 1.5f, 39f, false));
        after(4, () -> mouse(4f, 1.5f, 39f, true));
        after(4, () -> mouse(4f, 1.5f, 39f, false));
        after(5, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        for (boolean faces : new boolean[] {false, true}) {
            after(5, () -> {
                expect(names().contains("box"), "a box is there: " + names());
                program.host().inside(() -> program.host().tools().selectObject("box"));
            });
            if (faces) {
                after(5, () -> key(GLFW.GLFW_KEY_TAB, 0));
                picture("greybox-faces-open", 5);
            }
            after(5, () -> key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL));   // at another moment of the frame than the menu
            after(5, () -> expect(program.host() != null && !names().contains("box"),
                    "it is gone, and the project goes on" + (faces ? ", with its faces open" : "")));
            if (!faces) {
                after(5, () -> command("edit.redo"));
            }
        }
    }

    /** The box's faces are pulled, inset, cut and deleted; then it becomes a model of the project and is replaced. */
    private void edited() {
        String[] drawnBox = {null};
        after(3, () -> drawnBox[0] = shape("box"));
        after(3, () -> mouse(3f, 1.5f, 40f, false));
        after(4, () -> key(GLFW.GLFW_KEY_TAB, 0));
        clicked(3f, 1.5f, 40f);
        after(4, () -> key(GLFW.GLFW_KEY_E, 0));
        after(4, () -> key(GLFW.GLFW_KEY_1, 0));
        after(4, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        after(5, () -> expect(shape("box").contains("mesh") && shape("box").contains("2.5"),
                "its top is pulled a metre up: " + shape("box")));
        after(4, () -> key(GLFW.GLFW_KEY_I, 0));
        after(4, () -> key(GLFW.GLFW_KEY_PERIOD, 0));
        after(4, () -> key(GLFW.GLFW_KEY_5, 0));
        picture("greybox-inset", 5);
        after(4, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        int[] faces = {0};
        after(5, () -> {
            faces[0] = faces("box");
            expect(faces[0] == 14, "six faces, four walls and four round the inset one: " + faces[0]);
        });
        after(4, () -> key(GLFW.GLFW_KEY_X, 0));
        after(5, () -> expect(faces("box") == 13, "one is deleted: " + faces("box")));
        after(4, () -> command("edit.undo"));
        after(4, () -> mouse(5f, 0.75f, 41f, false));
        after(4, () -> key(GLFW.GLFW_KEY_K, 0));
        after(4, () -> key(GLFW.GLFW_KEY_PERIOD, 0));
        after(4, () -> key(GLFW.GLFW_KEY_5, 0));
        picture("greybox-cut", 5);
        after(4, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        after(5, () -> expect(faces("box") == 18, "cut round four sides: " + faces("box")));
        after(4, () -> mouse(3f, 2.5f, 40f, false));
        after(4, () -> key(GLFW.GLFW_KEY_3, 0));
        clicked(1f, 1f, 41f);
        picture("greybox-faces", 5);
        after(4, () -> key(GLFW.GLFW_KEY_TAB, 0));
        // Written as a model, which the game loads, the shape staying as the solid part.
        Path assets = repo.resolve("demos/demo-editor/core/assets");
        String[] manifest = {null};
        after(4, () -> {
            manifest[0] = read(assets.resolve("manifest.json"));
            inEditor(e -> e.writeModelForCheck("box", "check-greybox"));
        });
        long[] begun = {0};
        steps.add(new Step(() -> {
            begun[0] = begun[0] == 0 ? System.nanoTime() : begun[0];
            return names().contains("check-greybox-1") || System.nanoTime() - begun[0] > 20_000_000_000L;
        }, () -> {
            expect(names().contains("check-greybox-1"), "the game loads it and it is in the map: " + names());
            expect(Files.exists(assets.resolve("models/check-greybox.gltf")), "the model is written");
            expect(names().contains("box"), "the shape stays");
        }));
        picture("greybox-model", 10);
        after(4, () -> command("edit.undo"));
        after(10, () -> {
            write(assets.resolve("manifest.json"), manifest[0].getBytes(StandardCharsets.UTF_8));
            try {
                Files.deleteIfExists(assets.resolve("models/check-greybox.gltf"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        // Replaced by a model, fitted to its size.
        after(10, () -> inEditor(e -> e.replaceForCheck("box", "model.barrel")));
        after(5, () -> expect(names().contains("box") && shape("box").equals("null"),
                "the box is a barrel now: " + shape("box")));
        picture("greybox-replaced", 10);
        for (int i = 0; i < 4; i++) {   // the barrel, the cut, the inset, the pull
            after(4, () -> command("edit.undo"));
        }
        after(5, () -> expect(shape("box").equals(drawnBox[0]), "it is the drawn box again: " + shape("box")));
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
    }

    private int faces(String object) {
        return new com.badlogic.gdx.utils.JsonReader().parse(shape(object)).get("faces").size;
    }

    /** Drags the base of a shape from one point to another. */
    private void draw(String what, float x, float y, float z, float toX, float toY, float toZ) {
        after(3, () -> inEditor(e -> e.greyboxForCheck(what)));
        after(5, () -> mouse(x, y, z, false));
        after(4, () -> mouse(x, y, z, true));
        after(4, () -> mouse(toX, toY, toZ, true));
        after(4, () -> mouse(toX, toY, toZ, false));
    }

    private void clicked(float x, float y, float z) {
        after(5, () -> mouse(x, y, z, false));
        after(4, () -> mouse(x, y, z, true));
        after(4, () -> mouse(x, y, z, false));
    }

    private List<String> names() {
        List<String> out = new ArrayList<>();
        inEditor(e -> out.addAll(e.namesForCheck()));
        return out;
    }

    private String shape(String object) {
        String[] out = new String[1];
        inEditor(e -> out[0] = e.shapeForCheck(object));
        return String.valueOf(out[0]);
    }

    private void collide() {
        Path physics = repo.resolve("demos/demo-physics/core/assets");
        then(() -> {
            write(physics.resolve("maps/check-collide.map.json"), """
                    { "version": 1, "environment": "env.day", "objects": [
                      { "name": "floor", "model": "model.box", "position": [0, -0.5, 0], "scale": [30, 1, 30] },
                      { "name": "wall", "model": "model.box", "position": [5.5, 2, 0], "scale": [1, 4, 10] },
                      { "name": "back", "model": "model.box", "position": [0, 2, -6.5], "scale": [10, 4, 1] },
                      { "name": "table", "model": "model.table", "position": [-4, 0, 3] },
                      { "name": "crate-1", "prefab": "prefab.crate", "position": [0, 0.3, 0] }
                    ] }
                    """.getBytes(StandardCharsets.UTF_8));
            String manifest = read(physics.resolve("manifest.json"));
            write(physics.resolve("manifest.json"), manifest.replaceFirst("\"assets\": \\[", "\"assets\": [ { \"id\": "
                    + "\"map.check-collide\", \"path\": \"maps/check-collide.map.json\", \"type\": \"json\", "
                    + "\"group\": \"global\" },").getBytes(StandardCharsets.UTF_8));
            program.workspace().collide.on = false;
        });
        open("demo-physics");
        steps.add(new Step(() -> frames >= 60 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-collide")));
        after(30, () -> {
            expect("map.check-collide".equals(program.activeId()), "the map must open: " + program.activeId());
            lookAtAll();
        });
        after(10, () -> pointer(handleX(-300), handleY(), false));
        after(5, () -> key(GLFW.GLFW_KEY_C, 0));
        after(5, () -> expect(program.workspace().collide.on && isOn("scene.collide"), "C switches it on"));
        // Dragged from the browser: on the floor beside the wall, on the table, against the wall.
        dropped("prefab.crate", 4.9f, 0f, 2f);
        isAt("a crate dropped at the wall", 4.7f, 0.3f, 2f, 0.06f);
        dropped("prefab.crate", 5f, 2f, -2f);
        isAt("a crate against the wall", 4.7f, 2f, -2f, 0.06f);
        picture("collide-dropped", 5);
        dropped("prefab.crate", -4f, 0.75f, 3f);
        after(5, () -> {
            say("on the table: %s", Arrays.toString(scene().position()));
            expect(scene().position()[1] > 0.8f, "it stands on the table: " + scene().position()[1]);
        });
        // Placed with Shift + A.
        after(3, () -> inEditor(e -> e.placeForCheck("prefab.crate")));
        for (boolean down : new boolean[] {false, true, false}) {
            after(5, () -> mouse(-2f, 0f, -2f, down));
        }
        after(5, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        isAt("a crate placed by a click", -2f, 0.3f, -2f, 0.06f);
        // Copied and pulled: it comes to stand beside the first.
        choose("crate-1");
        after(5, () -> mouse(0f, 0.3f, 0f, false));
        after(5, () -> key(GLFW.GLFW_KEY_D, GLFW.GLFW_MOD_SHIFT));
        after(5, () -> key(GLFW.GLFW_KEY_X, 0));
        after(5, () -> mouse(0.3f, 0.3f, 0f, false));
        picture("collide-copy", 5);
        after(5, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        isAt("the copy beside the first", 0.6f, 0.3f, 0f);
        // Along the axis up to the wall, though the pointer is behind it; with Alt through it.
        after(5, () -> mouse(0.6f, 0.3f, 0f, false));
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> key(GLFW.GLFW_KEY_X, 0));
        after(5, () -> mouse(5.6f, 0.3f, 0f, false));
        after(5, () -> expect(Math.abs(scene().position()[0] - 4.7f) < 0.0011f, "it must wait at the wall: "
                + scene().position()[0]));
        picture("collide-wall", 5);
        after(3, () -> hold(true, GLFW.GLFW_KEY_LEFT_ALT));
        after(5, () -> expect(scene().position()[0] > 5.2f, "Alt goes through: " + scene().position()[0]));
        picture("collide-alt", 5);
        after(3, () -> hold(false, GLFW.GLFW_KEY_LEFT_ALT));
        after(5, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        isAt("dropped, it is where it was", 0.6f, 0.3f, 0f);
        // On to the next thing.
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> key(GLFW.GLFW_KEY_Z, 0));
        after(5, () -> key(GLFW.GLFW_KEY_END, 0));
        isAt("pushed back to the wall", 0.6f, 0.3f, -5.7f);
        after(3, () -> expect(scene().mode().equals("NONE"), "End has taken it: " + scene().mode()));
        // Freely: it lies against what is under the pointer.
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> mouse(5f, 1.5f, 2f, false));
        after(5, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        isAt("moved freely to the wall", 4.7f, 1.5f, 2f, 0.06f);
        after(5, () -> key(GLFW.GLFW_KEY_END, 0));
        isAt("let down on the crate below", 4.7f, 0.9f, 2f, 0.06f);
        // By the red arrow of the handles.
        choose("crate-1");
        after(5, () -> {
            if (!isOn("scene.handles")) {
                command("scene.handles");
            }
            command("tool.move");
        });
        after(5, () -> mouse(-0.6f, 0.3f, 0f, false));   // the arrow points to the camera's side
        after(5, () -> mouse(-0.6f, 0.3f, 0f, true));
        for (float x : new float[] {2f, 4f, 6f, 7f}) {
            after(3, () -> mouse(x, 0.3f, 0f, true));
        }
        picture("collide-handle", 5);
        after(3, () -> mouse(7f, 0.3f, 0f, false));
        isAt("pulled by its arrow", 4.7f, 0.3f, 0f);
        // A typed number is exact, and what then stands in the wall is listed.
        after(3, () -> command("scene.overlaps"));
        after(10, () -> inEditor(e -> expect(e.overlapsForCheck().isEmpty(), "no overlaps: " + e.overlapsForCheck())));
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> key(GLFW.GLFW_KEY_X, 0));
        after(5, () -> key(GLFW.GLFW_KEY_PERIOD, 0));
        after(5, () -> key(GLFW.GLFW_KEY_3, 0));
        picture("collide-typed", 5);
        after(5, () -> key(GLFW.GLFW_KEY_ENTER, 0));
        after(10, () -> inEditor(e -> {
            say("overlaps: %s", e.overlapsForCheck());
            expect(Math.abs(scene().position()[0] - 5f) < 0.0011f, "0.3 exactly: " + scene().position()[0]);
            expect(e.overlapsForCheck().size() == 1 && e.overlapsForCheck().get(0).contains("wall"),
                    "it stands in the wall: " + e.overlapsForCheck());
        }));
        picture("collide-overlaps", 10);
        after(3, () -> command("scene.overlaps"));
        after(3, () -> command("scene.collide"));
        after(3, () -> command("edit.undo"));
        after(3, () -> command("file.save"));
        after(20, () -> { });
        if (System.getProperty("ember.checks.guess", "").equals("short")) {
            return;
        }
        // The budgets, with 5 000 objects.
        StringBuilder many = new StringBuilder("{ \"name\": \"player\", \"spawn\": \"player\", "
                + "\"position\": [0, 0, 90] }");
        for (int i = 1; i < 5000; i++) {
            many.append(", { \"name\": \"barrel-").append(i)
                    .append("\", \"prefab\": \"prefab.barrel\", \"position\": [")
                    .append((i % 100 - 50) * 1.5f).append(", 0, ").append((i / 100 - 25) * 1.5f).append("] }");
        }
        yard(many.toString());
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-yard")));
        steps.add(new Step(() -> "map.check-yard".equals(program.activeId()) && frames >= 60, () -> inEditor(e -> {
            double[] took = e.collideTimesForCheck();
            budget("F3-169", "a move begins among 5 000 objects", took[0], 50);
            budget("F3-169", "the worst frame of it", took[1], 2);
            budget("F3-169", "the same with 50 objects", took[2], 6);
            budget("F3-169", "all overlaps of 5 000 objects", took[3], 1000);
            table.forEach(line -> say("%s", line));
        })));
        // On tiles and on a terrain, as on objects.
        after(5, () -> {
            program.workspace().collide.on = true;
            program.activate("map.house");
        });
        after(60, () -> { });
        onGround("tiles");
        after(5, () -> command("edit.undo"));
        after(5, () -> program.activate("map.check-yard"));
        after(20, () -> inEditor(e -> e.createTerrainForCheck("check-hills", 256, 1f)));
        steps.add(new Step(() -> frames >= 300 || "terrain.check-hills".equals(program.activeId()), () -> { }));
        after(10, () -> program.activate("map.check-yard"));
        after(30, () -> inEditor(e -> e.lookForCheck(25f, -35f, -100f, 0f, 0f, 16f)));
        after(10, () -> { });
        onGround("terrain");
        after(5, () -> program.workspace().collide.on = false);
        cleanTiles();
    }

    private void budget(String id, String what, double millis, double most) {
        boolean held = millis <= most;
        table.add(String.format(Locale.ROOT, "| %s | %s | %.1f ms | %.1f ms | %s |", id, what, millis, most,
                held ? "held" : "**missed**"));
        expect(held, id + ", " + what + ": " + millis + " ms, at most " + most);
    }

    /** The budgets of EDITOR_REQUIREMENTS.md, section 6, that a run can measure (F3-117); writes budgets.md. */
    private void budgets() {
        StringBuilder many = new StringBuilder("{ \"name\": \"player\", \"spawn\": \"player\", "
                + "\"position\": [0, 0, 90] }");
        for (int i = 1; i < 5000; i++) {
            many.append(", { \"name\": \"barrel-").append(i)
                    .append("\", \"prefab\": \"prefab.barrel\", \"position\": [")
                    .append((i % 100 - 50) * 1.5f).append(", 0, ").append((i / 100 - 25) * 1.5f).append("] }");
        }
        yard(many.toString());
        steps.add(new Step(() -> program.activeId() != null && program.host().tools().editing(), () ->
                budget("EQ-04", "a built project opens", millis(), 10_000)));
        after(60, () -> {
            begin();
            program.activate("map.check-yard");
        });
        steps.add(new Step(() -> "map.check-yard".equals(program.activeId()) && frames >= 2, () -> {
            took = millis();
            expect(program.host().tools().objects().size() == 5000, "5000 objects, not "
                    + program.host().tools().objects().size());
            budget("EQ-03", "a map of 5 000 objects opens", took, 3000);
        }));
        after(5, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(60, () -> framesFrom = System.nanoTime());
        after(200, () -> budget("EQ-01", "a frame with 5 000 objects", (System.nanoTime() - framesFrom) / 2e8, 16.7));
        picture("budget-objects", 5);
        after(3, () -> program.host().inside(() -> {
            program.host().tools().selectObject("barrel-7");
            program.host().tools().editorForCheck().setForCheck("RigidBody", "mass", 30f);
        }));
        after(5, () -> {
            expect(program.openFile().unsaved(), "there is something to save");
            begin();
            command("file.save");
        });
        steps.add(new Step(() -> frames > 600 || !program.openFile().unsaved(), () -> {
            budget("EQ-03", "and is saved", millis(), 1000);
            expect(yardText().contains("30"), "with what was changed");
        }));
        budgetOfPlaying("the map of 5 000 objects");
        after(20, () -> program.activate("map.house"));
        after(60, () -> { });
        budgetOfPlaying("the map of a house");
        after(20, () -> program.activate("map.check-yard"));
        after(20, () -> inEditor(e -> e.createTerrainForCheck("check-hills", 512, 1f)));
        steps.add(new Step(() -> frames >= 300 || "terrain.check-hills".equals(program.activeId()), () ->
                expect("terrain.check-hills".equals(program.activeId()), "a new terrain must open")));
        after(30, () -> inEditor(e -> e.lookForCheck(-30f, -35f)));
        after(60, () -> framesFrom = System.nanoTime());
        after(200, () -> budget("EQ-01", "a frame with a terrain of 512 × 512 m",
                (System.nanoTime() - framesFrom) / 2e8, 16.7));
        after(5, () -> inEditor(e -> {   // each of its strokes also ends, and all objects follow the ground
            double worst = e.terrainTimesForCheck()[0];
            table.add(String.format(Locale.ROOT,
                    "| | the same as a whole stroke, 5 000 objects set on the ground again "
                    + "(worst of 20) | %.1f ms | | |", worst));
        }));
        after(5, () -> program.activate("map.check-yard"));
        after(20, () -> key(GLFW.GLFW_KEY_A, 0));
        after(5, () -> command("edit.delete"));
        after(20, () -> {
            expect(program.host().tools().objects().size() <= 1, "all are deleted but the ground, not "
                    + program.host().tools().objects().size());
            program.activate("terrain.check-hills");
        });
        after(30, () -> inEditor(e ->
                budget("EQ-02", "a dab of 20 m is seen (worst of 20)", e.terrainTimesForCheck()[0], 33)));
        after(5, () -> write(out.resolve("budgets.md"), ("| | What | Measured | At most | |\n|---|---|---|---|---|\n"
                + String.join("\n", table) + "\n").getBytes(StandardCharsets.UTF_8)));
        cleanTiles();
    }

    private void budgetOfPlaying(String what) {
        then(() -> {
            begin();
            key(GLFW.GLFW_KEY_F5, 0);
        });
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> {
            expect(program.play().isRunning(), "it must play: " + program.play().error());
            budget("EQ-04", "playing " + what + " begins", millis(), 3000);
        }));
        after(30, () -> {
            begin();
            key(GLFW.GLFW_KEY_F5, 0);
        });
        steps.add(new Step(() -> frames > 300 || frames > 1 && !program.play().isRunning(), () ->
                budget("EQ-04", "and comes back", millis(), 1000)));
    }

    /** After demos/demo-editor/make_levels.py: the crypt's map, the valley's plants, and the navmeshes. */
    private void makeLevels() {
        open("demo-editor");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("dungeon.crypt")));
        after(30, () -> inEditor(e -> e.dungeonForCheck("generate", "", 3)));
        after(5, () -> inEditor(e -> e.dungeonForCheck("map", "crypt", 0)));
        after(30, () -> command("file.saveAll"));
        after(5, () -> {   // the map has the light that was shown, that of the start map
            Path map = tiled("../../../demo-editor/core/assets/maps/crypt.map.json");
            write(map, read(map).replace("env.house", "env.crypt").getBytes(StandardCharsets.UTF_8));
        });
        steps.add(new Step(() -> frames >= 400 || frames > 30 && "map.crypt".equals(program.activeId()), () ->
                program.activate("terrain.valley")));
        after(90, () -> inEditor(e -> {
            e.terrainForCheck("plant", 0);
            e.terrainForCheck("plant", 1);
            say("%.0f trees", e.terrainForCheck("trees"));
        }));
        after(10, () -> command("file.saveAll"));
        after(30, () -> command("panel.navigation"));
        for (String map : List.of("map.house", "map.crypt", "map.valley")) {
            after(30, () -> program.activate(map));
            after(60, () -> expect(program.host().tools().editing() && map.equals(program.activeId())
                    && mapProblems().isEmpty(), map + " opens: " + mapProblems()));
            bake();
            after(5, () -> expect(program.navPanel().baked() == NavPanel.Baked.CURRENT, map + " is baked"));
        }
        after(5, () -> command("panel.navigation"));
    }

    /** The crypt of the RPG demo from its rules and a fixed seed; its script puts the story's things into it. */
    private void makeCrypt() {
        open("demo-rpg3d");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("dungeon.crypt")));
        after(30, () -> inEditor(e -> e.dungeonForCheck("generate", "", 5)));
        picture("rpg-crypt-rules", 10);
        after(5, () -> inEditor(e -> e.dungeonForCheck("map", "crypt", 0)));
        after(30, () -> command("file.saveAll"));
        after(30, () -> { });
    }

    /** The mesh that the demos' walkers use, into the project. */
    private void bake() {
        nav(() -> {
            program.navPanel().settings().cellSize = 0.2f;
            program.navPanel().settings().agentHeight = 1.7f;
            program.navPanel().settings().tileSize = 16f;
            program.navPanel().settings().cellHeight = 0.1f;
            program.navPanel().settings().agentClimb = 0.5f;
            program.navPanel().build(true);
        });
        navBuilt();
    }

    /** The Dry Dock of demo-tps (F3-164): it opens, is baked, and F5 plays it. */
    private void dock(boolean bakes) {
        open("demo-tps");
        steps.add(new Step(() -> frames > 6000 || frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("map.dock")));
        after(60, () -> expect(program.host().tools().editing() && "map.dock".equals(program.activeId())
                && mapProblems().isEmpty(), "the Dry Dock opens: " + mapProblems()));
        after(3, () -> command("panel.navigation"));
        if (bakes) {
            bake();
        }
        after(20, () -> expect(program.navPanel().baked() == NavPanel.Baked.CURRENT, "the Dry Dock is baked, "
                + program.navPanel().baked()));
        after(3, () -> command("panel.navigation"));
        picture("tps-map", 40);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
        steps.add(new Step(() -> frames > 1500 || frames > 300 && steered(), () -> expect(program.play().isRunning()
                && steered(), "it must play: " + program.play().error())));
        picture("tps-played", 60);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        after(20, () -> { });
    }

    /** The prefab editor looks at a weapon from the hip and through its sight. */
    private void heldWeapon() {
        open("demo-tps");
        steps.add(new Step(() -> frames > 6000 || frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("prefab.held-rifle-dot")));
        after(60, () -> expect("prefab.held-rifle-dot".equals(program.activeId()), "it must open: "
                + program.activeId()));
        for (boolean aimed : new boolean[] {false, true}) {
            after(5, () -> program.host().inside(() -> program.host().tools().editorForCheck().holdForCheck(aimed)));
            after(20, () -> expect(program.host().tools().editorForCheck().heldDotForCheck(0) != null,
                    "it has dots to drag"));
            picture(aimed ? "held-aimed" : "held-hip", 20);
        }
    }

    /** The Depot of either first-person demo opens without problems, is baked, and is played with F5. */
    private void depot(String game, String pictures, boolean bakes) {
        open(game);
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("map.depot")));
        after(60, () -> expect(program.host().tools().editing() && "map.depot".equals(program.activeId())
                && mapProblems().isEmpty(), "the Depot opens: " + mapProblems()));
        after(3, () -> command("panel.navigation"));
        if (bakes) {
            bake();
        }
        after(20, () -> expect(program.navPanel().baked() == NavPanel.Baked.CURRENT, "the Depot is baked, "
                + program.navPanel().baked()));
        after(3, () -> command("panel.navigation"));
        picture(pictures + "-map", 20);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
        steps.add(new Step(() -> frames > 1500 || frames > 300 && steered(), () -> expect(program.play().isRunning()
                && steered(), "it must play: " + program.play().error())));
        picture(pictures + "-played", 60);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        after(20, () -> { });
    }

    /** Both maps of the RPG demo open without problems and play; and its people as the guide shows them. */
    private void tracks() {
        open("demo-racing");
        for (String map : new String[] {"harbour", "pass"}) {
            steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                    program.activate("map." + map)));
            after(60, () -> expect(program.host().tools().editing() && ("map." + map).equals(program.activeId())
                    && mapProblems().isEmpty() && mapWarnings().isEmpty(), map + " opens: " + mapProblems()
                    + mapWarnings()));
            after(3, () -> program.host().inside(() -> program.host().tools().selectObject("point-08")));
            after(3, () -> command("scene.frame"));
            picture("racing-" + map, 40);
            after(3, () -> command("scene.frameAll"));
            picture("racing-" + map + "-all", 40);
            after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
            steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
            after(60, () -> expect(program.play().isRunning(), map + " must play: " + program.play().error()));
            picture("racing-" + map + "-played", 360);
            after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
            after(20, () -> { });
        }
    }

    /** The village's piece of the large demo opens without problems, and plays. */
    private void wilds() {
        open("demo-wilds");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("map.wilds-4-6")));
        after(60, () -> expect(program.host().tools().editing() && "map.wilds-4-6".equals(program.activeId())
                && mapProblems().isEmpty() && mapWarnings().isEmpty(), "the village opens: " + mapProblems()
                + mapWarnings()));
        after(3, () -> command("scene.frameAll"));
        picture("wilds-village", 40);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
        after(60, () -> expect(program.play().isRunning(), "the land must play: " + program.play().error()));
        picture("wilds-played", 300);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        after(20, () -> { });
    }

    /** The valley of the colony demo opens without problems, takes a field more, and plays. */
    private void colonyMap() {
        open("demo-sim");
        steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                program.activate("map.valley")));
        int[] objects = new int[1];
        after(60, () -> {
            objects[0] = program.host().tools().objects().size();
            expect(program.host().tools().editing() && mapProblems().isEmpty() && mapWarnings().isEmpty(),
                    "the valley opens: " + mapProblems() + mapWarnings());
        });
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject("store-1")));
        after(3, () -> command("scene.frame"));
        picture("sim-valley", 40);
        after(3, () -> command("scene.frameAll"));
        after(20, () -> { });
        add("prefab.field", -11f, 12f);
        after(5, () -> expect(program.host().tools().objects().size() == objects[0] + 1 && mapProblems().isEmpty(),
                "a field by hand: " + program.host().tools().objects().size() + " objects, " + mapProblems()));
        picture("sim-field", 10);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
        after(60, () -> expect(program.play().isRunning(), "the valley must play: " + program.play().error()));
        picture("sim-played", 200);
        after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
        after(20, () -> { });
        after(3, () -> command("edit.undo"));
        after(5, () -> expect(program.host().tools().objects().size() == objects[0], "taken back"));
    }

    /** Both maps of the strategy demo open without problems and play. */
    private void strategyMaps() {
        open("demo-strategy");
        for (String map : new String[] {"fords", "pass"}) {
            steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                    program.activate("map." + map)));
            after(60, () -> expect(program.host().tools().editing() && ("map." + map).equals(program.activeId())
                    && mapProblems().isEmpty() && mapWarnings().isEmpty(), map + " opens: " + mapProblems()
                    + mapWarnings()));
            after(3, () -> program.host().inside(() -> program.host().tools().selectObject("keep-1")));
            after(3, () -> command("scene.frame"));
            picture("strategy-" + map, 40);
            after(3, () -> command("scene.frameAll"));
            picture("strategy-" + map + "-all", 40);
            if (map.equals("fords")) {   // one more place for gold, by hand; it is played with it and not saved
                add("prefab.gold", -22f, -30f);
                after(5, () -> expect(program.host().tools().objects().size() == 210 && mapProblems().isEmpty(),
                        "gold by hand: " + program.host().tools().objects().size()
                        + " objects, " + mapProblems()));
                picture("strategy-gold", 10);
            }
            after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
            steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
            after(60, () -> expect(program.play().isRunning(), map + " must play: " + program.play().error()));
            picture("strategy-" + map + "-played", 200);
            after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
            after(20, () -> { });
            if (map.equals("fords")) {
                after(3, () -> command("edit.undo"));
                after(5, () -> expect(program.host().tools().objects().size() == 209, "taken back"));
            }
        }
    }

    private void villageAndCrypt() {
        open("demo-rpg3d");
        String[] maps = {"hollow", "crypt"};
        for (String map : maps) {
            steps.add(new Step(() -> frames >= 60 && program.host() != null && program.activeId() != null, () ->
                    program.activate("map." + map)));
            after(60, () -> expect(program.host().tools().editing() && ("map." + map).equals(program.activeId())
                    && mapProblems().isEmpty() && mapWarnings().isEmpty(), map + " opens: " + mapProblems()
                    + mapWarnings()));
            after(3, () -> command("panel.navigation"));
            after(20, () -> expect(program.navPanel().baked() == NavPanel.Baked.CURRENT, map + " is baked, "
                    + program.navPanel().baked()));
            after(3, () -> command("panel.navigation"));
            picture("rpg-" + map, 20);
            if ("hollow".equals(map)) {
                people();
            }
            after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
            steps.add(new Step(() -> frames > 900 || frames > 3 && program.play().isShown(), () -> { }));
            steps.add(new Step(() -> frames > 900 || frames > 3 && steered(), () -> expect(program.play().isRunning()
                    && steered(), map + " must play: " + program.play().error())));
            picture("rpg-" + map + "-played", 60);
            after(3, () -> key(GLFW.GLFW_KEY_F5, 0));
            after(20, () -> { });
        }
    }

    /** Somebody to talk to, in the Object panel; and a knot that the story does not have (F3-132). */
    private void people() {
        after(3, () -> program.host().inside(() -> program.host().tools().selectObject("smith")));
        after(3, () -> command("scene.frame"));
        picture("people-object", 40);
        after(3, () -> program.host().inside(() -> program.host().tools().overrideForCheck("smith",
                "{ \"Talker.knot\": \"nobody\" }")));
        after(90, () -> expect(mapWarnings().stream().anyMatch(w -> w.contains("nobody")), "the Map panel must name "
                + "the missing knot: " + mapWarnings()));
        picture("people-warning", 5);
        after(3, () -> command("edit.undo"));
        after(90, () -> expect(mapWarnings().isEmpty(), "undone: " + mapWarnings()));
    }

    private List<String> mapWarnings() {
        List<String> out = new ArrayList<>();
        inEditor(e -> out.addAll(e.warningsForCheck()));
        return out;
    }

    /** Whether the first-person demo has loaded all: its player listens to the keys from then on. */
    private boolean steered() {
        World world = program.play().isRunning() ? playedWorld() : null;
        int player = world == null ? World.NONE : world.findByName("player");
        return player != World.NONE && world.has(player, dev.ember3d.kit.character.CharacterControls.class);
    }

    // ---- Shader graphs (F3-119) ----

    private void graph(String what, String name, String value) {
        after(2, () -> inEditor(e -> e.graphForCheck(what, name, value)));
    }

    private void graphOpens(String id) {
        steps.add(new Step(() -> frames >= 300 || id.equals(program.activeId()), () ->
                expect(id.equals(program.activeId()), id + " must open, not " + program.activeId())));
        graphIsRight(id);
    }

    private void graphIsRight(String what) {
        after(25, () -> inEditor(e -> expect(e.graphProblemsForCheck().isEmpty(), what + ": "
                + e.graphProblemsForCheck())));
    }

    private String graphText() {
        String[] out = new String[1];
        inEditor(e -> out[0] = e.graphTextForCheck());
        return out[0];
    }

    private float[] graphAt(int node, String dot, boolean output) {
        float[][] out = new float[1][];
        inEditor(e -> out[0] = e.graphPlaceForCheck(node, dot, output));
        return out[0];
    }

    /** Drags with the mouse from one place of the ground to another. */
    private void lead(Supplier<float[]> from, Supplier<float[]> to) {
        after(3, () -> pointer(from.get()[0], from.get()[1], false));
        after(3, () -> pointer(from.get()[0], from.get()[1], true));
        for (int i = 1; i <= 5; i++) {
            float part = i / 5f;
            after(2, () -> {
                float[] a = from.get();
                float[] b = to.get();
                pointer(a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part, true);
            });
        }
        after(3, () -> pointer(to.get()[0], to.get()[1], false));
        after(4, () -> { });
    }

    /** Every node compiles; a shader joined with the mouse, saved and used by a material; then the ready ones. */
    private void graphs() {
        yard("{ \"name\": \"player\", \"prefab\": \"prefab.player\", \"position\": [19, 0.05, 28.4] } ], "
                + "\"tiles\": [ { \"name\": \"house\", \"map\": \"tilemap.house\" }");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-yard")));
        after(20, () -> inEditor(e -> {
            List<String> wrong = e.everyNodeForCheck();
            say("nodes compiled: %s", wrong.get(wrong.size() - 1));
            expect(wrong.size() == 1, "every node must compile: " + String.join("\n", wrong));
        }));
        graph("new", "check-glow", "0");
        graphOpens("shader.check-glow");
        picture("graph-empty", 40);
        graph("add", "fresnel", "");
        graph("add", "param.color", "");
        graph("add", "multiply", "");
        graph("all", "", "");
        after(5, () -> {   // 2 fresnel, 3 colour, 4 multiply lie on each other: apart by the mouse
            textBefore = graphText();
            stepsBefore = program.openFile().steps();
        });
        lead(() -> graphAt(4, null, true), () -> graphAt(0, null, true));
        after(3, () -> expect(program.openFile().steps() == stepsBefore + 1 && !graphText().equals(textBefore),
                "a drag must move a node, one step: " + program.openFile().steps()));
        after(3, () -> command("edit.undo"));
        after(3, () -> expect(graphText().equals(textBefore), "undo moves it back"));
        after(3, () -> inEditor(e -> e.graphMoveForCheck(2, -420f, 0f)));
        after(3, () -> inEditor(e -> e.graphMoveForCheck(3, -420f, 160f)));
        after(3, () -> inEditor(e -> e.graphMoveForCheck(4, -210f, 60f)));
        graph("choose", "", "0");
        graph("all", "", "");
        lead(() -> graphAt(2, "out", true), () -> graphAt(4, "a", false));
        lead(() -> graphAt(3, "color", true), () -> graphAt(4, "b", false));
        lead(() -> graphAt(4, "out", true), () -> graphAt(1, "glow", false));
        after(3, () -> expect(graphText().contains("[4, \"out\", 1, \"glow\"]") && graphText().contains(
                "[2, \"out\", 4, \"a\"]") && graphText().contains("[3, \"color\", 4, \"b\"]"),
                "the mouse must join the dots: " + graphText()));
        after(1, () -> stepsBefore = program.openFile().steps());
        lead(() -> graphAt(3, "color", true), () -> graphAt(1, "roughness", false));
        after(3, () -> expect(program.openFile().steps() == stepsBefore && !graphText().contains("roughness"),
                "a colour must not go into a number"));
        graph("choose", "", "3");
        graph("word", "name", "edge");
        graph("value", "value", "0.2 0.9 1");
        graphIsRight("the glow");
        picture("graph-glow", 30);
        graph("add", "code", "");
        graph("word", "inputs", "a color");
        graph("word", "output", "color");
        graph("word", "code", "vec3 bright = a * 2.0;\nreturn brihgt;");
        after(1, () -> inEditor(e -> e.graphMoveForCheck(5, -210f, 220f)));
        lead(() -> graphAt(3, "color", true), () -> graphAt(5, "a", false));
        lead(() -> graphAt(5, "out", true), () -> graphAt(1, "color", false));
        after(30, () -> inEditor(e -> expect(e.graphProblemsForCheck().stream().anyMatch(p -> p.startsWith("5: ")
                && p.contains("brihgt")), "the mistake must be told at the Code node: " + e.graphProblemsForCheck())));
        picture("graph-mistake", 10);
        graph("choose", "", "5");
        graph("word", "code", "vec3 bright = a * 0.4;\nreturn bright;");
        graphIsRight("after the mistake");
        after(1, () -> inEditor(e -> {
            say("compiled in %.0f ms", e.graphMillisForCheck());
            expect(e.graphMillisForCheck() < 200f, "seen within 200 ms: " + e.graphMillisForCheck());
        }));
        after(3, () -> command("file.save"));
        after(20, () -> {
            expect(read(tiled("shaders/check-glow.frag")).contains("return bright;"), "the GLSL is saved");
            expect(read(tiled("manifest.json")).contains("shader.check-glow"), "the game knows it");
            expect(!read(tiled("manifest.json")).contains("graph.json"), "but not the graph");
        });
        graph("material", "check-glow", "");
        steps.add(new Step(() -> frames >= 300 || "material.check-glow".equals(program.activeId()), () ->
                expect("material.check-glow".equals(program.activeId()), "the material opens")));
        picture("graph-material", 40);
        String[] ready = {"dissolve", "hologram", "water", "flag", "rock", "haze", "ink"};
        for (int i = 0; i < ready.length; i++) {
            graph("new", "check-" + ready[i], Integer.toString(i + 2));
            graphOpens("shader.check-" + ready[i]);
            picture("graph-" + ready[i], 60);
        }
        cleanTiles();
    }

    private void dungeonPlays(String id, String picture) {
        after(5, () -> key(GLFW.GLFW_KEY_F5, 0));
        steps.add(new Step(() -> frames > 600 || frames > 3 && program.play().isShown(), () -> { }));
        picture(picture, 200);
        after(3, () -> {
            expect(program.play().isRunning() && id.equals(program.play().request().map()), id + " must be played: "
                    + program.play().error() + " " + program.play().request().map());
            key(GLFW.GLFW_KEY_F5, 0);
        });
        after(10, () -> { });
    }

    // ---- Sculpting (F3-114) ----

    private float ground(String what, float... values) {
        float[] out = new float[1];
        inEditor(e -> out[0] = e.terrainForCheck(what, values));
        return out[0];
    }

    /** Drags over the ground, in metres from its middle; with the same place twice, a click. */
    private void sculpt(float x0, float z0, float x1, float z1) {
        for (int i = 0; i <= 8; i++) {
            int step = i;
            after(i == 1 ? 3 : 1, () -> {
                float part = Math.max(0, step - 1) / 7f;
                float[][] at = new float[1][];
                inEditor(e -> at[0] = e.groundForCheck(x0 + (x1 - x0) * part, z0 + (z1 - z0) * part));
                pointer(at[0][0], at[0][1], step > 0);
            });
        }
        after(2, () -> {
            float[][] at = new float[1][];
            inEditor(e -> at[0] = e.groundForCheck(x1, z1));
            pointer(at[0][0], at[0][1], false);
        });
        after(4, () -> { });
    }

    private String yardText() {
        return read(tiled("maps/check-yard.map.json"));
    }

    private void terrain() {
        yard("{ \"name\": \"player\", \"spawn\": \"player\", \"position\": [0, 4, 60] }, "
                + "{ \"name\": \"post\", \"position\": [-60, 1, -60] }");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-yard")));
        after(20, () -> inEditor(e -> e.createTerrainForCheck("check-hills", 512, 1f)));
        steps.add(new Step(() -> frames >= 300 || "terrain.check-hills".equals(program.activeId()), () ->
                expect("terrain.check-hills".equals(program.activeId()), "a new terrain must open: "
                        + program.activeId())));
        after(20, () -> inEditor(e -> e.lookForCheck(-30f, -35f)));
        after(10, () -> {
            double[][] took = new double[1][];
            inEditor(e -> took[0] = e.terrainTimesForCheck());
            say("a dab of 20 m shows after %.1f ms, one of 100 m after %.1f ms, undone after %.1f ms", took[0][0],
                    took[0][1], took[0][2]);
            expect(took[0][0] < 33 && took[0][1] < 60 && took[0][2] < 50, "the brush must keep up with the mouse");
            ground("tool", 0);
            ground("brush", 50, 100, 0.2f);
            heightBefore = ground("height", -60, -60);
        });
        sculpt(-90, -60, -30, -60);
        after(3, () -> {
            float now = ground("height", -60, -60);
            expect(now > heightBefore + 1f, "the brush must raise the ground: " + heightBefore + " to " + now);
            program.activate("map.check-yard");
        });
        after(20, () -> {
            expect(program.openFile().unsaved(), "the post has risen with the ground");
            command("file.save");
        });
        after(10, () -> {
            expect(!yardText().contains("[-60, 1, -60]"), "the post stands on the ground: " + yardText());
            program.activate("terrain.check-hills");
        });
        after(20, () -> {
            inEditor(e -> e.lookForCheck(-30f, -35f));
            ground("stamp", 0, 220, 80, 3, 0.7f);
        });
        sculpt(60, -70, 60, -70);
        after(3, () -> {
            expect(ground("height", 60, -70) > 50f, "a mountain of 80 m: " + ground("height", 60, -70));
            ground("stamp", 3, 90, 14, 5, 0.4f);
        });
        sculpt(-90, 60, -90, 60);
        after(3, () -> ground("stamp", 4, 150, 14, 2, 0.6f));
        after(3, () -> {
            float[][] at = new float[1][];
            inEditor(e -> at[0] = e.groundForCheck(-20, 90));
            pointer(at[0][0], at[0][1], false);
        });
        picture("terrain-stamp", 5);
        sculpt(-20, 90, -20, 90);
        after(3, () -> ground("rain"));
        steps.add(new Step(() -> frames > 900 || frames > 3 && ground("raining") == 0f, () -> {
            say("four rounds of rain on 512 m took %d ms", millis());
            expect(ground("raining") == 0f, "the rain must end");
            ground("tool", 5);
            ground("brush", 14, 8, 0.6f);
        }));
        sculpt(0, 30, 60, -40);
        after(3, () -> {
            float half = ground("height", 30, -5);
            float ends = (ground("height", 0, 30) + ground("height", 60, -40)) / 2f;
            expect(Math.abs(half - ends) < 1.5f, "the ramp is even: " + half + " between " + ends);
            ground("tool", 0);
            ground("guides", 5, 45);
        });
        picture("terrain-guides", 10);
        after(3, () -> {
            ground("guides", 0, 0);
            float[][] at = new float[1][];
            inEditor(e -> at[0] = e.groundForCheck(20, 60));
            pointer(at[0][0], at[0][1], false);
            ground("brush", 40, 8, 0.4f);
        });
        picture("terrain-sculpt", 10);
        layersPathsAndWater();
        plants();
        after(3, () -> command("file.saveAll"));
        after(60, () -> {
            expect(program.openFile() == null || !program.openFile().unsaved(), "both files are saved");
            expect(Files.exists(tiled("terrain/check-hills.terrain")), "the heights are saved");
            expect(Files.exists(tiled("terrain/check-hills.plants")), "the plants are saved");
            expect(read(tiled("manifest.json")).contains("plants.check-hills"), "and named in the manifest");
            expect(yardText().contains("\"painted") && yardText().contains("prefab.barrel"),
                    "the barrels are in the map");
            program.activate("map.check-yard");
        });
        after(20, () -> expect(mapProblems().isEmpty(), "the map must be right: " + mapProblems()));
        dungeonPlays("map.check-yard", "terrain-plays");
        cleanTiles();
    }

    private Path land(String file) {
        return tiled("lands/check-isle/" + file);
    }

    private List<String> land(String what, int x, int z) {
        List<String> out = new ArrayList<>();
        inEditor(e -> out.addAll(e.landForCheck(what, x, z)));
        return out;
    }

    private void waitFor(String id) {
        steps.add(new Step(() -> frames >= 300 || id.equals(program.activeId()), () ->
                expect(id.equals(program.activeId()), id + " must open: " + program.activeId())));
        after(20, () -> { });
    }

    /** F3-184: a land of 4 x 4 pieces, a hill over the point where four of them meet, undo, saving, the far view. */
    private void lands() {
        yard("");
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> inEditor(e -> e.createLandForCheck("check-isle", 4, 64))));
        waitFor("map.check-isle-2-2");
        picture("land-map", 10);
        after(3, () -> land("GROUND", 1, 1));
        waitFor("land.check-isle");
        Map<String, byte[]> untouched = new HashMap<>();
        after(3, () -> {
            for (String each : List.of("0-0", "1-0", "0-1", "1-1")) {
                untouched.put(each, bytes(land(each + ".terrain")));
            }
            double[][] took = new double[1][];
            inEditor(e -> took[0] = e.terrainTimesForCheck());
            say("in a land, a dab of 20 m shows after %.1f ms, one of 100 m after %.1f ms", took[0][0], took[0][1]);
            inEditor(e -> e.lookForCheck(-30f, -35f));
            ground("tool", 0);
            ground("brush", 40, 100, 0.2f);
            heightBefore = ground("height", -32, -32);
        });
        sculpt(-32, -32, -31, -31);
        sculpt(-32, -32, -33, -33);
        after(3, () -> expect(ground("height", -32, -32) > heightBefore + 1f, "the corner of four pieces must rise: "
                + heightBefore + " to " + ground("height", -32, -32)));
        picture("land-ground", 10);
        after(3, () -> command("file.save"));
        after(60, () -> {
            expect(!program.openFile().unsaved(), "all pieces are saved");
            for (var each : untouched.entrySet()) {
                expect(!Arrays.equals(each.getValue(), bytes(land(each.getKey() + ".terrain"))), each.getKey()
                        + " has a part of the hill");
            }
            expect(land("CHECK", 1, 1).isEmpty(), "there is no seam: " + land("CHECK", 1, 1));
            expect(land("OLD", 1, 1).size() == 16, "there is no far view yet: " + land("OLD", 1, 1));
            long from = System.nanoTime();
            land("BAKE", 1, 1);
            say("16 pieces are baked in %.0f ms", (System.nanoTime() - from) / 1e6);
        });
        after(90, () -> {
            expect(Files.exists(land("check-isle.far")), "the far view is on the disk");
            expect(land("OLD", 1, 1).isEmpty(), "the far view is new: " + land("OLD", 1, 1));
            expect(program.openFile().steps() == 0 || !program.openFile().unsaved(), "nothing is lost by it");
            ground("tool", 0);
            ground("brush", 40, 100, 0.2f);
        });
        sculpt(-32, -32, -31, -31);
        after(3, () -> {
            expect(program.openFile().unsaved(), "the hill grows again");
            command("edit.undo");
        });
        after(10, () -> {
            expect(!program.openFile().unsaved(), "one undo takes it away in all pieces");
            command("edit.redo");
        });
        after(3, () -> command("file.save"));
        after(60, () -> expect(land("OLD", 1, 1).equals(List.of("0-0", "1-0", "0-1", "1-1")),
                "the four pieces are newer than the far view: " + land("OLD", 1, 1)));
        after(3, () -> key(GLFW.GLFW_KEY_TAB, 0));
        waitFor("map.check-isle-1-1");
        picture("land-piece", 10);
        after(3, () -> key(GLFW.GLFW_KEY_TAB, 0));
        waitFor("land.check-isle");
        dungeonPlays("map.check-isle-1-1", "land-plays");
        after(3, () -> command("file.saveAll"));
        after(10, () -> {
            write(tiled("manifest.json"), before105.getBytes(StandardCharsets.UTF_8));
            try {
                for (Path made : files(land(""))) {
                    Files.delete(made);
                }
                Files.delete(land(""));
                Files.delete(tiled("lands"));
                Files.delete(tiled("maps/check-yard.map.json"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static byte[] bytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** F3-115: a lake in the crater's plain, a way that is moved, layers by rule and by brush. */
    private void layersPathsAndWater() {
        float[] was = new float[3];
        after(3, () -> {
            was[0] = ground("height", -20, 90);
            was[1] = ground("height", 90, 90);
            ground("tool", 11);
        });
        sculpt(-20, 90, -20, 90);
        after(3, () -> {
            expect(ground("wet", -20, 90) == 0f, "a click into the valley makes a lake");
            ground("water", 0, was[0] + 4f);
        });
        after(5, () -> {
            expect(ground("wet", -20, 90) == 0f, "it stays when it is raised");
            ground("tool", 10);
        });
        for (float[] p : new float[][] {{60, 110}, {90, 90}, {130, 100}, {170, 60}}) {
            sculpt(p[0], p[1], p[0], p[1]);
        }
        after(3, () -> expect(ground("weight", 90, 90, 3) > 0.6f, "the path is painted: "
                + ground("weight", 90, 90, 3)));
        sculpt(90, 90, 90, 140);
        after(3, () -> {
            expect(ground("weight", 90, 90, 3) < 0.05f && ground("weight", 90, 140, 3) > 0.6f,
                    "the point has moved, and the path with it");
            expect(Math.abs(ground("height", 90, 90) - was[1]) < 0.02f, "nothing is left where it was: " + was[1]
                    + " and " + ground("height", 90, 90));
        });
        after(3, () -> ground("rule", 2, 6));
        after(3, () -> {
            ground("fill");
            say("the rules paint 512 x 512 m in %.0f ms", ground("fillTime"));
        });
        after(5, () -> {
            ground("layer", 3);
            ground("brush", 40, 100, 0.4f);
        });
        sculpt(-120, -130, -60, -130);
        after(3, () -> expect(ground("weight", -90, -130, 3) > 0.5f, "the brush paints earth"));
        picture("terrain-layers", 10);
        after(3, () -> {
            ground("tool", 10);
            float[][] at = new float[1][];
            inEditor(e -> at[0] = e.groundForCheck(90, 140));
            pointer(at[0][0], at[0][1], false);
        });
        sculpt(130, 100, 130, 100);
        picture("terrain-path", 10);
    }

    /** F3-116: grass and trees by rule, a clearing by brush, barrels as objects of the map. */
    private void plants() {
        after(3, () -> inEditor(e -> {
            e.plantForCheck("GRASS", "meadow");
            e.plantForCheck("TREES", "model.tree-broadleaf");
            e.plantForCheck("OBJECTS", "prefab.barrel");
            e.terrainForCheck("plants", 1f, 0.5f, 0f, 2f);
        }));
        after(3, () -> {
            long from = System.nanoTime();
            ground("plant", 0);
            ground("plant", 1);
            say("grass and %.0f trees on 512 x 512 m in %.0f ms", ground("trees"), (System.nanoTime() - from) / 1e6);
            expect(ground("trees") > 500, "the rules plant a forest: " + ground("trees"));
        });
        after(3, () -> {
            ground("tool", 13);
            ground("brush", 60, 8, 0.4f);
            inEditor(e -> e.lookForCheck(-30f, -35f));
        });
        after(1, () -> hold(true, GLFW.GLFW_KEY_LEFT_CONTROL));
        sculpt(-90, -20, -40, -20);
        after(1, () -> hold(false, GLFW.GLFW_KEY_LEFT_CONTROL));
        float[] trees = new float[1];
        after(3, () -> {
            trees[0] = ground("trees");
            command("edit.undo");
        });
        after(3, () -> {
            expect(ground("trees") > trees[0] + 5, "the brush takes trees and undo brings them back: " + trees[0]
                    + " and " + ground("trees"));
            command("edit.redo");
        });
        after(3, () -> {
            expect(ground("trees") == trees[0], "redo takes them again");
            ground("tool", 14);
        });
        sculpt(-90, -20, -50, -20);
        after(3, () -> inEditor(e -> e.lookForCheck(-30f, -14f, -70f, 5f, 0f, 34f)));
        after(60, () -> {
            say("%.0f tufts are shown", ground("tufts"));
            expect(ground("tufts") > 5000, "grass is shown round the camera");
            float[][] at = new float[1][];
            inEditor(e -> at[0] = e.groundForCheck(-70, -20));
            pointer(at[0][0], at[0][1], false);
        });
        picture("terrain-plants", 20);
        after(3, () -> command("edit.undo"));
        after(3, () -> {
            expect(ground("objects") < 5, "undo takes the barrels out of the map: " + ground("objects"));
            command("edit.redo");
        });
        after(3, () -> expect(ground("objects") > 50, "redo puts them back: " + ground("objects")));
    }

    private float heightBefore;

    /** The line of a room in a dungeon's file, without what depends on the others. */
    private static String room(String text, int index) {
        List<String> lines = text.lines().toList();
        int from = 0;
        while (from < lines.size() && !lines.get(from).startsWith("    \"rooms\": [")) {
            from++;
        }
        return from + 1 + index < lines.size() ? lines.get(from + 1 + index).trim()
                .replaceAll(", \"distance\": -?[0-9]+", "").replaceAll(",$| ],$", "") : "";
    }

    /** An empty map in the Tiles demo, for its time here. */
    private void yard() {
        yard("");
    }

    private void yard(String objects) {
        then(() -> {
            before105 = read(tiled("manifest.json"));
            write(tiled("maps/check-yard.map.json"), ("{ \"version\": 1, \"environment\": \"env.day\", "
                    + "\"objects\": [" + objects + "] }").getBytes(StandardCharsets.UTF_8));
            write(tiled("manifest.json"), before105.replaceFirst("\"assets\": \\[", "\"assets\": [ { \"id\": "
                    + "\"map.check-yard\", \"path\": \"maps/check-yard.map.json\", \"type\": \"json\", "
                    + "\"group\": \"global\" },").getBytes(StandardCharsets.UTF_8));
        });
        open("demo-tiles");
    }

    /** Six rooms on two storeys with doors, windows and stairs. */
    private void rooms() {
        for (int storey = 0; storey < 2; storey++) {
            for (int room = 0; room < 3; room++) {
                stroke("ROOM", "floor", null, storey, room * 3 + 0.5f, 0.5f, room * 3 + 2.5f, 2.5f);
            }
            door("door", storey, 3.02f, 1.5f);
            door("door", storey, 6.02f, 1.5f);
            door("window", storey, 4.5f, 2.98f);
            door("window", storey, 7.5f, 2.98f);
        }
        door("door", 0, 1.5f, 2.98f);
        door("window", 1, 1.5f, 2.98f);
        stroke("BRUSH", "stairs", "stairs", 0, 8.5f, 2.5f, 8.5f, 2.5f);
    }

    private void cleanTiles() {
        after(3, () -> command("file.saveAll"));
        after(10, () -> {
            write(tiled("manifest.json"), before105.getBytes(StandardCharsets.UTF_8));
            for (String made : List.of("maps/check-yard.map.json", "tilemaps/check-house.tilemap.json",
                    "tilemaps/stamps/check-room.stamp.json", "tilemaps/stamps", "tilesets/check-set.tileset.json",
                    "dungeons/check-crypt.dungeon.json", "maps/check-crypt.map.json",
                    "tilemaps/check-crypt.tilemap.json", "terrain/check-hills.terrain",
                    "terrain/check-hills.terrain.json", "terrain/check-hills.plants",
                    "shaders/check-glow.graph.json", "shaders/check-glow.shader.json", "shaders/check-glow.frag",
                    "shaders/check-glow.vert", "materials/check-glow.material.json",
                    "shaders/check-dissolve.graph.json", "shaders/check-dissolve.shader.json",
                    "shaders/check-dissolve.frag", "shaders/check-dissolve.vert", "shaders/check-hologram.graph.json",
                    "shaders/check-hologram.shader.json", "shaders/check-hologram.frag",
                    "shaders/check-hologram.vert", "shaders/check-water.graph.json",
                    "shaders/check-water.shader.json", "shaders/check-water.frag", "shaders/check-water.vert",
                    "shaders/check-flag.graph.json", "shaders/check-flag.shader.json", "shaders/check-flag.frag",
                    "shaders/check-flag.vert", "shaders/check-rock.graph.json", "shaders/check-rock.shader.json",
                    "shaders/check-rock.frag", "shaders/check-rock.vert", "shaders/check-haze.graph.json",
                    "shaders/check-haze.shader.json", "shaders/check-haze.frag", "shaders/check-ink.graph.json",
                    "shaders/check-ink.shader.json", "shaders/check-ink.frag", "textures/fx-rock.png",
                    "maps/check-yard.navmesh", "nav/bake.json", "nav",
                    "effects/check-camp.effect.json", "effects/check-blast.effect.json",
                    "trails/check-sword.trail.json", "trails/check-bolt.trail.json", "effects", "trails",
                    "textures/fx-smoke.png", "textures/fx-flash.png")) {
                try {
                    Files.deleteIfExists(tiled(made));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        });
    }

    /**
     * A tile set made from models that only this computer has (-Ppart=guess -Pguess=synty), and a house with it. The
     * models were imported into the Tiles demo before, for this run only.
     */
    private void guessed(String models) {
        yard();
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null && program.host().tools().editing(),
                () -> program.activate("map.check-yard")));
        after(20, () -> inEditor(e -> e.createTileSetForCheck("check-set")));
        steps.add(new Step(() -> "tileset.check-set".equals(program.activeId()) || frames >= 200,
                () -> inEditor(e -> e.guessForCheck(models))));
        picture("guess-set", 40);
        after(3, () -> {
            List<String> wrong = new ArrayList<>();
            inEditor(e -> wrong.addAll(e.tileProblemsForCheck()));
            say("guessed from %s: %s%n%s", models, wrong, tileText());
            expect(wrong.isEmpty(), "the guessed set must have no problems: " + wrong);
            command("file.save");
        });
        after(30, () -> program.activate("map.check-yard"));
        after(20, () -> inEditor(e -> e.createTilesForCheck("check-house", "tileset.check-set")));
        steps.add(new Step(() -> frames >= 200 || "tilemap.check-house".equals(program.activeId()), () -> { }));
        after(10, () -> pointer(program.view().x + 300f, program.view().y + 300f, false));
        after(3, () -> key(GLFW.GLFW_KEY_HOME, 0));
        after(3, () -> key(GLFW.GLFW_KEY_KP_7, 0));
        after(10, () -> { });
        rooms();
        stroke("RECTANGLE", "floor", null, 2, 0.5f, 0.5f, 8.5f, 2.5f);
        after(3, () -> {
            List<String> wrong = new ArrayList<>();
            inEditor(e -> wrong.addAll(e.tileProblemsForCheck()));
            expect(wrong.isEmpty(), "nothing may be wrong with the house: " + wrong);
            inEditor(e -> e.lookForCheck(-35f, -30f));
        });
        picture("guess-house", 20);
        after(3, () -> key(GLFW.GLFW_KEY_PAGE_DOWN, 0));
        after(5, () -> key(GLFW.GLFW_KEY_PAGE_DOWN, 0));
        picture("guess-ground", 20);
        cleanTiles();
    }

    private float[] dotAt(int index) {
        float[][] out = new float[1][];
        inEditor(e -> out[0] = e.dotForCheck(index));
        return out[0];
    }

    private float game(String material) {
        float[] out = new float[1];
        program.host().inside(() -> out[0] = program.host().tools().editorForCheck()
                .materialForCheck(material, "emissionStrength"));
        return out[0];
    }

    private String object() {
        return allNames.get(0);
    }

    private static void type(String text) {
        long window = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
        GLFWCharCallback callback = GLFW.glfwSetCharCallback(window, null);
        GLFW.glfwSetCharCallback(window, callback);
        text.chars().forEach(c -> callback.invoke(window, c));
    }

    private void open(String id) {
        then(() -> {
            begin();
            program.open(projects.find(id));
        });
    }

    private static String scene(String enter, String update) {
        return "if (true) { config.firstScene = () -> new dev.ember3d.app.Scene() { "
                + "protected void enter(dev.ember3d.app.EngineContext c) { " + enter + " } "
                + "protected void update(float d) { " + update + " } }; return config; }";
    }

    private void fails(String where, String find, String replace) {
        then(() -> {
            putBack();
            change(find, replace);
            program.reload();
        });
        after(20, () -> {
            say("broken %s: %s", where, program.error());
            expect(program.host() == null && program.error() != null && program.error().contains("broken " + where)
                    && program.error().contains("PhysicsDemo.java:"), "the error in " + where + " must be shown");
            expect(program.openFile() != null, "the map must stay after an error in " + where);
        });
        picture("error-in-" + where, 5);
    }

    /** An error in a scene of the game ends only the copy that is played. */
    private void failsPlaying(String where, String find, String replace) {
        then(() -> {
            putBack();
            change(find, replace);
            program.reload();
        });
        after(20, () -> {
            expect(program.host() != null && program.error() == null, "the scene must not run the game's " + where);
            program.commands().find("game.start").run().run();
        });
        after(20, () -> {
            String why = program.play().error();
            say("broken %s: %s", where, why);
            expect(!program.play().isRunning() && why != null && why.contains("broken " + where)
                    && why.contains("PhysicsDemo.java:"), "the error in " + where + " must be shown");
            expect(program.host() != null && program.openFile() != null && program.openFile().steps() == 1,
                    "the scene must go on after an error in " + where);
        });
        picture("error-in-" + where, 5);
        then(() -> program.play().stop());
    }

    // ---- Playing beside the scene (F3-108) ----

    private byte[] yard;
    private float[] exitAt;
    private long tick;
    private double timeWas;

    /** The whole game runs beside the scene, and so does its map when it can play one. */
    private void plays(ProjectFile p) {
        then(() -> {
            begin();
            program.commands().find("game.start").run().run();
        });
        steps.add(new Step(() -> frames > 600 || program.play().isShown(),
                () -> say("%s plays after %d ms", p.name(), millis())));
        picture(p.id() + "-game", 40);
        then(() -> {
            menus(p.name() + " while it runs");
            expect(program.play().isRunning(), p.name() + ": the game must run: " + program.play().error());
            expect(program.host() != null && program.host().tools().editing(), p.name() + ": and the scene too");
            say("%s: %s", p.name(), GamePanel.line(program.play().scenes()));
        });
        boolean hasMap = p.startMap() != null && !p.id().equals("tumble-valley") && !p.id().equals("proto-heights");
        int rounds = hasMap ? Integer.getInteger("ember.checks.rounds", 3) : 0;
        then(() -> {
            if (rounds > 0 && program.play().isRunning()) {
                key(GLFW.GLFW_KEY_F5, 0);
            }
        });
        after(5, () -> {
            if (rounds == 0) {
                return;
            }
            heap = usedHeap();
            video = freeVideo();
            sceneBefore = shown(scene()) + " " + program.openFile().steps();
        });
        for (int i = 0; i < rounds; i++) {
            then(() -> {
                if (program.play().isRunning()) {
                    key(GLFW.GLFW_KEY_F5, 0);
                }
            });
            after(5, () -> {
                expect(!program.play().isRunning(), "F5 must stop the game");
                begin();
                key(GLFW.GLFW_KEY_F5, 0);
            });
            steps.add(new Step(() -> frames > 600 || frames > 3 && program.play().isShown(), () -> {
                say("%s plays %s after %d ms", p.name(), program.play().request().map(), millis());
                expect(millis() < 3000, "playing must begin within 3 s");
            }));
            after(30, () -> {
                expect(program.play().isRunning(), p.name() + ": the map must run: " + program.play().error());
                String line = GamePanel.line(program.play().scenes());
                // A land has several maps loaded, and the line names only the first: the start map must be one of them.
                expect(line.contains("(" + p.startMap()) || line.contains(" more)")
                        && program.play().scenes().stream().anyMatch(s -> s.maps().contains(p.startMap())),
                        "the line must name the map: " + line);
            });
        }
        then(() -> {
            if (rounds > 0) {
                key(GLFW.GLFW_KEY_F5, 0);
            }
        });
        after(10, () -> {
            if (rounds > 0) {
                String now = shown(scene()) + " " + program.openFile().steps();
                expect(now.equals(sceneBefore), "the scene must be as before: " + sceneBefore + " became " + now);
                long grown = usedHeap() - heap;
                say("%s, %d rounds: heap %+d MB, video %+d MB", p.name(), rounds, grown >> 20,
                        video - freeVideo() >> 10);
                expect(grown < 8L << 20, p.name() + ": the heap grew by " + (grown >> 20) + " MB");
                key(GLFW.GLFW_KEY_F5, 0);
            }
        });
        then(() -> {
            Command here = program.commands().find("game.here");
            fromHere = rounds > 0 && here.allowed().getAsBoolean();
            if (fromHere) {
                here.run().run();
            }
        });
        after(40, () -> {
            if (fromHere) {
                say("%s plays from here: %s", p.name(), program.play().request());
                expect(program.play().isRunning() && program.play().request().startAt() != null,
                        p.name() + " must play from here: " + program.play().error());
            }
        });
        picture(p.id() + "-map", hasMap ? 20 : 1);
        then(() -> program.play().stop());
        after(5, () -> { });
    }

    private String sceneBefore;
    private boolean fromHere;
    private int video;

    /** Free video memory in KB, where the driver tells (NVIDIA); else 0. */
    private static int freeVideo() {
        java.nio.IntBuffer out = com.badlogic.gdx.utils.BufferUtils.newIntBuffer(16);
        Gdx.gl.glGetIntegerv(0x9049, out);
        while (Gdx.gl.glGetError() != 0) {   // not known to this driver
        }
        return out.get(0);
    }

    /** The yard with an unsaved crate, played while it is edited. */
    private void playing() {
        then(() -> {
            for (int i = 0; i < 50 && program.openFile().steps() > 0; i++) {
                program.commands().find("edit.undo").run().run();
            }
        });
        after(10, () -> {
            yard = readBytes(assets().resolve("maps/yard.map.json"));
            stepsBefore = program.openFile().steps();
            allNames = program.host().tools().objects();
            program.host().inside(() -> program.host().tools().editorForCheck().fillForCheck("prefab.crate", 1));
        });
        after(5, () -> key(GLFW.GLFW_KEY_F5, 0));
        picture("map-played", 120);
        then(() -> {
            PlaySession play = program.play();
            String line = GamePanel.line(play.scenes());
            say("playing the map runs %s", line);
            expect(line.equals("YardScene (map.yard)"), "the map must be played: " + line);
            expect(program.gameChosen() && play.view.focused, "the game must have the keys at first");
            expect(program.view().width > 100f && play.view.width > 100f
                    && (program.view().x + program.view().width <= play.view.x + 1f
                    || play.view.x + play.view.width <= program.view().x + 1f), "both must be seen side by side");
            List<String> now = program.host().tools().objects();
            String added = now.get(now.size() - 1);
            expect(!allNames.contains(added) && playedWorld().findByName(added) != World.NONE,
                    "the unsaved crate must be in the game: " + added);
            expect(Arrays.equals(yard, readBytes(assets().resolve("maps/yard.map.json"))), "nothing may be written");
            pointer(handleX(0), handleY(), false);   // over the scene, but the game was clicked last
        });
        keys("S in the game does nothing in the scene", s -> s.mode().equals("NONE"), GLFW.GLFW_KEY_S);
        then(() -> hold(true, GLFW.GLFW_KEY_W));
        after(3, () -> {
            expect(isDown(program.play().game()) && !isDown(program.host()), "W is down for the game only");
            hold(false, GLFW.GLFW_KEY_W);
            key(GLFW.GLFW_KEY_F1, GLFW.GLFW_MOD_SHIFT);
        });
        after(10, () -> {
            expect(!program.gameChosen() && !program.play().view.focused && program.view().focused,
                    "Shift + F1 must give the keys to the scene");
            hold(true, GLFW.GLFW_KEY_W);
        });
        after(3, () -> {
            expect(!isDown(program.play().game()) && isDown(program.host()), "W is down for the scene only");
            hold(false, GLFW.GLFW_KEY_W);
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        picture("edited-while-played", 20);
        after(5, () -> {
            expect(program.openFile().steps() == stepsBefore && program.play().isRunning(),
                    "the scene must be edited while the game runs: " + program.openFile().steps());
            key(GLFW.GLFW_KEY_PAUSE, 0);
        });
        after(5, () -> {
            expect(program.play().isPaused(), "the Pause key must pause");
            var time = program.play().game().game().context().time();
            tick = time.fixedTick();
            timeWas = time.elapsed();
            program.play().step();
        });
        after(5, () -> {   // the first one fills up the step that the last frame had begun
            var time = program.play().game().game().context().time();
            expect(time.fixedTick() == tick + 1, "a step must be one tick: " + (time.fixedTick() - tick));
            tick = time.fixedTick();
            timeWas = time.elapsed();
            program.play().step();
        });
        after(5, () -> {
            var time = program.play().game().game().context().time();
            expect(time.fixedTick() == tick + 1 && Math.abs(time.elapsed() - timeWas - 1f / 60f) < 1e-4f,
                    "a step must be 1/60 s: " + (time.elapsed() - timeWas) + " " + (time.fixedTick() - tick));
            key(GLFW.GLFW_KEY_PAUSE, 0);
            // A value of the game, taken into the map.
            program.play().inside(() -> {
                World world = playedWorld();
                world.get(world.findByName("crate-1"), dev.ember3d.physics.RigidBody.class).mass = 42f;
                program.play().game().tools().takeForCheck("crate-1", "RigidBody");
            });
        });
        after(20, () -> {
            String undo = program.commands().find("edit.undo").label();
            expect(program.openFile().steps() == stepsBefore + 1
                    && undo.equals("Undo Take RigidBody of crate-1 from the game"), "it must be one step: " + undo);
            String text = openText();
            expect(text.contains("\"RigidBody.mass\": 42") && !text.contains("RigidBody.friction"),
                    "only what differs may be in the map: " + text.lines().filter(l -> l.contains("crate-1")).toList());
            program.commands().find("edit.undo").run().run();
            program.play().inside(() -> program.play().game().tools().takeForCheck("crate-1", "Transform"));
        });
        after(20, () -> {
            expect(program.openFile().steps() == stepsBefore + 1, "a pose must be one step");
            say("the crate's pose in the map: %s", openText().lines().filter(l -> l.contains("\"crate-1\"")).toList());
            program.commands().find("edit.undo").run().run();
            clickIn(program.play().view, 0, 0);
        });
        picture("game-chosen", 30);
        then(() -> pointer(100f, 415f, false));   // gate-l in the Entities panel
        after(3, () -> pointer(100f, 415f, true));
        after(3, () -> pointer(100f, 415f, false));
        after(10, () -> pointer(1350f, 203f, false));   // its RigidBody, in the Inspector
        after(3, () -> pointer(1350f, 203f, true));
        after(3, () -> pointer(1350f, 203f, false));
        picture("inspector-game", 20);
        then(() -> clickIn(program.play().view, 193, 201));   // the demo's own button to the next scene
        after(60, () -> {
            String line = GamePanel.line(program.play().scenes());
            expect(line.equals("WorksScene (map.works)"), "the line must follow the game: " + line);
            expect("map.yard".equals(program.activeId()), "the scene must stay on its file");
            EmbeddedTools.PanelView at = program.play().view;
            pointer(at.x + 60f, at.y - 12f, false);   // Edit this map
        });
        after(5, () -> pointer(program.play().view.x + 60f, program.play().view.y - 12f, true));
        after(5, () -> pointer(program.play().view.x + 60f, program.play().view.y - 12f, false));
        picture("edit-this-map", 60);
        then(() -> {
            expect("map.works".equals(program.activeId()), "Edit this map must open it: " + program.activeId());
            expect(program.play().isRunning(), "and the game goes on");
            program.commands().find("file.close").run().run();
        });
        after(20, () -> expect("map.yard".equals(program.activeId()), "back to the yard: " + program.activeId()));
        then(() -> {
            expect(program.gameChosen(), "a click must choose the game");
            program.beforePanels = null;
            program.play().inside(() -> Gdx.app.postRunnable(() -> {
                throw new IllegalStateException("broken while playing");
            }));
        });
        after(10, () -> {
            expect(!program.play().isRunning() && program.play().error().contains("broken while playing"),
                    "the error must be shown: " + program.play().error());
            expect(program.host() != null && "map.yard".equals(program.activeId()), "the scene must go on");
        });
        picture("game-failed", 5);
        then(() -> {
            program.play().stop();
            heap = usedHeap();
        });
        for (int i = 0; i < 10; i++) {
            then(() -> key(GLFW.GLFW_KEY_F5, 0));
            after(20, () -> {
                expect(program.play().isRunning(), "round after round: " + program.play().error());
                key(GLFW.GLFW_KEY_F5, 0);
            });
            after(5, () -> expect(!program.play().isRunning(), "F5 must stop"));
        }
        then(() -> {
            long now = usedHeap();
            say("ten rounds of playing: heap %d MB before, %d MB after", heap >> 20, now >> 20);
            expect(now - heap < 5L << 20, "the heap grew by " + (now - heap >> 20) + " MB");
        });
    }

    /** An exit made in the yard leads to the works and back again (F3-126). */
    private void exits() {
        then(() -> {
            stepsBefore = program.openFile().steps();
            expect(program.host().tools().editorForCheck().warningsForCheck().isEmpty(),
                    "the yard's own gate is right: "
                    + program.host().tools().editorForCheck().warningsForCheck());
            program.host().inside(() -> program.host().tools().selectObject("exit-works"));
            ImGui.setWindowFocus("Object###editorObject");
        });
        picture("exit-selected", 20);
        then(() -> pointer(program.view().x + 100f, program.view().y + 60f, false));
        after(3, () -> key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_SHIFT));
        after(8, () -> ImGui.getIO().addInputCharactersUTF8("exit"));
        picture("exit-add", 10);
        clickAt(220f, 141f);                 // "(exit to another map)"
        after(8, () -> ImGui.getIO().addInputCharactersUTF8("works"));
        picture("exit-target", 10);
        clickAt(265f, 222f);                 // map.works, in the list that opened there
        clickAt(620f, 420f);                 // the ground
        after(3, () -> key(GLFW.GLFW_KEY_ESCAPE, 0));
        picture("exit-made", 20);
        then(() -> {
            Editor editor = program.host().tools().editorForCheck();
            List<String> selected = editor.stateForCheck().selected();
            say("a new exit: %s", openText().lines().dropWhile(l -> !l.contains("exit-works-1")).toList());
            expect(selected.equals(List.of("exit-works-1")) && program.openFile().steps() == stepsBefore + 1
                    && editor.warningsForCheck().isEmpty(), "one step makes an exit that works: " + selected + " "
                    + editor.warningsForCheck());
            exitAt = editor.stateForCheck().position();
            expect(Math.abs(exitAt[0] + 5f) < 6f && Math.abs(exitAt[2] - 1f) < 6f, "it must stand where the click was: "
                    + exitAt[0] + ", " + exitAt[2]);
            key(GLFW.GLFW_KEY_F5, 0);
        });
        after(60, () -> walkerTo(exitAt[0], exitAt[1] + 0.2f, exitAt[2]));
        after(5, () -> expect(program.play().game().game().context().scenes().inTransition(), "the picture must fade"));
        after(120, () -> arrived("WorksScene (map.works)"));
        picture("exit-taken", 5);
        int rounds = 2 * Integer.getInteger("ember.checks.rounds", 1);
        then(() -> heap = usedHeap());
        for (int i = 0; i < rounds; i++) {
            String there = i % 2 == 0 ? "YardScene (map.yard)" : "WorksScene (map.works)";
            then(() -> walkerTo(-5.2f, 0.3f, 1.2f));
            after(120, () -> arrived(there));
        }
        after(5, () -> {
            say("%d ways through the gates: heap %+d KB", rounds, usedHeap() - heap >> 10);
            expect("map.yard".equals(program.activeId()), "the scene must stay on its file");
            program.play().stop();
        });
        after(20, () -> program.host().inside(() -> {
            program.host().tools().selectObject("exit-works-1");
            program.host().tools().editorForCheck().goToTargetForCheck();
        }));
        after(40, () -> {
            List<String> selected = program.host().tools().editorForCheck().stateForCheck().selected();
            expect("map.works".equals(program.activeId()) && selected.equals(List.of("from-yard")),
                    "Go to the target must show the arrival: " + program.activeId() + " " + selected);
            program.commands().find("file.close").run().run();
        });
        after(30, () -> {
            for (int i = 0; i < 9 && program.openFile().steps() > stepsBefore; i++) {
                program.commands().find("edit.undo").run().run();
            }
        });
        after(10, () -> expect(!program.host().tools().objects().contains("exit-works-1"), "undo must take it away"));
    }

    private void walkerTo(float x, float y, float z) {
        program.play().inside(() -> {
            World world = playedWorld();
            world.get(world.findByName("walker"), dev.ember3d.ecs.Transform.class).teleport(x, y, z);
        });
    }

    /** The mouse goes to a place in the scene view and clicks. */
    private void clickAt(float x, float y) {
        after(3, () -> pointer(program.view().x + x, program.view().y + y, false));
        after(3, () -> pointer(program.view().x + x, program.view().y + y, true));
        after(3, () -> pointer(program.view().x + x, program.view().y + y, false));
    }

    /** At the spawn point beside the gate, where it stays. */
    private void arrived(String scene) {
        String line = GamePanel.line(program.play().scenes());
        World world = playedWorld();
        var at = world.get(world.findByName("walker"), dev.ember3d.ecs.Transform.class).position;
        expect(line.equals(scene) && Math.abs(at.x + 4f) < 0.3f && Math.abs(at.z - 1.2f) < 0.3f,
                "the player must arrive in " + scene + " at its gate, not " + line + " " + at);
    }

    /** The whole game on the real phone, from its first scene. */
    private void gameOnPhone() {
        then(() -> {
            program.choose(new Device(phone, phone, "", 0, Device.State.OFFLINE));
            program.watchDevices();
        });
        steps.add(new Step(() -> frames > 900 || program.deviceProblem() == null, () -> {
            expect(program.deviceProblem() == null, "the phone must be ready: " + program.deviceProblem());
            begin();
            program.commands().find("device.game").run().run();
        }));
        after(10, () -> { });
        steps.add(new Step(() -> !program.deviceRun().isBusy(), () -> {
            say("the game is on the device after %d ms: %s", millis(), program.deviceRun().error());
            expect(program.deviceRun().isRunning() && program.deviceRun().map() == null, "the game must run there");
        }));
        after(1500, () -> program.commands().find("device.stop").run().run());
        steps.add(new Step(() -> !program.deviceRun().isRunning(), () -> expect(program.deviceRun().error() == null,
                "Stop must end it: " + program.deviceRun().error())));
    }

    /** An unsaved crate goes to a phone: a pretended one, or with -Pphone=serial a real one. */
    private void onDevice() {
        String serial = phone.isEmpty() ? "fake1" : phone;
        then(() -> {
            stepsBefore = program.openFile().steps();
            program.host().inside(() -> program.host().tools().editorForCheck().fillForCheck("prefab.crate", 1));
        });
        after(10, () -> pointer(program.deviceArrow[0], program.deviceArrow[1], false));
        after(3, () -> pointer(program.deviceArrow[0], program.deviceArrow[1], true));
        after(3, () -> pointer(program.deviceArrow[0], program.deviceArrow[1], false));
        steps.add(new Step(() -> frames > 900 || program.devices().stream().anyMatch(d -> d.api() > 0), () -> { }));
        picture("device-list", 10);
        then(() -> {
            program.beforePanels = null;
            Device device = program.devices().stream().filter(d -> d.serial().equals(serial)).findFirst().orElseThrow();
            say("device %s, Android %s", device.name(), device.android());
            program.choose(device);
            expect(program.deviceProblem() == null, "the phone must be ready: " + program.deviceProblem());
            begin();
            program.commands().find("device.play").run().run();
        });
        picture("device-build", 20);
        steps.add(new Step(() -> !program.deviceRun().isBusy(), () -> {
            DeviceRun run = program.deviceRun();
            say("on the device after %d ms: %s %s", millis(), run.step(), run.error());
            expect(run.isRunning() && "map.yard".equals(run.map()), "the map must run there: " + run.error());
            expect(!program.openFile().unsaved() && !Arrays.equals(yard,
                    readBytes(assets().resolve("maps/yard.map.json"))), "the map must be saved first");
            expect(program.host() != null, "the scene must go on");
        }));
        after(phone.isEmpty() ? 60 : 1500, () -> ImGui.setWindowFocus("Log"));
        picture("device-running", 20);
        then(() -> {
            expect(program.deviceRun().isRunning(), "it must still run: " + program.deviceRun().error());
            program.commands().find("device.stop").run().run();
        });
        steps.add(new Step(() -> !program.deviceRun().isRunning(), () -> {
            expect(program.deviceRun().step() == DeviceRun.Step.ENDED, "Stop must end it: "
                    + program.deviceRun().error());
            for (int i = 0; i < 9 && program.openFile().steps() > stepsBefore; i++) {
                program.commands().find("edit.undo").run().run();
            }
            program.commands().find("file.save").run().run();
        }));
        after(20, () -> {
            expect(Arrays.equals(yard, readBytes(assets().resolve("maps/yard.map.json"))),
                    "undone and saved, the map must be as before");
            try {
                Files.write(assets().resolve("maps/yard.map.json"), yard);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            ImGui.setWindowFocus("Scene###scene");
        });
        after(20, () -> { });
    }

    private World playedWorld() {
        return program.play().game().game().context().scenes().currentWorld();
    }

    private String openText() {
        return new String(files108().get("maps/yard.map.json"), StandardCharsets.UTF_8);
    }

    private Map<String, byte[]> files108() {
        try {
            return PlayedFiles.of(assets(), "manifest.json", List.of(program.host().tools().document()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isDown(GameHost copy) {
        boolean[] out = new boolean[1];
        copy.inside(() -> out[0] = Gdx.input.isKeyPressed(com.badlogic.gdx.Input.Keys.W));
        return out[0];
    }

    private static void hold(boolean down, int key) {
        long window = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(window, null);
        GLFW.glfwSetKeyCallback(window, callback);
        callback.invoke(window, key, 0, down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Groups, copies and frees objects of the open map with the keys, and drags one in the hierarchy (F3-104). */
    private void hierarchy() {
        then(() -> {
            clipboard = Gdx.app.getClipboard().getContents();
            pointer(handleX(200), handleY(), false);
            key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
        });
        after(5, () -> key(GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_CONTROL));
        after(5, () -> {
            objects("Ctrl + G must make one group", 1);
            key(GLFW.GLFW_KEY_C, GLFW.GLFW_MOD_CONTROL);
        });
        after(5, () -> key(GLFW.GLFW_KEY_V, GLFW.GLFW_MOD_CONTROL));
        after(5, () -> {
            objects("Ctrl + V must add the group and all in it again", 2 + objectsBefore);
            Gdx.app.getClipboard().setContents(clipboard == null ? "" : clipboard);
        });
        picture("hierarchy", 20);
        after(3, () -> key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL));
        after(5, () -> {
            objects("Ctrl + Z must take the copies back", 1);
            key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
        });
        after(5, () -> objects("and the group", 0));
        // The third line dropped on the first: its child, and shown there.
        after(5, () -> line(0, 2, false));
        after(3, () -> line(0, 2, true));
        for (int i = 1; i <= 4; i++) {
            int step = i;
            after(3, () -> line(step * 3, 2, true));
        }
        after(3, () -> line(12, 0, true));
        picture("hierarchy-drag", 5);
        after(3, () -> line(12, 0, false));
        after(3, () -> ImGui.setWindowFocus("Object###editorObject"));
        picture("hierarchy-dropped", 10);
        after(3, () -> {
            objects("a drop must add nothing", 0);
            int steps = program.openFile().steps();
            expect(steps == 3, "a drop must be one step, there are " + steps);
        });
    }

    // ---- Prefabs with children (F3-105) ----

    private static final String CHILDREN = """
            ,
             "children": [
              { "name": "barrel", "position": [0, 0.8, 0], "scale": 0.7,
               "components": { "Model": { "asset": "model.barrel" } },
               "children": [
                { "name": "lamp", "position": [0, 2, 0],
                 "components": { "PointLight": { "range": 6, "intensity": 8 } } } ] } ]
            }
            """;

    private Path assets() {
        return repo.resolve("demos/demo-physics/core/assets");
    }

    private Path made() {
        return assets().resolve("prefabs/check-table.json");
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A table becomes a prefab, which gets children by hand; it is shown, changed, applied, unpacked, undone. */
    private void prefabs() {
        then(() -> program.host().inside(() -> {
            String refused = program.host().tools().makePrefabForCheck("check-no", List.of("table-3", "crate-4"));
            expect(refused != null && refused.contains("KINEMATIC") && !Files.exists(
                    assets().resolve("prefabs/check-no.json")), "bodies on children must be refused: " + refused);
            String why = program.host().tools().makePrefabForCheck("check-table", List.of("table-2"));
            expect(why == null, "a prefab of a table: " + why);
        }));
        after(120, () -> {
            String undo = program.commands().find("edit.undo").label();
            expect(undo.equals("Undo Make prefab.check-table of table-2"), "making must be the last step: " + undo);
            objects("a prefab of one object stands for it", 0);
            String text = read(made()).stripTrailing();
            expect(text.contains("\"RigidBody\"") && text.contains("model.table"), "the table's parts: " + text);
            try {
                Files.writeString(made(), text.substring(0, text.length() - 1).stripTrailing() + CHILDREN);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        after(120, () -> program.host().inside(() -> program.host().tools().overrideForCheck("table-2",
                "{ \"barrel/lamp.PointLight.range\": 9 }")));
        after(5, () -> ImGui.setWindowFocus("Object###editorObject"));
        picture("prefab-in-map", 10);
        then(() -> {
            before105 = read(made());
            program.commands().find("prefab.apply").run().run();
        });
        after(120, () -> {
            expect(read(made()).contains("\"range\": 9"), "the range must be in the prefab: " + read(made()));
            program.commands().find("edit.undo").run().run();
        });
        after(120, () -> {
            expect(read(made()).equals(before105), "undo must write the prefab back: " + read(made()));
            program.commands().find("edit.undo").run().run();   // the range
            program.commands().find("prefab.unpack").run().run();
        });
        after(10, () -> objects("the barrel and the lamp are objects now", 2));
        picture("prefab-unpacked", 5);
        then(() -> program.commands().find("edit.undo").run().run());
        after(5, () -> {
            objects("one undo must pack them again", 0);
            program.activate("prefab.check-table");
        });
        after(40, () -> program.host().inside(() -> {
            String part = program.host().tools().choosePartForCheck("barrel/lamp");
            say("the lamp of the open prefab: %s", part);
            expect(part.equals("barrel/lamp (0.0,2.2,0.0)"), "the lamp must be chosen, at its place: " + part);
        }));
        picture("prefab-tree", 10);
        then(() -> program.host().inside(() -> program.commands().find("edit.duplicate").run().run()));
        after(5, () -> {
            expect(program.openFile().steps() == 1, "a copy of a child is one step");
            program.commands().find("edit.undo").run().run();
            key(GLFW.GLFW_KEY_W, GLFW.GLFW_MOD_CONTROL);   // its tab goes, the map's stays
        });
        after(40, () -> expect("map.yard".equals(program.activeId()), "the map must show again"));
    }

    // ---- The asset browser (F3-106) ----

    private float worstFrame;

    /** A model is imported and put into a map by one drag; another gets a new name everywhere, and then its old one. */
    /** A folder of pictures becomes a material, which is shown on ball, cube and cloth (F3-160). */
    /** From the editor to the code (F3-168). No code editor starts: what it would have been told is written down. */
    private void code() {
        List<List<String>> started = new ArrayList<>();
        then(() -> {
            program.code().starter = started::add;
            try {
                Path stand = Files.writeString(out.resolve("Code.exe"), "");
                program.code().workspace().codeEditor = CodeEditor.of(stand);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        open("demo-fps-hd");
        steps.add(new Step(() -> program.host() != null && program.code().index() != null, () -> { }));
        steps.add(new Step(() -> frames >= 30 && program.activeId() != null, () ->
                program.activate("prefab.depot-player")));
        String health = "dev.ember3d.kit.common.Health";
        after(30, () -> {
            expect("prefab.depot-player".equals(program.activeId()), "the player must be open: " + program.activeId());
            begin();
            program.code().openClass(health);
        });
        steps.add(new Step(() -> !started.isEmpty(), () -> {
            say("Code: %s after %d ms", started.get(0), millis());
            expect(started.get(0).get(2).equals("--goto") && started.get(0).get(3)
                    .matches(".*[/\\\\]kit[/\\\\]common[/\\\\]Health\\.java:\\d+"), "Code: " + started.get(0));
            expect(program.code().note() != null && program.code().note().contains("kit-gameplay"),
                    "a kit's class must say so: " + program.code().note());
            started.clear();
            begin();
            program.code().showUses(health);
        }));
        steps.add(new Step(() -> !program.code().lines().isEmpty(), () -> {
            List<String> lines = program.code().lines();
            say("Uses: %d places after %d ms: %s", lines.size(), millis(), lines.subList(0, 5));
            for (String each : List.of("GAME Hud.java", "SHARED LevelPlay.java", "SHARED Pilot.java",
                    "ENGINE HealthSystem.java")) {
                expect(lines.stream().anyMatch(l -> l.startsWith(each)), each + " must be there: " + lines);
            }
        }));
        clickWindow(1350f, 441f);   // the header of Health
        picture("code-uses", 20);
        clickWindow(1303f, 471f);   // Code
        steps.add(new Step(() -> !started.isEmpty() || frames > 200, () -> {
            expect(started.size() == 1 && started.get(0).get(3).contains("Health.java:"), "the button Code: " + started);
            started.clear();
        }));
        then(() -> {
            String line = program.code().lines().stream().filter(l -> l.startsWith("SHARED LevelPlay")).findFirst()
                    .orElseThrow().substring("SHARED ".length());
            program.code().click(line);
            expect(started.size() == 1 && started.get(0).get(3).endsWith(line), "a click on " + line + ": " + started);
            started.clear();
            program.commands().find("file.code").run().run();
            expect(started.size() == 1 && started.get(0).get(3).endsWith("depot-player.json"), "the file: " + started);
            started.clear();
            program.commands().find("project.code").run().run();
            expect(started.size() == 1 && started.get(0).size() == 2, "the repository: " + started);
            started.clear();
            program.code().open(Path.of(System.getProperty("user.home"), ".gitconfig"), 1);
            program.code().open(repo.resolve("run-editor.bat"), 1);
            expect(started.isEmpty(), "nothing else may open: " + started);
            program.browser().program().showUses("prefab.shield");
        });
        after(20, () -> {
            say("Uses of prefab.shield: %s", program.code().lines());
            expect(program.code().lines().stream().anyMatch(l -> l.startsWith("SHARED")),
                    "code of fps-common must be there: " + program.code().lines());
            program.code().askForEditor();
        });
        picture("code-editor-question", 10);
        // What the panel costs with a long list, all groups open.
        long[] cost = new long[2];
        then(() -> program.code().showUses("dev.ember3d.ecs.Transform"));
        steps.add(new Step(() -> program.code().lines().size() > 100, () -> { }));
        after(10, () -> {   // Uses has come to the front by now
            program.inBuildPanel = () -> {
                long start = System.nanoTime();
                program.code().draw();
                cost[0] += System.nanoTime() - start;
                cost[1]++;
            };
            ImGui.setWindowFocus("Build");
        });
        after(120, () -> {
            program.inBuildPanel = null;
            say("the panel with %d places: %.3f ms a frame, %d frames", program.code().lines().size(),
                    cost[0] / 1e6 / Math.max(1, cost[1]), cost[1]);
            expect(cost[1] > 60, "the panel must have been drawn");
        });
        // The compiler's place, and that of a game's error.
        open("demo-physics");
        then(() -> {
            change("config.devMode = devMode;", "config.devMode = devMode");   // does not compile
            program.reload();
        });
        then(() -> {
            List<LogLinks.Link> links = program.links(null);
            expect(links.stream().anyMatch(l -> l.file().equals(source) && l.line() > 0),
                    "the compiler's line must be a link: " + links);
            links.stream().filter(l -> l.line() > 0).findFirst().ifPresent(program::follow);
            say("the compiler's place: %s", started);
            expect(started.size() == 1 && started.get(0).get(3).matches(".*PhysicsDemo\\.java:\\d+"), "a click: " + started);
        });
        picture("code-build-error", 20);
        fails("setup", "config.devMode = devMode;",
                "if (devMode) { throw new IllegalStateException(\"broken setup\"); }");
        then(() -> {
            List<LogLinks.Link> links = program.links(program.error());
            expect(links.size() == 1 && links.get(0).file().equals(source) && links.get(0).line() > 0,
                    "the game's error must be a link: " + program.error() + " " + links);
        });
        picture("code-game-error", 5);
        then(this::putBack);
    }

    private void codeOfProjects() {
        for (ProjectFile each : List.copyOf(projects.projects())) {
            if (each.id().startsWith("spike")) {
                continue;
            }
            open(each.id());
            steps.add(new Step(() -> frames >= 5 && program.code().index() != null, () -> {
                expect(program.host() != null, each.id() + " must run: " + program.error());
                if (program.host() == null) {
                    return;
                }
                List<String> without = new ArrayList<>();
                List<Class<?>> types = program.host().game().context().prefabs().registry().types();
                for (Class<?> type : types) {
                    if (program.code().problem(type.getName()) != null
                            || program.code().index().declaration(type.getName()).text().isEmpty()) {
                        without.add(type.getName());
                    }
                }
                say("%s: %d components, without code: %s", each.id(), types.size(), without);
                expect(without.isEmpty(), each.id() + ": no code for " + without);
            }));
        }
    }

    private void surfaces() {
        steps.add(new Step(() -> program.activeId() != null, () -> { }));
        after(30, () -> {
            Path folder = Path.of("build/checks-surface");
            Path from = Path.of("../demos/fps-common/core/assets/textures");
            try {
                java.nio.file.Files.createDirectories(folder);
                for (String[] name : new String[][] {{"brick_Color.jpg", "wall_basecolor.jpg"},
                    {"brick_NormalGL.png", "wall_normal_gl.png"}, {"brick_ORM.jpg", "wall_orm.jpg"}}) {
                    java.nio.file.Files.copy(from.resolve(name[0]), folder.resolve(name[1]),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            program.filesDropped(List.of(folder));
        });
        picture("surface-import", 5);
        then(() -> program.browser().importing().start(assets(), true));
        steps.add(new Step(() -> frames > 5 && !program.browser().importing().isRunning(), () -> {
            var made = program.browser().importing().result();
            expect(made != null && made.failed() == 0 && made.items().size() == 1
                    && "material.wall".equals(made.items().get(0).id()), "three pictures must become a material: "
                    + made);
        }));
        picture("surface-imported", 200);   // the folder is looked at every two seconds
        then(() -> {
            program.browser().importing().close();
            expect(program.host().tools().hasAsset("material.wall") && program.host().tools().hasAsset("tex.wall_orm"),
                    "the running game must know the material and its pictures");
            program.activate("material.wall");
        });
        after(20, () -> expect("material.wall".equals(program.activeId()), "it must open: " + program.activeId()));
        picture("surface-ball", 40);
        for (String shape : List.of("cube", "cloth")) {
            then(() -> program.host().inside(() -> program.host().tools().showMaterialOn("editor." + shape)));
            picture("surface-" + shape, 40);
        }
    }

    /** Simpler models from the asset browser, made by Blender (F3-159). */
    private void simplerModels() {
        steps.add(new Step(() -> program.activeId() != null, () -> { }));
        after(30, () -> {
            ImGui.setWindowFocus(AssetBrowser.NAME);
            program.browser().show("model.dummy");
            program.browser().askForDetail("model.dummy");
        });
        picture("simpler-models", 10);
        then(() -> program.browser().detail().start(assets()));
        steps.add(new Step(() -> frames > 5 && !program.browser().detail().isRunning(), () -> {
            var made = program.browser().detail().result();
            expect(made != null && made.size() == 2 && made.get(1).triangles() < made.get(0).triangles(),
                    "the simpler models: " + made + " " + program.browser().detail().problem());
        }));
        picture("simpler-models-made", 200);   // the folder is looked at every two seconds
        then(() -> {
            for (String id : List.of("model.dummy.middle", "model.dummy.far")) {
                expect(program.browser().index().get(id) != null && program.host().tools().hasAsset(id),
                        id + " must be known to the browser and the running game");
            }
        });
    }

    private void assetBrowser() {
        steps.add(new Step(() -> program.activeId() != null, () -> { }));
        after(10, () -> {
            ImGui.setWindowFocus(AssetBrowser.NAME);
            program.activate("map.yard");
            program.browser().show("model.dummy");   // only what is seen gets a picture
        });
        for (int i = 0; i < 90; i++) {   // the thumbnails are being made
            after(1, () -> worstFrame = Math.max(worstFrame, Gdx.graphics.getDeltaTime()));
        }
        then(() -> {
            AssetBrowser browser = program.browser();
            say("%d thumbnails after 90 frames, the longest of which took %.0f ms (opening the map included)",
                    browser.thumbnails().count(), worstFrame * 1000f);
            expect(browser.thumbnails().count() >= 5, "thumbnails: " + browser.thumbnails().count());
        });
        then(() -> {
            program.browser().show("model.table");
            program.host().inside(() -> program.host().tools().selectObject("table-2"));
        });
        picture("asset-browser", 60);
        then(() -> {
            program.filesDropped(List.of(repo.resolve("demos/demo-world/core/assets/models/Barrel_A.gltf")));
            program.browser().importing().set("checks", false);
        });
        picture("import", 5);
        then(() -> program.browser().importing().start(assets(), true));
        steps.add(new Step(() -> frames > 5 && !program.browser().importing().isRunning(), () -> {
            var result = program.browser().importing().result();
            expect(result != null && result.failed() == 0, "the import: " + result);
        }));
        picture("import-report", 60);
        after(120, () -> {   // the folder is looked at every two seconds
            String id = program.browser().importing().result().items().get(0).id();
            expect(program.browser().index().get(id) != null && program.host().tools().hasAsset(id),
                    id + " must be known to the browser and the running game");
            program.browser().show(id);
            program.browser().importing().close();
            objectsBefore = program.host().tools().objects().size();
        });
        after(10, () -> pointer(program.browser().chosenAt[0], program.browser().chosenAt[1], false));
        after(3, () -> pointer(program.browser().chosenAt[0], program.browser().chosenAt[1], true));
        for (int i = 1; i <= 4; i++) {
            int step = i;
            after(3, () -> pointer(program.browser().chosenAt[0] + 20f * step, program.browser().chosenAt[1] - 20f,
                    true));
        }
        after(3, () -> pointer(handleX(-90), handleY() + 60f, true));
        after(3, () -> pointer(handleX(-80), handleY() + 70f, true));
        picture("asset-dragged", 5);
        then(() -> pointer(handleX(-80), handleY() + 70f, false));
        after(5, () -> {
            program.beforePanels = null;
            int now = program.host().tools().objects().size();
            expect(now == objectsBefore + 1 && program.openFile().steps() == 1,
                    "one drag must put one object down: " + objectsBefore + " -> " + now);
            program.commands().find("edit.undo").run().run();
        });
        then(() -> {
            program.activate("prefab.crate");
            program.browser().show("model.table");
        });
        // The table goes onto the field of the crate's model, which is the first line under "Model".
        after(60, () -> pointer(1340f, 243f, false));
        after(3, () -> pointer(1340f, 243f, true));
        after(3, () -> pointer(1340f, 243f, false));
        after(5, () -> pointer(program.browser().chosenAt[0], program.browser().chosenAt[1], false));
        after(3, () -> pointer(program.browser().chosenAt[0], program.browser().chosenAt[1], true));
        after(3, () -> pointer(program.browser().chosenAt[0] + 40f, program.browser().chosenAt[1], true));
        after(3, () -> pointer(1340f, 303f, true));
        after(3, () -> pointer(1345f, 303f, true));
        picture("field-dragged", 3);
        then(() -> pointer(1345f, 303f, false));
        picture("field-dropped", 20);
        then(() -> {
            program.beforePanels = null;
            String undo = program.commands().find("edit.undo").label();
            expect(program.openFile().steps() == 1 && program.unsaved().equals(List.of("prefab.crate")),
                    "a model on its field must be one step: " + program.openFile().steps() + " " + undo);
            program.commands().find("edit.undo").run().run();
        });
        after(5, () -> program.commands().find("file.close").run().run());
        after(40, () -> expect("map.yard".equals(program.activeId()), "the map must be in front again"));
        after(5, () -> {
            objectsBefore = 0;
            expect(program.unsaved().isEmpty(), "undo must leave the map as its file is");
            begin();
            program.browser().askForName("model.table");
        });
        picture("rename", 5);
        then(() -> program.browser().rename("model.table", "check-desk"));
        after(60, () -> {
            say("renamed and loaded again after %d ms", millis());
            expect(program.error() == null && program.host().tools().hasAsset("model.check-desk")
                    && !program.host().tools().hasAsset("model.table"), "the game must know the new name");
            expect(read(assets().resolve("maps/yard.map.json")).contains("\"model.check-desk\"")
                    && !read(assets().resolve("maps/yard.map.json")).contains("\"model.table\""),
                    "the map must name it so");
            expect("map.yard".equals(program.activeId()) && program.host().tools().editing(),
                    "the map must be open again: " + program.activeId());
        });
        picture("renamed", 30);
        then(() -> program.browser().undoRename());
        after(60, () -> {
            for (Path file : List.of(assets().resolve("maps/yard.map.json"), assets().resolve("maps/works.map.json"))) {
                expect(Files.exists(file) && read(file).equals(new String(assetsBefore.get(file),
                        StandardCharsets.UTF_8)), "undo must bring back " + file);
            }
        });
        then(() -> program.commands().find("file.close").run().run());   // the next opening starts as the first did
        after(30, () -> {
            expect(program.tabs().ids().isEmpty(), "nothing may stay open: "
                    + program.tabs().ids());
            putAssetsBack();
            program.close();
        });
    }

    private String before105;   // the made prefab's file

    /** The pointer on a line of the hierarchy, which are counted from the first object. */
    private void line(int right, int number, boolean down) {
        String ini = ImGui.saveIniSettingsToMemory();
        String place = ini.substring(ini.indexOf("[Window][editorHierarchy]"));
        String[] at = place.substring(place.indexOf("Pos=") + 4).split("\\R", 2)[0].split(",");
        float above = ImGui.getFrameHeight() + ImGui.getStyle().getWindowPaddingY()   // the tab and the filter
                + ImGui.getFrameHeightWithSpacing();
        pointer(Float.parseFloat(at[0]) + 60f + right, Float.parseFloat(at[1]) + above
                + (number + 1.4f) * ImGui.getTextLineHeightWithSpacing(), down);   // the base is the first line
    }

    private void objects(String otherwise, int more) {
        int now = program.host().tools().objects().size();
        if (more == 1 && objectsBefore == 0) {
            objectsBefore = now - 1;
        }
        expect(now == objectsBefore + more, otherwise + ": " + now + " objects, " + objectsBefore + " before");
    }

    /** Opens the yard and makes one undoable change, through what the panels call. */
    private void openMapAndChange() {
        program.host().inside(() -> program.host().tools().openForCheck("map.yard"));
        KeptFile file = program.openFile();
        expect(file != null && file.steps() == 1 && file.unsaved(), "a map with one change must be open");
    }

    // ---- The pointer ----

    private float handleX(int right) {
        return program.view().x + program.view().width / 2f + right;
    }

    private float handleY() {
        return program.view().y + program.view().height / 2f;
    }

    /** Where ImGui sees the pointer from now on, in place of the real mouse. */
    private void pointer(float x, float y, boolean down) {
        program.beforePanels = () -> {
            ImGui.getIO().addMousePosEvent(x, y);
            ImGui.getIO().addMouseButtonEvent(0, down);
        };
    }

    /** Clicks in a panel, from the middle of its picture. */
    private void clickIn(EmbeddedTools.PanelView in, int right, int below) {
        int x = (int) (in.x + in.width / 2f + right);
        int y = (int) (in.y + in.height / 2f + below);
        pointer(x, y, false);
        List<Step> rest = new ArrayList<>(steps);
        steps.clear();
        after(4, () -> Gdx.input.getInputProcessor().mouseMoved(x, y));
        after(2, () -> {
            pointer(x, y, true);
            Gdx.input.getInputProcessor().touchDown(x, y, 0, 0);
        });
        after(3, () -> pointer(x, y, false));
        after(2, () -> Gdx.input.getInputProcessor().touchUp(x, y, 0, 0));
        steps.addAll(rest);
    }

    // ---- Steps ----

    private void next() {
        frames++;
        lastFrame = System.nanoTime();
        if (!steps.isEmpty() && !program.busy() && steps.peek().ready().getAsBoolean()) {
            Step step = steps.poll();
            frames = 0;
            try {
                step.action().run();
            } catch (RuntimeException e) {
                problems.add(e.toString());
                e.printStackTrace();
            }
        }
    }

    private void then(Runnable action) {
        after(2, action);
    }

    private void after(int count, Runnable action) {
        steps.add(new Step(() -> frames >= count, action));
    }

    private void picture(String name, int count) {
        after(count, () -> {
            Pixmap shot = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(),
                    Gdx.graphics.getBackBufferHeight());
            PixmapIO.writePNG(new FileHandle(out.resolve(name + ".png").toFile()), shot, -1, true);
            shot.dispose();
        });
    }

    private void change(String find, String replace) {
        if (!before.contains(find)) {
            throw new IllegalStateException("not in " + source + ": " + find);
        }
        write(before.replace(find, replace));
    }

    private void putBack() {
        write(before);
    }

    private void putAssetsBack() {
        try {
            for (Path file : files(assets())) {
                byte[] was = assetsBefore.get(file);
                if (was == null) {
                    Files.delete(file);   // made by these checks
                } else if (!Arrays.equals(was, Files.readAllBytes(file))) {
                    Files.write(file, was);
                }
            }
            for (var each : assetsBefore.entrySet()) {
                if (!Files.exists(each.getKey())) {
                    Files.write(each.getKey(), each.getValue());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> all = Files.walk(folder)) {
            return all.filter(Files::isRegularFile).toList();
        }
    }

    private void write(String text) {
        try {
            Files.writeString(source, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void expect(boolean condition, String otherwise) {
        if (!condition) {
            problems.add(otherwise);
            say("PROBLEM %s", otherwise);
        }
    }

    private void begin() {
        started = System.nanoTime();
    }

    private long millis() {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private static boolean gone(WeakReference<ClassLoader> classes) {
        for (int i = 0; i < 20 && classes != null && classes.get() != null; i++) {
            System.gc();
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return classes == null || classes.get() == null;
    }

    private static long usedHeap() {
        System.gc();
        System.gc();
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    private static void say(String format, Object... values) {
        System.out.println("CHECK " + String.format(Locale.ROOT, format, values));
    }
}
