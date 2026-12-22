package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.Log;
import dev.ember3d.core.LogLevel;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.devtools.internal.editor.KeptFile;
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
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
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
    private String before;
    private final Map<Path, byte[]> assetsBefore = new HashMap<>();
    private int frames;
    private long started;
    private volatile long lastFrame = System.nanoTime();
    private long heap;

    private EditorChecks() throws IOException {
        Files.createDirectories(out);
        for (String own : List.of("layout.ini", "workspace.json", "open-files.json", "keys.json")) {
            Files.deleteIfExists(out.resolve(own));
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
            if (checks.steps.isEmpty()) {
                checks.secondStart();
                EditorMain.open(checks.program, true);
            }
            if (checks.steps.isEmpty()) {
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
                    case 50 -> commands().find("game.edit").run().run();   // back to the game: writes the copies
                    case 60 -> Runtime.getRuntime().halt(7);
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
            for (String file : List.of("layout.ini", "workspace.json", "open-files.json", "keys.json")) {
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

    // ---- The script ----

    private void script() {
        picture("start-page", 20);
        for (ProjectFile p : List.copyOf(projects.projects())) {
            open(p.id());
            then(() -> {
                say("%s: first frame after %d ms", p.name(), millis());
                expect(program.error() == null && program.host() != null, p.name() + ": " + program.error());
            });
            picture(p.id(), 90);
        }
        open("demo-physics");
        assetBrowser();
        open("demo-physics");
        then(() -> program.host().inside(program.host().tools()::toggleEditor));
        after(10, () -> openMapAndChange());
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
        hierarchy();
        prefabs();
        then(() -> program.host().inside(() -> program.host().tools().playForCheck()));
        picture("map-played", 120);
        then(() -> {
            String scene = program.host().game().context().scenes().current().getClass().getSimpleName();
            say("playing the map runs %s", scene);
            expect(scene.equals("YardScene") && !program.host().tools().editing(), "the map must be played: " + scene);
        });
        // The map again, with one change, and its game's own Quit button in another project.
        open("demo-world");
        after(60, () -> click(0, 43));
        after(20, () -> {
            expect(program.host() != null && program.host().tools().editing(), "a click on Quit must reach the game");
            program.beforePanels = null;
        });
        open("demo-physics");
        then(() -> program.host().inside(program.host().tools()::toggleEditor));
        after(10, () -> openMapAndChange());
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
        fails("enter", "config.devMode = devMode;", "config.devMode = devMode; "
                + scene("throw new IllegalStateException(\"broken enter\");", ""));
        fails("update", "config.devMode = devMode;", "config.devMode = devMode; " + scene("",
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
        // Quit.
        then(() -> program.host().inside(() -> Gdx.app.exit()));
        after(20, () -> expect(program.host() != null && program.host().tools().editing(),
                "Quit must lead back to editing"));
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
            pointer(program.view().x + 165f, program.view().y - 45f, false);   // the second tab
        });
        after(5, () -> pointer(program.view().x + 165f, program.view().y - 45f, true));
        after(3, () -> pointer(program.view().x + 165f, program.view().y - 45f, false));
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
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> {
            expect(!isOn("scene.grid"), "G over the scene must hide the grid");
            key(GLFW.GLFW_KEY_F3, 0);
        });
        after(10, () -> {
            key(GLFW.GLFW_KEY_G, 0);
            type("gri");
        });
        picture("search", 10);
        then(() -> {
            expect(program.search().text().equals("gri"), "G in a text field is a letter: " + program.search().text());
            expect(!isOn("scene.grid"), "and nothing else");
            key(GLFW.GLFW_KEY_ENTER, 0);
        });
        after(10, () -> {
            expect(isOn("scene.grid"), "Enter in the search must run Grid");
            Log.get("editor").warn("map.yard, object \"" + object + "\": a line to click");
            program.follow(new LogLinks.Link(0, 0, "map.yard", object, null));
        });
        after(10, () -> expect(program.log().filtered(LogLevel.WARN, "has no object").isEmpty(),
                "the link must find " + object));
        picture("log-link", 5);
        then(() -> pointer(handleX(-5000), handleY(), false));   // over a panel, not the scene
        after(5, () -> key(GLFW.GLFW_KEY_G, 0));
        after(5, () -> {
            expect(isOn("scene.grid"), "G beside the scene must do nothing");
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
        if (modifiers == GLFW.GLFW_MOD_CONTROL) {
            callback.invoke(window, GLFW.GLFW_KEY_LEFT_CONTROL, 0, GLFW.GLFW_PRESS, modifiers);
        }
        callback.invoke(window, key, 0, GLFW.GLFW_PRESS, modifiers);
        List<Step> rest = new ArrayList<>(steps);
        steps.clear();
        after(2, () -> {
            callback.invoke(window, key, 0, GLFW.GLFW_RELEASE, modifiers);
            if (modifiers == GLFW.GLFW_MOD_CONTROL) {
                callback.invoke(window, GLFW.GLFW_KEY_LEFT_CONTROL, 0, GLFW.GLFW_RELEASE, 0);
            }
        });
        steps.addAll(rest);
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
    private void assetBrowser() {
        after(10, () -> {
            ImGui.setWindowFocus(AssetBrowser.NAME);
            program.activate("map.yard");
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
        after(60, () -> pointer(1340f, 207f, false));
        after(3, () -> pointer(1340f, 207f, true));
        after(3, () -> pointer(1340f, 207f, false));
        after(5, () -> pointer(program.browser().chosenAt[0], program.browser().chosenAt[1], false));
        after(3, () -> pointer(program.browser().chosenAt[0], program.browser().chosenAt[1], true));
        after(3, () -> pointer(program.browser().chosenAt[0] + 40f, program.browser().chosenAt[1], true));
        after(3, () -> pointer(1340f, 235f, true));
        after(3, () -> pointer(1345f, 235f, true));
        picture("field-dragged", 3);
        then(() -> pointer(1345f, 235f, false));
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
            if (program.host().tools().editing()) {
                program.host().inside(program.host().tools()::toggleEditor);
            }
        });
        after(30, () -> {
            expect(!program.host().tools().editing() && program.tabs().ids().isEmpty(), "nothing may stay open: "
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

    /** Clicks in the game, from the middle of its picture. */
    private void click(int right, int below) {
        int x = (int) handleX(right);
        int y = (int) handleY() + below;
        pointer(x, y, false);
        List<Step> rest = new ArrayList<>(steps);
        steps.clear();
        after(4, () -> Gdx.input.getInputProcessor().mouseMoved(x, y));
        after(2, () -> Gdx.input.getInputProcessor().touchDown(x, y, 0, 0));
        after(4, () -> Gdx.input.getInputProcessor().touchUp(x, y, 0, 0));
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
