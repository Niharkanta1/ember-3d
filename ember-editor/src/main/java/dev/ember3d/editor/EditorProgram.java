package dev.ember3d.editor;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import dev.ember3d.core.LogConfig;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.Icons;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Commands;
import dev.ember3d.devtools.internal.editor.GameValue;
import dev.ember3d.devtools.internal.editor.Key;
import dev.ember3d.devtools.internal.editor.Document;
import dev.ember3d.devtools.internal.editor.KeptFile;
import dev.ember3d.devtools.internal.editor.CollideSettings;
import dev.ember3d.devtools.internal.editor.GreyboxSettings;
import dev.ember3d.devtools.internal.editor.ObjectMarks;
import dev.ember3d.devtools.internal.editor.OpenFiles;
import dev.ember3d.devtools.internal.editor.OpenList;
import dev.ember3d.devtools.internal.editor.PlayedFiles;
import dev.ember3d.devtools.internal.editor.Recovery;
import dev.ember3d.devtools.internal.editor.UndoMemory;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImGuiListClipper;
import imgui.ImVec2;
import imgui.callback.ImListClipperCallback;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiPopupFlags;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiTabBarFlags;
import imgui.flag.ImGuiTabItemFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.internal.flag.ImGuiDockNodeFlags;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.lwjgl.glfw.GLFW;

/**
 * The editor's window (F3-102, ADR3-014): the start page, the open project's game in the Game panel, and around it the
 * dev tools and the map and prefab editor. An error in the project's code ends its game and nothing else; the open map
 * and its undo steps are kept here and given to the game loaded next.
 */
class EditorProgram extends ApplicationAdapter {

    static final String TITLE = "Ember3D Editor";
    private static final Log LOG = Log.get("editor");
    private static final String SCENE_PANEL = "Scene###scene";
    /** The Scene panel is drawn this often while the game runs and nothing is done in the scene (F3-108). */
    private static final float SCENE_SECONDS = 1f / 15f;
    /** A command of another menu would be reached by its key only; {@code MenusTest} looks for such. */
    static final List<String> MENUS = List.of("Project", "File", "Edit", "Transform", "Scene", "Greybox", "Tiles", "Terrain",
            "View", "Phone", "Game", "Window");
    private static final List<String> OPEN_AT_FIRST = List.of("Entities", "Inspector", "Time", "Assets", "Log",
            "Build", AssetBrowser.NAME);
    /** The toolbar's commands; null leaves a gap. */
    private static final List<String> TOOLBAR = Arrays.asList("file.save", "edit.undo", "edit.redo", null,
            "tool.move", "tool.rotate", "tool.scale", null, "scene.worldAxes", "scene.snap", "scene.grid",
            "scene.shapes", null, "game.play", "game.start");
    private static final Map<String, Icons> TOOLS = Map.ofEntries(Map.entry("file.save", Icons.SAVE),
            Map.entry("edit.undo", Icons.UNDO), Map.entry("edit.redo", Icons.REDO), Map.entry("tool.move", Icons.MOVE),
            Map.entry("tool.rotate", Icons.ROTATE), Map.entry("tool.scale", Icons.SCALE),
            Map.entry("scene.worldAxes", Icons.WORLD), Map.entry("scene.snap", Icons.SNAP),
            Map.entry("scene.grid", Icons.GRID), Map.entry("scene.shapes", Icons.SHAPES),
            Map.entry("game.play", Icons.PLAY), Map.entry("game.start", Icons.GAME));
    private static final int SAVE_FRAMES = 60;
    private static final String DEVICES = "devices";
    private static final String QUESTION = "Unsaved changes";
    private static final String NEW_GAME = "New game";
    private static final String FOUND = "Unsaved work was found";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm:ss", Locale.ENGLISH);
    private static final int GAME_COLOUR = 0xFF3C9BFF;    // orange: blue, green and red from the left
    private static final int SCENE_COLOUR = 0xFFE09050;   // blue

    private final Path repo;
    private final ProjectList projects;
    private final GradleRunner gradle;
    private final String openAtStart;
    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private final EmbeddedTools.PanelView view = new EmbeddedTools.PanelView(SCENE_PANEL);
    private final PlaySession play = new PlaySession();   // the copy that is played, beside the one in the scene
    private final GamePanel playPanel;
    private final SecondMap second = new SecondMap(r -> chosen = r, this::activate);   // beside the edited one
    private boolean secondWasShown;
    private boolean planWasShown;
    private boolean graphWasShown;
    private boolean timeWasShown;
    private boolean landWasShown;
    private boolean gameChosen;     // the Game panel was chosen after the Scene panel, and has the panels round it
    private boolean gameWasShown;
    private boolean gameWasChosen;  // in the last frame
    private int refocus;            // frames until the chosen panel has the keys, once the panels round it are there
    private float sceneAge;         // seconds since the scene was drawn
    private GameHost pressedIn;     // the copy whose picture a button went down on
    private GameValue taken;        // a value of the played game, until its map is open


    private ProjectFile project;    // the open one, whether its game runs or not
    private GameHost host;          // the copy of its game that is edited, while it runs
    private KeptFile kept;          // what was open when its game ended, until the next one has taken it
    private String error;           // why no game runs
    private boolean building;       // the open project
    private String creating;        // the folder name of the new game being made
    private WeakReference<ClassLoader> lastClasses;

    private final Workspace workspace;
    private final Commands commands = new Commands();
    private final Tabs tabs = new Tabs();
    private final LogLines log = new LogLines();
    private final LogPanel logPanel = new LogPanel(log);
    private final KeysPanel keysPanel;
    private final SearchBox search = new SearchBox();
    private final AssetBrowser browser;
    private final ImBoolean browserOpen;
    private final CodeTools code;
    private final ImBoolean usesOpen;
    private final DiskPanel disk;
    private final ExportPanel export;
    private final ImBoolean exportOpen;
    private int exportSaves;       // frames until the open files must be saved for it
    private Export.Target exportTarget;
    private Export.Target exporting;   // the one that Gradle builds now
    private final ImBoolean diskOpen;
    private int sceneDock;          // where the Scene panel is docked
    private int logDock;            // where the log is docked: a new panel goes beside it
    private boolean assetOver;      // an asset is held over the picture
    private final Look look = new Look(gl3);
    private final Map<String, String> failures = new HashMap<>();   // why a panel failed, by its name
    private SourceFiles sources;
    private Runnable chosen;        // a command from the search, for the next frame
    private String wanted;          // the file to show as soon as the editor is open
    private String wantedObject;    // and the object to select in it, or null
    private int wantedFrames;
    private String drawnTab;        // the tab that was in front when the tabs were drawn last
    private OpenList openList;      // of the open project
    private boolean openFirst;      // the project was just opened: the scene and a file in it are to show
    private boolean firstAsked;
    private int openInFront;        // frames until the Open panel comes to the front, once it is docked
    private Workspace.OpenIds remembered = Workspace.OpenIds.NONE;

    private final UndoMemory undoMemory = new UndoMemory();
    private Recovery recovery;      // of the open project
    private List<Recovery.Found> found = List.of();   // what a crash left, until the user has chosen
    private boolean foundNow;

    private Texture picture;
    private boolean layoutDone;
    private String below;           // which of the panels below was in front in the last frame, or null
    private String belowNext;       // the one to bring to the front when the next game has its panels
    private List<String> front = List.of();   // the panels that come to the front after toFront frames
    private List<String> sides = List.of();   // those in front at the sides when the game was chosen
    private int toFront;
    private String ownPanelOf;      // the file whose panel came to the front

    private String question;
    private List<String> questionFiles = List.of();
    private String saveProblem;
    private Runnable afterQuestion;
    private boolean askNow;
    private Runnable next;          // to do before the next frame, outside of ImGui's

    private boolean newGameAsked;
    private final ImString newName = new ImString(41);
    private final ImString newTitle = new ImString(61);
    private final ImString newPackage = new ImString(100);
    private DeviceWatch devices;    // null until somebody wants to know of devices
    private String deviceSerial;    // the chosen device of the open project, or null
    private String deviceName;      // its name when it was connected last
    private DeviceRun deviceRun;    // the last one, or null
    private int deviceSaves;        // frames that saving may still take before the build for it
    private boolean deviceBuild;    // Gradle builds for it
    private final ImBoolean buildOpen;
    private final ImBoolean logOpen;
    private final ImBoolean keysOpen;
    private final ImBoolean navOpen;
    private final NavPanel navPanel = new NavPanel(action -> chosen = () -> inGame(action));   // F3-117
    private int shownLines;

    /** Where a project's copies of unsaved files are; the scripted checks have their own place. */
    Function<ProjectFile, Path> recoveryDir = p -> p.folder().resolve("core/build/editor/recovery");
    /** The SDK's adb, or null; the scripted checks put one of their own here. */
    Adb adb;
    /** For the scripted checks: runs inside the Build panel. */
    Runnable inBuildPanel;
    /** For the scripted checks: where the arrow that opens the list of devices is. */
    final float[] deviceArrow = new float[2];
    /** For the scripted checks: moves ImGui's pointer. */
    Runnable beforePanels;

    /** @param openAtStart the folder name of a project to open at once, or null */
    EditorProgram(Path repo, ProjectList projects, Workspace workspace, String openAtStart) {
        this.repo = repo;
        this.workspace = workspace;
        this.projects = projects;
        logOpen = workspace.panels.of("Log", true);
        workspace.panels.of("Assets", true);
        buildOpen = workspace.panels.of("Build", true);
        keysOpen = workspace.panels.of("Keys", false);
        navOpen = workspace.panels.of(NavPanel.NAME, false);
        browserOpen = workspace.panels.of(AssetBrowser.NAME, true);
        browser = new AssetBrowser(new ForBrowser(), workspace);
        usesOpen = workspace.panels.of(CodeTools.NAME, false);
        diskOpen = workspace.panels.of(DiskPanel.NAME, false);
        export = new ExportPanel(repo, this::export);
        exportOpen = workspace.panels.of(ExportPanel.NAME, false);
        code = new CodeTools(repo, workspace, new ForCode());
        addCommands();
        playPanel = new GamePanel(play, commands, r -> chosen = r, this::activate, this::tooltip,
                this::problemText);
        keysPanel = new KeysPanel(commands, workspace.keys);
        this.gradle = new GradleRunner(repo);
        disk = new DiskPanel(repo, workspace, gradle::isRunning);
        this.openAtStart = openAtStart;
        adb = Adb.find(repo, System.getenv());
        view.width = 960f;   // until the panel has been laid out
        view.height = 600f;
    }

    @Override
    public void create() {
        LogConfig.addSink(log);
        workspace.keys.readInto(commands);
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);   // the program reads and writes it, to notice a broken one
        String layout = workspace.layout.read();
        if (layout != null) {
            ImGui.loadIniSettingsFromMemory(layout);
            layoutDone = true;
        }
        io.setConfigErrorRecoveryEnableAssert(false);   // a panel that failed halfway is closed by ImGui
        io.setConfigErrorRecoveryEnableTooltip(false);
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
        io.setConfigWindowsMoveFromTitleBarOnly(true);   // a drag in the picture must not move the panel
        glfw.init(((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle(), true);
        gl3.init("#version 150");
        Gdx.input.setInputProcessor(new ToGame());
        if (openAtStart != null) {
            ProjectFile found = projects.find(openAtStart);
            if (found == null) {
                error = "There is no project \"" + openAtStart + "\" in games/ or demos/";
            } else {
                open(found);
            }
        }
    }

    // ---- Projects ----

    /** Opens a project in place of the open one, whose changes must be saved or given up already. */
    void open(ProjectFile next) {
        close();
        project = next;
        error = null;
        LOG.info("Opening " + next.name());
        sources = new SourceFiles(next.assets(), sourceRoots(next, List.of()));
        browser.open(next);
        openList = workspace.openList(next.folder());
        deviceSerial = workspace.device(next.folder());
        deviceName = null;
        if (deviceSerial != null) {
            watchDevices();
        }
        remembered = workspace.files(next.folder());
        remembered.ids().forEach(tabs::of);
        recovery = new Recovery(recoveryDir.apply(next));
        found = recovery.found();
        foundNow = !found.isEmpty();
        openFirst = !foundNow;
        projects.opened(next);
        buildOrLoad();
    }

    /** Shows the scene of a project that was just opened, with the file it had or its start map (F3-125). */
    private void followOpenFirst() {
        EmbeddedTools tools = host.tools();
        if (!tools.editing()) {
            if (!firstAsked) {
                firstAsked = true;
                tools.startEditing();
            }
            return;
        }
        openFirst = false;
        String first = remembered.active() != null && tools.hasAsset(remembered.active()) ? remembered.active()
                : project.startMap() != null && tools.canOpen(project.startMap()) ? project.startMap()
                : tools.firstMap();
        if (project.startMap() != null && !tools.canOpen(project.startMap())) {
            LOG.warn(project.folder().resolve(ProjectFile.NAME) + ": the game has no map \"" + project.startMap()
                    + "\" (startMap)");
        }
        if (first != null) {
            want(first, null);
        } else {
            openInFront = 3;
        }
    }

    /** Opens what a crash left, unsaved, or removes it. */
    void answerFound(boolean restore) {
        String first = null;
        for (Recovery.Found each : restore ? found : List.<Recovery.Found>of()) {
            try {
                KeptFile file = recovery.restore(each);
                file.document().share(undoMemory);
                tabs.of(each.id()).kept = file;
                first = first == null ? each.id() : first;
            } catch (IOException e) {
                LOG.error("Not restored: " + each.id(), e);
            }
        }
        if (!restore) {
            recovery.clear();
        }
        found = List.of();
        if (first != null) {
            LOG.info("Restored from before the crash: " + String.join(", ", unsaved()));
            want(first, null);
        } else {
            openFirst = true;
        }
    }

    /** What a crash left of the open project, until it is answered. */
    List<Recovery.Found> found() {
        return found;
    }

    /** Takes over changed code: builds, and only then ends the running game and loads it again. */
    void reload() {
        if (project != null && !gradle.isRunning()) {
            buildOrLoad();
        }
    }

    private void buildOrLoad() {
        if (ClasspathFile.isCurrent(project.classpathFile())) {
            load();
        } else {
            building = true;
            shownLines = 0;
            gradle.start(project.core() + ":editorProject");
        }
    }

    /** Ends the game, if one runs, and starts it from the classes that are built now. */
    private void load() {
        endGame();
        error = null;
        readCode();
        long start = System.nanoTime();
        GameHost started = new GameHost(project, project.sceneSaves(), (int) view.width, (int) view.height);
        started.left = (int) view.x;
        started.top = (int) view.y;
        try {
            started.open(ClasspathFile.read(project.classpathFile()), null, view, workspace.panels, new ToTabs(),
                    (its, config) -> config.firstScene = EmptyScene::new);
            started.tools().startEditing();
            if (kept != null) {
                kept.setEditing(true);
                started.inside(() -> started.tools().restore(kept));
                kept = null;
            }
            host = started;
            second.startAgain(host);
            if (belowNext != null) {
                toFront(List.of(belowNext));
                belowNext = null;
            }
            LOG.info(project.name() + " runs after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        } catch (Exception | LinkageError problem) {
            lastClasses = started.close();
            failed(problem);
        }
    }

    /** Looks again for the Java files the project is made of, which its build has written down (F3-168). */
    private void readCode() {
        List<Path> shared = List.of();
        try {
            shared = ClasspathFile.read(project.classpathFile()).sources().stream().filter(Files::isDirectory).toList();
        } catch (IOException e) {
            LOG.debug("No sources of other modules: " + e.getMessage());   // loading the game says what is wrong
        }
        sources = new SourceFiles(project.assets(), sourceRoots(project, shared));
        browser.sources(shared);
        code.open(project, shared);
    }

    /** Ends the game and keeps what was open in it. */
    private void endGame() {
        play.stop();   // its classes are the other copy's
        second.pause();
        if (host == null) {
            return;
        }
        try {
            String shown = host.tools().openId();
            host.inside(() -> kept = host.tools().keep());
            if (kept.id() == null && kept.editing() && shown != null && wanted == null) {
                want(shown, null);   // a model: it is read again
            }
            kept.forgetGame();
            tabs.all().stream().filter(t -> t.kept != null).forEach(t -> t.kept.forgetGame());
        } catch (RuntimeException | LinkageError e) {
            LOG.error("The open file could not be kept", e);
        }
        navPanel.clear();
        lastClasses = host.close();
        host = null;
        pressedIn = null;
        belowNext = below != null ? below : belowNext;   // the next game's panels must not come in front of it
    }

    /** An exception out of the project's code. */
    private void failed(Throwable problem) {
        LOG.error(project.name() + " failed", problem);
        error = GameHost.describe(problem, project.id());
        endGame();
    }

    /** Back to the start page. What is not saved is lost. */
    void close() {
        rememberFiles();
        endGame();
        play.clear();
        second.close();
        if (deviceRun != null) {   // the app goes on; only its log ends here
            deviceRun.cancel();
            deviceRun = null;
        }
        taken = null;
        if (recovery != null) {
            if (found.isEmpty()) {   // else the user has not chosen yet, and is asked again
                recovery.clear();
            }
            recovery.close();
            recovery = null;
        }
        found = List.of();
        openList = null;
        openFirst = false;
        firstAsked = false;
        browser.close();
        code.close();
        export.clear();
        tabs.clear();
        wanted = null;
        sources = null;
        kept = null;
        project = null;
        building = false;
        error = null;
    }

    /** The open files with changes that are not saved. */
    List<String> unsaved() {
        String active = activeId();
        boolean changed = host != null ? host.tools().unsaved() : kept != null && kept.unsaved();
        return tabs.ids().stream().filter(id -> id.equals(active) ? changed
                : tabs.find(id).kept != null && tabs.find(id).kept.unsaved()).toList();
    }

    private List<Document<?>> unsavedDocuments() {
        String active = activeId();
        List<Document<?>> out = new ArrayList<>();
        for (Tabs.Tab tab : tabs.all()) {
            Document<?> document = !tab.id.equals(active) ? tab.kept == null ? null : tab.kept.document()
                    : host != null ? host.tools().document() : kept.document();
            if (document != null && document.unsaved()) {
                out.add(document);
            }
        }
        return out;
    }

    /** Writes the copies for after a crash now, and waits for them. */
    void writeRecovery() {
        if (recovery != null && found.isEmpty()) {
            recovery.write(unsavedDocuments());
            recovery.await();
        }
    }

    /** The file that is shown, whether a game runs or not; null for none. */
    String activeId() {
        return host != null ? host.tools().openId() : kept == null ? null : kept.id();
    }

    /** The open map or prefab, whether a game runs or not; null for none. */
    KeptFile openFile() {
        if (host == null) {
            return kept;
        }
        KeptFile[] out = new KeptFile[1];
        host.inside(() -> out[0] = host.tools().keep());
        return out[0].id() == null ? null : out[0];
    }

    /** Does something that ends the open project, after asking about changes that are not saved. */
    private void whenSaved(Runnable action) {
        whenSaved(unsaved(), action);
    }

    private void whenSaved(List<String> files, Runnable action) {
        if (files.isEmpty()) {
            next = action;
            return;
        }
        question = String.join(", ", files) + (files.size() == 1 ? " has" : " have")
                + " changes that are not saved.";
        questionFiles = files;
        saveProblem = null;
        afterQuestion = action;
        askNow = true;
    }

    /** The window's cross was clicked. Returns whether the window may close now. */
    boolean closeRequested() {
        if (unsaved().isEmpty()) {
            return true;
        }
        whenSaved(() -> Gdx.app.exit());
        return false;
    }

    // ---- The frame ----

    @Override
    public void render() {
        if (next != null) {
            Runnable action = next;
            next = null;
            action.run();
        }
        followGradle();
        buildForDevice();
        buildForExport();
        if (recovery != null && found.isEmpty()) {
            recovery.follow(unsavedDocuments());
        }
        shareInput();
        if (host != null && sceneIsDue()) {
            try {
                host.render();
                picture = host.copyPicture(picture);
            } catch (RuntimeException | LinkageError | StackOverflowError problem) {
                failed(problem);
            }
        }
        second.render();
        if (play.render()) {
            inGame(() -> host.tools().gameCamera(play.game().game().context().renderer().camera()));
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        look.follow(workspace.scale, workspace.theme, workspace.systemLetters);
        if (Gdx.input.isKeyJustPressed(Input.Keys.TAB) && ImGui.getIO().getKeyCtrl()) {
            ImGui.getIO().clearEventsQueue();   // Ctrl + Tab is for the files, not for ImGui's own list of windows
        }
        gl3.newFrame();
        glfw.newFrame();
        if (beforePanels != null) {
            beforePanels.run();
        }
        ImGui.newFrame();
        panels();
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
        if (ImGui.getIO().getWantSaveIniSettings()) {
            ImGui.getIO().setWantSaveIniSettings(false);
            workspace.layout.write(ImGui.saveIniSettingsToMemory());
        }
        workspace.saveChanges();
    }

    private void followGradle() {
        Boolean result = gradle.poll();
        if (result == null) {
            return;
        }
        if (exporting != null) {
            exporting = null;
            export.built(result, gradle.lines());
        } else if (deviceBuild) {
            deviceBuild = false;
            if (deviceRun != null) {
                deviceRun.built(result);
            }
        } else if (creating != null) {
            projects.refresh();
            ProjectFile made = result ? projects.find(creating) : null;
            creating = null;
            if (made != null) {
                whenSaved(() -> open(made));
            }
        } else if (building) {
            building = false;
            if (result) {
                load();
            } else {
                buildOpen.set(true);
                toFront(List.of("Build"));   // its lines are links to the mistakes
                error = "The build failed; the Build panel says why."
                        + (host == null ? "" : " The game goes on with its last classes.");
            }
        }
    }

    /** Whether the scene is drawn in this frame: always, but not so often while only the game is looked at. */
    private boolean sceneIsDue() {
        sceneAge += Gdx.graphics.getDeltaTime();
        boolean busy = !play.isRunning() || view.hovered || view.focused || wanted != null || taken != null
                || pressedIn == host || ImGui.isAnyItemActive() || host.tools().takesKeys();
        if (busy || sceneAge >= SCENE_SECONDS) {
            sceneAge = 0f;
            return true;
        }
        return false;
    }

    /** Which copy sees the keyboard and the mouse now. */
    private void shareInput() {
        GameHost game = play.game();
        if (host != null) {
            host.keys(!play.view.focused && !second.view.focused);
            host.pointer = (game == null || pressedIn != game && !game.holdsCursor())
                    && (second.host() == null || pressedIn != second.host());
        }
        if (second.host() != null) {
            second.host().keys(second.view.focused);
            second.host().pointer = pressedIn == second.host() || pressedIn == null && second.view.hovered;
        }
        if (game != null) {
            game.keys(play.view.focused && !ImGui.getIO().getWantTextInput());
            game.pointer = pressedIn == game || pressedIn == null && play.view.hovered;
            if (game.holdsCursor()) {   // the panels must not see where a mouse without a pointer would be
                ImGui.getIO().addConfigFlags(ImGuiConfigFlags.NoMouse);
                return;
            }
        }
        ImGui.getIO().removeConfigFlags(ImGuiConfigFlags.NoMouse);
    }

    private void panels() {
        browser.follow();
        code.follow();
        menuBar();
        if (play.isShown() && !gameWasShown) {
            // before the panels: one that is moved between them is no longer where it began
            placeBeside(play.view.window);
        }
        if (second.isShown() && !secondWasShown) {
            placeBeside(second.view.window);
        }
        secondWasShown = second.isShown();
        boolean plan = host != null && host.tools().editing() && host.tools().showsDungeon();
        if (plan && !planWasShown) {
            placeBeside("Plan###editorPlan");
        }
        planWasShown = plan;
        boolean graph = host != null && host.tools().editing() && host.tools().showsGraph();
        if (graph && !graphWasShown) {
            placeBeside("Graph###editorGraph");
        }
        graphWasShown = graph;
        boolean time = host != null && host.tools().editing() && host.tools().showsEffect();
        if (time && !timeWasShown) {
            placeWithLog("Time line###editorTimeline");
            toFront(List.of("Time line###editorTimeline"));
        }
        timeWasShown = time;
        boolean land = host != null && host.tools().editing() && host.tools().pieceShown() != null;
        if (land && !landWasShown) {
            placeWith("Land###editorLand", "editorHierarchy");
        }
        landWasShown = land;
        dockSpace();
        followWanted();
        runCommand();
        scenePanel();
        playedPanel();
        if (second.isShown()) {
            second.draw(host == null ? List.of() : maps());
        }
        below = null;
        panel("Log", logOpen, () -> {
            below = "Log";
            logDock = ImGui.getWindowDockID();
            logPanel.draw(names, this::follow);
        });
        if (logDock != 0) {
            ImGui.setNextWindowDockID(logDock, ImGuiCond.FirstUseEver);
        }
        panel(AssetBrowser.NAME, browserOpen, () -> {
            below = AssetBrowser.NAME;
            browser.draw();
        });
        browser.drawImport();
        if (logDock != 0) {
            ImGui.setNextWindowDockID(logDock, ImGuiCond.FirstUseEver);
        }
        panel(CodeTools.NAME, usesOpen, () -> {
            below = CodeTools.NAME;
            code.draw();
        });
        panel("Build", buildOpen, () -> {
            below = "Build";
            buildLines();
        });
        disk.follow(diskOpen.get());
        ImGui.setNextWindowSize(46f * ImGui.getFontSize(), 22f * ImGui.getFontSize(), ImGuiCond.FirstUseEver);
        panel(DiskPanel.NAME, diskOpen, disk::draw);
        ImGui.setNextWindowSize(34f * ImGui.getFontSize(), 32f * ImGui.getFontSize(), ImGuiCond.FirstUseEver);
        panel(ExportPanel.NAME, exportOpen, () -> export.draw(project, unsaved().size(), gradle.isRunning()));
        keysPanel.follow(keysOpen.get());
        panel("Keys", keysOpen, keysPanel::draw);
        if (host != null) {
            inGame(() -> navPanel.follow(host, project.assets(), navOpen.get()));
            ImGui.setNextWindowSize(360f, 520f, ImGuiCond.FirstUseEver);
            panel(NavPanel.NAME, navOpen, () -> inGame(navPanel::draw));
        }
        if (host != null && gameChosen) {
            inGame(() -> host.tools().drawScene());
            play.inside(() -> play.game().tools().draw());
        } else if (host != null) {
            inGame(() -> host.tools().draw());
        }
        if (refocus > 0) {   // panels that have just appeared take the keys
            refocus--;
            ImGui.setWindowFocus(gameChosen ? play.view.window : view.window);
        }
        followTabs();
        Runnable found = search.draw(commands, () -> host == null ? List.of() : host.tools().openable(),
                () -> host == null ? List.of() : host.tools().objects(), this::activate, this::selectObject);
        chosen = found != null ? found : chosen;
        question();
        foundQuestion();
        newGame();
        code.drawQuestion();
    }

    /** For the scripted checks. */
    NavPanel navPanel() {
        return navPanel;
    }

    /** Calls the game's tools; an exception ends the game. */
    private void inGame(Runnable call) {
        try {
            host.inside(call);
        } catch (RuntimeException | LinkageError problem) {
            failed(problem);
        }
    }

    /** Draws an open panel of the program. One that fails shows why, and the others go on. */
    private void panel(String name, ImBoolean open, Runnable content) {
        if (!open.get()) {
            failures.remove(name);
            return;
        }
        if (ImGui.begin(name, open)) {
            String failure = failures.get(name);
            if (failure != null) {
                ImGui.textWrapped("This panel failed: " + failure);
                if (ImGui.button("Try again")) {
                    failures.remove(name);
                }
            } else {
                try {
                    content.run();
                } catch (RuntimeException e) {
                    LOG.error("The panel " + name + " failed", e);
                    failures.put(name, e.toString());
                }
            }
        }
        ImGui.end();
    }

    // ---- Commands ----

    private void addCommands() {
        BooleanSupplier always = () -> true;
        BooleanSupplier noBuild = () -> !gradle.isRunning();
        BooleanSupplier hasProject = () -> project != null;
        Command.Context typing = Command.Context.TYPING;
        Command.Context panels = Command.Context.PANELS;
        command("project.new", "Project", "New game...", "Makes a new game in games/ and opens it", null, panels,
                noBuild, () -> newGameAsked = true);
        command("project.reload", "Project", "Reload changed code",
                "Builds the project and starts its game again; open files stay", Key.ctrl(Input.Keys.R),
                Command.Context.EVERYWHERE, () -> project != null && !gradle.isRunning(), () -> next = this::reload);
        command("project.code", "Project", "Open code", "Opens the repository in your code editor", null, panels, always,
                code::openRepository);
        command("project.codeEditor", "Project", "Code editor...", "Chooses the program that code opens in", null,
                panels, always, code::askForEditor);
        command("project.export", "Project", "Export...", "Makes a program or phone app of the game for players", null, panels,
                hasProject, () -> exportOpen.set(true));
        command("project.close", "Project", "Close project", "Back to the list of games and demos", null, panels,
                hasProject, () -> whenSaved(this::close));
        command("project.exit", "Project", "Exit", "Closes the editor", null, panels, always,
                () -> whenSaved(() -> Gdx.app.exit()));
        command("file.import", "File", "Import...", "Brings models, pictures and sounds into the project's assets",
                null, panels, () -> project != null && !browser.importing().isRunning(), browser::chooseFiles);
        command("file.saveAll", "File", "Save all", "Writes every open file with changes",
                Key.ctrlShift(Input.Keys.S), typing, () -> !unsaved().isEmpty(), this::saveAll);
        command("file.code", "File", "Open in code editor", "Opens the file of the tab in front as text", null, panels,
                () -> activeId() != null && isText(activeId()), () -> openText(activeId()));
        command("file.close", "File", "Close file", "Closes the tab in front", Key.ctrl(Input.Keys.W), typing,
                () -> activeId() != null, () -> closeTab(activeId()));
        command("file.next", "File", "Next file", "Shows the next tab", Key.ctrl(Input.Keys.TAB), typing,
                () -> tabs.next(activeId(), 1) != null, () -> activate(tabs.next(activeId(), 1)));
        command("file.previous", "File", "Previous file", "Shows the tab before", Key.ctrlShift(Input.Keys.TAB),
                typing, () -> tabs.next(activeId(), -1) != null, () -> activate(tabs.next(activeId(), -1)));
        command("edit.search", "Edit", "Search...", "Finds commands, assets and objects by name",
                Key.of(Input.Keys.F3), typing, always, search::open);
        for (Command c : EmbeddedTools.commands(() -> host == null ? null : host.tools(), workspace.panels)) {
            commands.add(c.id().startsWith("panel.") ? c : c.through(this::inGame));
        }
        addPlayCommands();
        for (String name : List.of("Log", "Build", "Keys", AssetBrowser.NAME, CodeTools.NAME, NavPanel.NAME,
                DiskPanel.NAME, ExportPanel.NAME)) {
            ImBoolean open = workspace.panels.of(name, true);
            commands.add(new Command("panel." + name.toLowerCase(Locale.ROOT).replace(' ', '-'), "Window", name,
                    "Opens or closes the panel " + name, List.of(), panels, always, open::get,
                    () -> open.set(!open.get())));
        }
        command("window.larger", "Window", "Larger text", "Up to 200%", Key.ctrl(Input.Keys.EQUALS), typing,
                () -> workspace.scale < Workspace.MOST_SCALE, () -> workspace.scale(workspace.scale + 10));
        command("window.smaller", "Window", "Smaller text", "Down to 80%", Key.ctrl(Input.Keys.MINUS), typing,
                () -> workspace.scale > Workspace.LEAST_SCALE, () -> workspace.scale(workspace.scale - 10));
        command("window.standardSize", "Window", "Standard text size", "The size that the display asks for",
                Key.ctrl(Input.Keys.NUM_0), typing, always, () -> workspace.scale(100));
        for (Theme theme : Theme.ALL) {
            commands.add(new Command("theme." + theme.id(), "Window", theme.name() + " theme",
                    "Gives the whole editor these colours", List.of(), panels, always,
                    () -> workspace.theme.equals(theme.id()), () -> workspace.theme = theme.id()));
        }
        commands.add(new Command("window.systemLetters", "Window", "Letters of the system",
                "Off: the narrow letters of before", List.of(), panels, always, () -> workspace.systemLetters,
                () -> workspace.systemLetters = !workspace.systemLetters));
        command("window.resetLayout", "Window", "Reset layout", "Puts every panel back to where it was at first", null,
                panels, always, () -> {
                    layoutDone = false;
                    workspace.panels.all().forEach((name, open) -> open.set(OPEN_AT_FIRST.contains(name)));
                });
    }

    private void command(String id, String menu, String name, String tooltip, Key key, Command.Context context,
            BooleanSupplier allowed, Runnable run) {
        commands.add(new Command(id, menu, name, tooltip, key == null ? List.of() : List.of(key), context, allowed,
                null, run));
    }

    /** What the search chose, or what a key means now. */
    private void runCommand() {
        Runnable now = chosen;
        chosen = null;
        boolean busy = host != null && host.tools().takesKeys() || question != null || !found.isEmpty()
                || keysPanel.isChoosing()
                || ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId | ImGuiPopupFlags.AnyPopupLevel);
        if (now == null && !busy && second.view.focused && !ImGui.getIO().getWantTextInput()) {
            second.keys(commands);
        }
        if (now == null && !busy) {
            Command pressed = commands.pressed(Key::justPressed, this::isActive);
            now = pressed == null ? null : pressed.run();
        }
        if (now != null) {
            now.run();
        }
    }

    private boolean isActive(Command.Context context) {
        boolean editing = host != null && host.tools().editing();
        boolean gameHasKeys = play.view.focused || second.view.focused;
        return switch (context) {
            case EVERYWHERE -> true;
            case TYPING -> !gameHasKeys;
            case PANELS -> !gameHasKeys && !ImGui.getIO().getWantTextInput();
            case SCENE, TILES, TERRAIN, SHAPE -> editing && view.hovered && !gameHasKeys && !ImGui.getIO().getWantTextInput();
        };
    }

    // ---- Open files ----

    /** The editor in the game asks for other files, and hands over the one it leaves. */
    private final class ToTabs implements OpenFiles {
        @Override
        public void open(String id) {
            activate(id);
        }

        @Override
        public void open(String id, String object) {
            want(id, object);
        }

        @Override
        public void leaving(KeptFile file) {
            tabs.of(file.id()).kept = file;
        }

        @Override
        public boolean hasUnsaved(String id) {
            return unsaved().contains(id);
        }

        @Override
        public JsonValue changed(String id) {
            Tabs.Tab tab = id == null || id.equals(activeId()) ? null : tabs.find(id);
            return tab == null || tab.kept == null ? null : tab.kept.changed();
        }

        @Override
        public Document<?> document(String id) {
            Tabs.Tab tab = id == null || id.equals(activeId()) ? null : tabs.find(id);
            return tab == null || tab.kept == null ? null : tab.kept.document();
        }

        @Override
        public void chooseFile(String title, String save, List<String> endings, Consumer<Path> then) {
            browser.chooseFile(title, save, endings, then);
        }

        @Override
        public ObjectMarks marks(String id) {
            return workspace.marks(project.folder(), id);
        }

        @Override
        public void keepMarks(String id, ObjectMarks marks) {
            workspace.marks(project.folder(), id, marks);
        }

        @Override
        public CollideSettings collide() {
            return workspace.collide;
        }

        @Override
        public GreyboxSettings greybox() {
            return workspace.greybox;
        }

        @Override
        public boolean picture(String id, float size) {
            return browser.picture(id, size);
        }

        @Override
        public OpenList openList() {
            return openList;
        }

        @Override
        public String startMap() {
            return project.startMap();
        }

        @Override
        public void setStartMap(String id) {
            EditorProgram.this.setStartMap(id);
        }

        @Override
        public boolean isText(String id) {
            return EditorProgram.this.isText(id);
        }

        @Override
        public void openInCodeEditor(String id) {
            openText(id);
        }

        @Override
        public String codeProblem(String className) {
            return code.problem(className);
        }

        @Override
        public void openCode(String className) {
            code.openClass(className);
        }

        @Override
        public void showUses(String className) {
            code.showUses(className);
        }

        @Override
        public UndoMemory undoMemory() {
            return undoMemory;
        }
    }

    // ---- Code (F3-168) ----

    private final class ForCode implements CodeTools.Program {
        @Override
        public void openAsset(String id) {
            if (host != null && host.tools().canOpen(id)) {
                activate(id);
            } else {
                openText(id);
            }
        }

        @Override
        public void showUses() {
            usesOpen.set(true);
            toFront(List.of(CodeTools.NAME));
        }

        @Override
        public void chooseProgram(Consumer<Path> then) {
            browser.chooseFile("Choose a code editor", null, List.of("exe"), then);
        }
    }

    CodeTools code() {
        return code;
    }

    /** For the scripted checks: the files that the Build panel's lines, or this text, can open. */
    List<LogLinks.Link> links(String text) {
        List<String> lines = text == null ? gradle.lines() : List.of(text.split("\n"));
        return lines.stream().flatMap(l -> LogLinks.find(l, names).stream()).filter(l -> l.file() != null).toList();
    }

    private boolean isText(String id) {
        return SourceFiles.isText(fileOf(id));
    }

    private void openText(String id) {
        code.open(fileOf(id), 0);
    }

    /** Why something does not run, with links to the places it names. */
    private void problemText(String text) {
        Tones.PROBLEM.push();
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            if (LogLinks.find(lines[i], names).stream().anyMatch(l -> l.file() != null)) {
                LogPanel.linked(lines[i], i, names, this::follow);
            } else {
                ImGui.textWrapped(lines[i]);
            }
        }
        ImGui.popStyleColor();
    }

    void setStartMap(String id) {
        try {
            project = project.withStartMap(id);
            projects.refresh();
            LOG.info(project.name() + " opens with " + id + " now");
        } catch (IOException e) {
            LOG.error("The start map was not written", e);
        }
    }

    /** Files were dropped on the window. */
    void filesDropped(List<Path> files) {
        browser.bring(files);
    }

    AssetBrowser browser() {
        return browser;
    }

    private final class ForBrowser implements AssetBrowser.Program {
        @Override
        public void open(String id) {
            activate(id);
        }

        @Override
        public void whenSaved(List<String> ids, Runnable action) {
            EditorProgram.this.whenSaved(unsaved().stream().filter(ids::contains).toList(), action);
        }

        @Override
        public void changed(Set<String> ids, Map<String, String> renamed) {
            assetsChanged(ids, renamed);
        }

        @Override
        public void showUses(String id) {
            code.showUses(id, browser.index());
        }

        @Override
        public boolean isText(String id) {
            return EditorProgram.this.isText(id);
        }

        @Override
        public void openInCodeEditor(String id) {
            openText(id);
        }

        @Override
        public boolean hasComponent(String name) {
            return host != null && host.game().context().prefabs().registry().contains(name);
        }
    }

    /**
     * Assets have other names or are gone: their tabs are read from the files again, and so is the whole game, which
     * takes over only new entries of its manifest while it runs.
     */
    private void assetsChanged(Set<String> ids, Map<String, String> renamed) {
        String active = activeId();
        boolean editing = host != null && host.tools().editing();
        if (active != null && ids.contains(active)) {
            if (host != null) {
                inGame(() -> host.tools().closeFile());
            } else {
                kept = null;
            }
        }
        for (Tabs.Tab tab : tabs.all()) {
            if (ids.contains(tab.id)) {
                tab.kept = null;
                tabs.rename(tab.id, renamed.getOrDefault(tab.id, Files.exists(fileOf(tab.id)) ? tab.id : null));
            }
        }
        if (project.startMap() != null && renamed.containsKey(project.startMap())) {
            setStartMap(renamed.get(project.startMap()));
        }
        if (gradle.isRunning()) {
            LOG.warn("Reload the project when its build is done, so that the game knows the changed assets");
            return;
        }
        load();
        String now = active == null ? null : renamed.getOrDefault(active, active);
        if (editing && now != null && ids.contains(active) && tabs.find(now) != null) {
            want(now, null);
        } else if (editing && host != null) {
            inGame(() -> host.tools().startEditing());
        }
    }

    private Path fileOf(String id) {
        AssetInfo info = browser.index() == null ? null : browser.index().get(id);
        return project.assets().resolve(info == null ? id : info.path());
    }

    /** Shows a map, prefab or model, in its tab if it has one; opens the editor over the game when needed. */
    void activate(String id) {
        if (id != null) {
            want(id, null);
        }
    }

    private void selectObject(String name) {
        want(activeId(), name);
    }

    private void want(String id, String object) {
        openFirst = false;
        wanted = id;
        wantedObject = object;
        wantedFrames = 600;   // a game may still be loading
    }

    private void followWanted() {
        if (openFirst && host != null) {
            inGame(this::followOpenFirst);
        }
        if (wanted == null || host == null) {
            return;
        }
        inGame(() -> {
            EmbeddedTools tools = host.tools();
            if (--wantedFrames < 0) {
                LOG.warn("Cannot open " + wanted + ": the game has no such map, prefab or model, or did not load it");
                if (tabs.find(wanted) != null && tabs.find(wanted).kept == null) {
                    tabs.remove(wanted);
                }
                wanted = null;
            } else if (!tools.editing()) {
                if (wantedFrames == 599) {
                    tools.startEditing();
                }
            } else if (wanted.equals(tools.openId())) {
                if (wantedObject != null && !tools.selectObject(wantedObject)) {
                    LOG.warn(wanted + " has no object \"" + wantedObject + "\" now");
                }
                wanted = null;
                takeValue();
            } else {
                Tabs.Tab tab = tabs.find(wanted);
                boolean isKept = tab != null && tab.kept != null;
                if (!isKept && !tools.canOpen(wanted)) {
                    return;   // not loaded yet
                }
                if (isKept) {
                    tools.show(tab.kept);
                } else {
                    tools.open(wanted);
                }
                if (!wanted.equals(tools.openId())) {
                    wanted = null;   // it asks about a level's changes, or says why it cannot
                }
            }
        });
    }

    // ---- Playing (F3-108) ----

    /** The map that F5 plays now, or null. */
    String mapToPlay() {
        if (host == null || !host.tools().editing() || !host.playsMaps()) {
            return null;
        }
        EmbeddedTools tools = host.tools();
        String piece = tools.pieceShown();
        return PlayRequest.map(openList.playsStart(), project.startMap(), piece != null ? piece : tools.showsMap() || tools.showsDungeon() ? activeId() : null,
                openList.recent().stream().filter(tools::isMap).toList());
    }

    /** Plays a map as it is now, saved or not, or the whole game; takes the place of what is played. */
    private void play(PlayRequest what) {
        if (host == null) {
            return;
        }
        String map = what.map();
        List<String> problems = new ArrayList<>();
        if (map != null && map.equals(activeId())) {
            inGame(() -> problems.addAll(host.tools().problemsToPlay()));
        }
        if (host == null) {
            return;
        }
        if (!problems.isEmpty()) {
            play.refuse(what, map + " has problems:\n" + String.join("\n", problems));
            return;
        }
        writeRecovery();   // a crash in a native library would end the editor too
        List<Document<?>> open = unsavedDocuments();
        Map<String, byte[]> files;
        try {
            files = PlayedFiles.of(project.assets(), host.game().context().config().assetManifest, open);
            Vector3[] start = {what.startAt()};
            boolean piece = map != null && host.tools().isPiece(map);
            if (start[0] == null && map != null && map.equals(host.tools().pieceShown())
                    && !host.tools().saysWherePlayerStarts()) {
                inGame(() -> start[0] = host.tools().lookedAt());
            }
            if (start[0] != null) {
                String path = PlayedFiles.path(open, map);
                PlayedFiles.startAt(project.assets(), path != null ? path : host.tools().assetPath(map),
                        start[0], piece, files);
            }
        } catch (IOException | RuntimeException e) {
            play.refuse(what, "The open files cannot be played: " + e.getMessage());
            return;
        }
        if (!play.isShown()) {
            play.view.width = view.width / 2f;
            play.view.height = view.height;
        }
        play.start(what, host, files, workspace.panels, this::take);
        gameChosen = play.isRunning();
        refocus = 3;
    }

    private void stopPlaying() {
        play.stop();
        gameChosen = false;
        refocus = 3;
    }

    /** Leaves a text field in use first, so that its text is played too. */
    private void playSoon(Supplier<PlayRequest> what) {
        inGame(() -> host.tools().settle(() -> next = () -> play(what.get())));
    }

    private void playFromHere() {
        Vector3[] at = new Vector3[1];
        inGame(() -> at[0] = host.tools().lookedAt());
        String piece = host.tools().pieceShown();
        play(new PlayRequest(piece != null ? piece : activeId(), at[0]));
    }

    private void addPlayCommands() {
        Command.Context everywhere = Command.Context.EVERYWHERE;
        commands.add(new Command("view.secondMap", "View", "Second map", "Shows another map beside the edited one, to"
                + " compare and to copy from", List.of(), everywhere, () -> host != null && !maps().isEmpty(),
                second::isShown, () -> next = this::toggleSecond));
        commands.add(new Command("game.play", "Game", "Play map", "Plays the map in the Game panel as it is now, saved"
                + " or not; the same key stops", List.of(Key.of(Input.Keys.F5)), everywhere,
                () -> play.isRunning() || mapToPlay() != null, null, () -> {
                    if (play.isRunning()) {
                        next = this::stopPlaying;
                    } else {
                        playSoon(() -> new PlayRequest(mapToPlay(), null));
                    }
                }).showing(this::playLabel));
        commands.add(new Command("game.start", "Game", "Play game", "Plays the whole game from its first scene",
                List.of(Key.shift(Input.Keys.F5)), everywhere, () -> host != null && host.tools().editing(), null,
                () -> playSoon(() -> new PlayRequest(null, null))));
        commands.add(new Command("game.here", "Game", "Play from here", "Plays the open map with the player where the"
                + " middle of the scene looks; needs a spawn point \"player\"", List.of(), Command.Context.PANELS,
                () -> host != null && host.playsMaps() && host.tools().hasPlayer(), null,
                () -> next = this::playFromHere));
        commands.add(new Command("game.restart", "Game", "Restart", "Plays the same again, with the files as they are"
                + " now", List.of(), Command.Context.PANELS, () -> host != null && host.tools().editing()
                && play.request() != null, null, () -> playSoon(play::request)));
        commands.add(new Command("game.pause", "Game", "Pause", "Stops the game's time, or lets it go on",
                List.of(Key.of(Input.Keys.PAUSE)), everywhere, play::isRunning, play::isPaused,
                () -> play.pause(!play.isPaused())));
        commands.add(new Command("game.step", "Game", "Step", "One step of a game that is paused, 1/60 s; the key works"
                + " in the Game panel", List.of(Key.of(Input.Keys.PERIOD)), everywhere,
                () -> play.isPaused() && gameChosen, null, play::step));
        commands.add(new Command("game.always", "Game", "Always play the start map", "Play map plays the project's"
                + " start map, whatever file is open", List.of(), Command.Context.PANELS,
                () -> project != null && project.startMap() != null, () -> openList != null && openList.playsStart(),
                () -> openList.playsStart(!openList.playsStart())));
        commands.add(new Command("game.release", "Game", "Give the keys back", "Lets go of the mouse and gives the keys"
                + " to the Scene panel", List.of(Key.shift(Input.Keys.F1)), everywhere, play::isShown, null, () -> {
                    gameChosen = false;
                    refocus = 3;
                }));
        addDeviceCommands();
    }

    // ---- On a device (F3-108) ----

    private void addDeviceCommands() {
        commands.add(new Command("device.play", "Game", "Play map on device", "Saves all open files, builds the debug"
                + " app, installs it over the old one and starts it with the map, or the game if there is no map",
                List.of(), Command.Context.PANELS, () -> deviceProblem() == null, null,
                () -> playOnDevice(true)).showing(() -> deviceLabel(mapToPlay())));
        commands.add(new Command("device.game", "Game", "Play game on device", "The same, from the game's first scene",
                List.of(), Command.Context.PANELS, () -> deviceProblem() == null, null,
                () -> playOnDevice(false)).showing(() -> deviceLabel(null)));
        commands.add(new Command("device.stop", "Game", "Stop on device", "Ends the app on the device, or cancels what"
                + " is on the way to it", List.of(), Command.Context.PANELS,
                () -> deviceRun != null && (deviceRun.isBusy() || deviceRun.isRunning()), null, this::stopOnDevice));
    }

    private String deviceLabel(String map) {
        String problem = deviceProblem();
        return "Play " + (map == null ? "game" : map) + " on " + (deviceSerial == null ? "device" : deviceName())
                + (problem == null ? "" : " (" + problem + ")");
    }

    private String deviceName() {
        return deviceName == null ? deviceSerial : deviceName;
    }

    void watchDevices() {
        if (devices == null) {
            devices = new DeviceWatch(adb);
            devices.start();
        }
    }

    private Device device() {
        Device found = devices == null || deviceSerial == null ? null : devices.devices().stream()
                .filter(d -> d.serial().equals(deviceSerial)).findFirst().orElse(null);
        deviceName = found == null ? deviceName : found.name();
        return found;
    }

    void choose(Device device) {
        deviceSerial = device.serial();
        deviceName = device.name();
        workspace.device(project.folder(), deviceSerial);
    }

    /** Why nothing can be started on the chosen device now, or null. */
    String deviceProblem() {
        if (project == null || host == null) {
            return "no project runs";
        } else if (project.android() == null) {
            return "the project has no Android app";
        } else if (adb == null) {
            return "adb was not found";
        } else if (deviceSerial == null) {
            return "choose one in the list beside Play";
        } else if (gradle.isRunning() || deviceRun != null && deviceRun.isBusy()) {
            return "wait for what is running";
        }
        Device device = device();
        return device == null ? "not connected" : device.problem();
    }

    /** Leaves a text field in use first, so that its text is saved too. */
    private void playOnDevice(boolean withMap) {
        String map = withMap ? mapToPlay() : null;
        inGame(() -> host.tools().settle(() -> next = () -> startOnDevice(map)));
    }

    private void startOnDevice(String map) {
        if (deviceProblem() != null) {
            return;
        }
        if (deviceRun != null) {
            deviceRun.cancel();   // its app is replaced
        }
        deviceRun = new DeviceRun(adb, device(), project.android(), map, log);
        buildOpen.set(true);
        toFront(List.of("Build"));
        refocus = 5;
        List<String> problems = new ArrayList<>();
        if (map != null && map.equals(activeId())) {
            inGame(() -> problems.addAll(host.tools().problemsToPlay()));
        }
        if (!problems.isEmpty()) {
            deviceRun.fail(map + " has problems:\n" + String.join("\n", problems));
            return;
        }
        saveAll();
        deviceSaves = SAVE_FRAMES;
    }

    /** Leaves a text field in use first, so that its text is saved too. */
    private void export(Export.Target target) {
        if (host != null && host.tools().editing()) {
            inGame(() -> host.tools().settle(() -> next = () -> startExport(target)));
        } else {
            next = () -> startExport(target);
        }
    }

    private void startExport(Export.Target target) {
        saveAll();
        exportSaves = SAVE_FRAMES;
        exportTarget = target;
    }

    /** An export takes the files on disk: builds once all are saved, which takes the editor some frames. */
    private void buildForExport() {
        if (exportSaves == 0) {
            return;
        }
        exportSaves--;
        if (project == null) {
            exportSaves = 0;
            export.fail("The project was closed");
        } else if (unsaved().isEmpty() && !gradle.isRunning()) {
            exportSaves = 0;
            exporting = exportTarget;
            shownLines = 0;
            gradle.start(Export.task(project, exportTarget));
        } else if (exportSaves == 0) {
            export.fail(gradle.isRunning() ? "Another build is running" : "Not saved: " + String.join(", ", unsaved()));
        }
    }

    /** The device gets the files on disk: builds once all are saved, which takes the editor some frames. */
    private void buildForDevice() {
        if (deviceSaves == 0) {
            return;
        }
        deviceSaves--;
        if (deviceRun == null || !deviceRun.isBusy()) {
            deviceSaves = 0;
        } else if (unsaved().isEmpty() && !gradle.isRunning()) {
            deviceSaves = 0;
            deviceBuild = true;
            shownLines = 0;
            gradle.start(project.androidPath() + ":assembleDebug");
        } else if (deviceSaves == 0) {
            deviceRun.fail("Not saved: " + String.join(", ", unsaved()) + ". The device gets the files on disk");
        }
    }

    private void stopOnDevice() {
        if (deviceRun.isBusy()) {
            deviceRun.cancel();
            if (deviceBuild) {
                gradle.stop();
            }
        } else {
            deviceRun.stopApp();
        }
    }

    List<Device> devices() {
        return devices == null ? List.of() : devices.devices();
    }

    DeviceRun deviceRun() {
        return deviceRun;
    }

    /** Beside Play: plays on the chosen device, and the arrow opens the list of devices. */
    private void deviceButton() {
        Command c = commands.find("device.play");
        String words = Icons.PHONE.before(deviceSerial == null ? "On device..." : "On " + deviceName());
        float room = ImGui.calcTextSizeX(words) + 4f * ImGui.getStyle().getFramePaddingX() + ImGui.getFrameHeight();
        ImGui.sameLine(0f, 0.2f * ImGui.getFontSize());
        if (ImGui.getContentRegionAvailX() < room) {
            ImGui.newLine();
        }
        boolean choose = deviceSerial == null;
        ImGui.beginDisabled(!choose && !c.allowed().getAsBoolean());
        float height = Icons.isShown() ? ImGui.getFrameHeight() * 1.15f : 0f;
        if (ImGui.button(words + "###device.play", 0f, height)) {
            if (choose) {
                ImGui.openPopup(DEVICES);
            } else {
                chosen = c.run();
            }
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled | ImGuiHoveredFlags.DelayShort)) {
            int files = unsaved().size();
            ImGui.setTooltip(c.label() + (files == 0 ? "" : "\nSaves " + files + " open file(s) first") + "\n"
                    + c.tooltip());
        }
        ImGui.sameLine(0f, 1f);
        if (ImGui.arrowButton("##devices", ImGuiDir.Down)) {
            ImGui.openPopup(DEVICES);
        }
        deviceArrow[0] = (ImGui.getItemRectMinX() + ImGui.getItemRectMaxX()) / 2f;
        deviceArrow[1] = (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) / 2f;
        if (ImGui.beginPopup(DEVICES)) {
            watchDevices();
            deviceList();
            ImGui.endPopup();
        }
    }

    private void deviceList() {
        List<Device> all = devices.devices();
        if (devices.problem() != null) {
            ImGui.textDisabled(devices.problem());
        } else if (all.isEmpty()) {
            ImGui.textDisabled(devices.looked() ? "No phone or running emulator is connected" : "Looking...");
        }
        for (Device d : all) {
            String problem = d.problem();
            ImGui.beginDisabled(problem != null);
            if (ImGui.radioButton(d.name() + (d.android().isEmpty() ? "" : "   Android " + d.android())
                    + (problem == null ? "" : "   " + problem) + "###" + d.serial(), d.serial().equals(deviceSerial))) {
                choose(d);
            }
            ImGui.endDisabled();
            if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) {
                ImGui.setTooltip(d.serial());
            }
        }
        ImGui.separator();
        for (String id : List.of("device.play", "device.game", "device.stop")) {
            Command c = commands.find(id);
            if (ImGui.menuItem(c.label() + "###" + id, "", false, c.allowed().getAsBoolean())) {
                chosen = c.run();
            }
            tooltip(c);
        }
    }

    /** The steps of the run on a device, above the lines of the build. */
    private void deviceSteps() {
        ImGui.text(deviceRun.device().name() + ", " + (deviceRun.map() == null ? "the game" : deviceRun.map()) + ":");
        for (DeviceRun.Step step : DeviceRun.steps()) {
            ImGui.sameLine();
            int order = step.compareTo(deviceRun.step());
            if (order > 0) {
                ImGui.textDisabled(step.words);
            } else if (order == 0 && deviceRun.error() != null) {
                Tones.PROBLEM.text(step.words + ": " + deviceRun.error());
                break;
            } else if (order == 0) {
                Tones.NOTE.text(step.words + (deviceRun.isBusy() ? "..." : ""));
            } else {
                ImGui.text(step.words);
            }
        }
        if (deviceRun.step() == DeviceRun.Step.ENDED) {
            ImGui.sameLine();
            ImGui.text(DeviceRun.Step.ENDED.words);
        }
        Command stop = commands.find("device.stop");
        if (stop.allowed().getAsBoolean()) {
            ImGui.sameLine();
            if (ImGui.smallButton(deviceRun.isBusy() ? "Cancel" : "Stop on device")) {
                chosen = stop.run();
            }
        }
        ImGui.separator();
    }

    private String playLabel() {
        String map = play.isRunning() ? null : mapToPlay();
        return play.isRunning() ? "Stop" : map == null ? host != null && !host.playsMaps()
                ? "Play map (the game has no GameProject.mapScene)" : "Play map" : "Play " + map;
    }

    /** The played game gives a value to its map, which opens first if it is not in front. */
    private void take(GameValue value) {
        next = () -> {
            taken = value;
            want(value.map(), null);
        };
    }

    private void takeValue() {
        if (taken == null) {
            return;
        }
        GameValue value = taken;
        taken = null;
        String problem = value.map().equals(host.tools().openId()) ? host.tools().take(value)
                : value.map() + " is not open";
        if (problem == null) {
            LOG.info(value.component() + " of " + value.object() + " is in " + value.map()
                    + " as it was in the game, not saved yet");
        } else {
            LOG.warn("Not applied: " + problem);
        }
    }

    /** The played game's panel, and which of the two panels was chosen last. */
    private void playedPanel() {
        boolean shown = play.isShown();
        if (shown) {
            playPanel.draw(play.isRunning() && gameChosen ? GAME_COLOUR : 0);
        }
        gameWasShown = shown;
        if (!play.isRunning()) {
            gameChosen = false;
        } else if (refocus == 0 && (play.view.focused || view.focused)) {   // else a command has just chosen
            gameChosen = play.view.focused;
        }
        if (host != null && !Objects.equals(ownPanelOf, activeId())) {
            ownPanelOf = activeId();
            if (host.tools().editorForCheck().looksOnly()) {   // all there is to it is in its panel
                toFront(List.of("Components###editorComponents"));
                refocus = Math.max(refocus, 5);
            }
        }
        if (gameWasChosen != gameChosen) {   // other panels come
            gameWasChosen = gameChosen;
            refocus = 5;
            List<String> before = new ArrayList<>(gameChosen ? List.of() : sides);
            if (gameChosen) {
                sides = host == null ? List.of() : host.tools().inFront();
            }
            if (below != null) {
                before.add(below);
            }
            toFront(before);
        }
    }

    private void toFront(List<String> panels) {
        front = panels;
        toFront = 3;
    }

    private List<String> maps() {
        return host.tools().openable().stream().filter(host.tools()::isMap).toList();
    }

    /** Shows another map beside the edited one, or closes it: the one that was open before, or the first other one. */
    private void toggleSecond() {
        if (second.isShown()) {
            second.close();
            return;
        }
        String active = activeId();
        List<String> all = maps();
        String other = openList.recent().stream().filter(id -> !id.equals(active) && all.contains(id)).findFirst()
                .orElseGet(() -> all.stream().filter(id -> !id.equals(active)).findFirst().orElse(all.get(0)));
        showSecond(other);
    }

    void showSecond(String id) {
        second.view.width = view.width / 2f;
        second.view.height = view.height;
        second.show(id, host);
    }

    SecondMap second() {
        return second;
    }

    /** Gives a panel the right half of the Scene's place, unless it has one of its own. */
    private void placeBeside(String window) {
        String own = "[Window][" + window.substring(window.indexOf("###") + 3) + "]";
        String layout = ImGui.saveIniSettingsToMemory();
        int at = layout.indexOf(own);
        String entry = at < 0 ? "" : layout.substring(at, Math.max(at, layout.indexOf("\n\n", at) < 0
                ? layout.length() : layout.indexOf("\n\n", at)));
        int dock = entry.indexOf("DockId=");
        boolean floats = at >= 0 && dock < 0;
        boolean docked = dock >= 0 && imgui.internal.ImGui.dockBuilderGetNode(Integer.decode(
                entry.substring(dock + 7).split("[,\\s]")[0])).isValidPtr();
        if (floats || docked || sceneDock == 0) {
            return;
        }
        ImInt left = new ImInt(sceneDock);
        int right = imgui.internal.ImGui.dockBuilderSplitNode(sceneDock, ImGuiDir.Right, 0.5f, null, left);
        imgui.internal.ImGui.dockBuilderDockWindow(SCENE_PANEL, left.get());
        imgui.internal.ImGui.dockBuilderDockWindow(window, right);
        imgui.internal.ImGui.dockBuilderFinish(imgui.internal.ImGui.getID("panels"));
    }

    /** Into the group of the log, unless the user has given it another place. */
    private void placeWithLog(String window) {
        placeWith(window, "Log");
    }

    private void placeWith(String window, String other) {
        String layout = ImGui.saveIniSettingsToMemory();
        if (dockOf(layout, window.substring(window.indexOf("###") + 3)) != null) {
            return;
        }
        Integer log = dockOf(layout, other);
        if (log != null && imgui.internal.ImGui.dockBuilderGetNode(log).isValidPtr()) {
            imgui.internal.ImGui.dockBuilderDockWindow(window, log);
        }
    }

    private static Integer dockOf(String layout, String window) {
        int at = layout.indexOf("[Window][" + window + "]");
        int end = at < 0 ? -1 : layout.indexOf("\n\n", at);
        String entry = at < 0 ? "" : layout.substring(at, end < 0 ? layout.length() : end);
        int dock = entry.indexOf("DockId=");
        return dock < 0 ? null : Integer.decode(entry.substring(dock + 7).split("[,\\s]")[0]);
    }

    /** Gives what was opened a tab, and writes down which files are open when that has changed. */
    private void followTabs() {
        String active = activeId();
        if (active != null) {
            tabs.of(active);
        }
        if (project != null && host != null && wanted == null) {
            rememberFiles();
        }
    }

    private void rememberFiles() {
        if (project == null || host == null || wanted != null || openFirst || !found.isEmpty()) {
            return;   // while something is being opened, what was written before still holds
        }
        EmbeddedTools tools = host.tools();
        List<String> ids = tabs.ids().stream().filter(tools::hasAsset).toList();   // new ones have no file yet
        String active = activeId();
        Workspace.OpenIds now = new Workspace.OpenIds(ids, ids.contains(active) ? active : null);
        if (!now.equals(remembered)) {
            remembered = now;
            workspace.files(project.folder(), now);
        }
    }

    private void closeTab(String id) {
        whenSaved(unsaved().contains(id) ? List.of(id) : List.of(), () -> {
            if (id.equals(activeId())) {
                String other = tabs.next(id, tabs.ids().indexOf(id) == tabs.ids().size() - 1 ? -1 : 1);
                boolean editing = host != null && host.tools().editing();
                if (host != null) {
                    inGame(() -> host.tools().closeFile());
                } else {
                    kept = null;
                }
                if (editing && other != null) {
                    want(other, null);
                }
            }
            tabs.remove(id);
        });
    }

    private void saveAll() {
        String active = activeId();
        List<String> files = unsaved();
        if (host != null && files.contains(active) && host.tools().editing()) {
            commands.find("file.save").run().run();   // the open editor notes that its file was written
            files = files.stream().filter(id -> !id.equals(active)).toList();
        }
        String problem = save(files);
        if (problem == null && !files.isEmpty()) {
            LOG.info("Saved " + String.join(", ", files));
        }
    }

    // ---- Links in the log ----

    private final LogLinks.Names names = new LogLinks.Names() {
        @Override
        public boolean isAsset(String id) {
            return host != null && host.tools().hasAsset(id);
        }

        @Override
        public Path file(String name) {
            return sources == null ? null : sources.find(name);
        }
    };

    private List<Path> sourceRoots(ProjectFile file, List<Path> shared) {
        List<Path> out = new ArrayList<>(List.of(file.folder()));
        out.addAll(shared);
        for (String engine : List.of("ember-core", "ember-physics", "ember-nav", "ember-desktop", "kits")) {
            out.add(repo.resolve(engine));
        }
        return out;
    }

    /** Opens what a line of the log names. */
    void follow(LogLinks.Link link) {
        Path file = link.file();
        if (file == null && host != null) {
            if (link.object() != null || host.tools().canOpen(link.asset())) {
                want(link.asset(), link.object());
                return;
            }
            file = sources.find(host.tools().assetPath(link.asset()));
        }
        if (file != null && code.canOpen(file)) {
            code.open(file, link.line());
        } else if (file != null) {
            Gdx.net.openURI(file.toUri().toString());
        } else {
            LOG.info("The editor cannot open " + link.asset());
        }
    }

    /** The place for the panels, between the menu and the status line. */
    private void dockSpace() {
        ImGuiIO io = ImGui.getIO();
        float line = ImGui.getFrameHeight();
        int still = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings
                | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoBringToFrontOnFocus | ImGuiWindowFlags.NoNavFocus;
        ImGui.setNextWindowPos(0f, line);
        ImGui.setNextWindowSize(io.getDisplaySizeX(), Math.max(1f, io.getDisplaySizeY() - 2f * line));
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f);
        ImGui.begin("##workspace", still);
        ImGui.popStyleVar(3);
        int dock = ImGui.getID("panels");
        if (toFront > 0 && --toFront == 0) {
            front.forEach(ImGui::setWindowFocus);   // the panel docked last would be in front of them
        }
        if (openInFront > 0 && --openInFront == 0) {
            ImGui.setWindowFocus("Open");
        }
        if (!layoutDone) {
            layoutDone = true;
            if (host == null) {
                belowNext = "Log";   // the game's panels come with it
            } else {
                toFront(List.of("Log"));
            }
            layout(dock, io.getDisplaySizeX(), io.getDisplaySizeY() - 2f * line);
        }
        ImGui.dockSpace(dock);
        ImGui.end();

        ImGui.setNextWindowPos(0f, io.getDisplaySizeY() - line);
        ImGui.setNextWindowSize(io.getDisplaySizeX(), line);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, ImGui.getStyle().getFramePaddingY());
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowMinSize, 1f, 1f);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, ImGui.getColorU32(ImGuiCol.MenuBarBg));
        ImGui.begin("##status", still | ImGuiWindowFlags.NoInputs);
        ImGui.popStyleColor();
        ImGui.popStyleVar(3);
        int changed = unsaved().size();
        String right = (changed == 0 ? "" : changed + " unsaved     ") + Gdx.graphics.getFramesPerSecond() + " fps";
        float end = io.getDisplaySizeX() - ImGui.calcTextSizeX(right) - 8f;
        ImGui.pushClipRect(0f, 0f, end - 16f, io.getDisplaySizeY(), true);
        ImGui.textDisabled(building ? "Building " + project.name() + "..." : code.note() != null ? code.note()
                : host == null ? project == null ? "Choose a project" : project.name() + " does not run"
                : gameChosen ? "The game has the keys. Shift + F1 gives them back, F5 stops"
                : host.tools().hint());
        ImGui.popClipRect();
        ImGui.sameLine(end);
        ImGui.text(right);
        ImGui.end();
    }

    /** Where the panels stand at first. */
    private static void layout(int dock, float width, float height) {
        imgui.internal.ImGui.dockBuilderRemoveNode(dock);
        imgui.internal.ImGui.dockBuilderAddNode(dock, ImGuiDockNodeFlags.DockSpace);
        imgui.internal.ImGui.dockBuilderSetNodeSize(dock, width, height);
        ImInt rest = new ImInt(dock);
        int left = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Left, 0.19f, null, rest);
        int right = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Right, 0.26f, null, rest);
        int down = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Down, 0.24f, null, rest);
        ImInt upperLeft = new ImInt(left);
        int lowerLeft = imgui.internal.ImGui.dockBuilderSplitNode(left, ImGuiDir.Down, 0.45f, null, upperLeft);
        for (String name : List.of("Entities", "Objects###editorObjects", "Hierarchy###editorHierarchy",
                "Map###editorMap")) {
            imgui.internal.ImGui.dockBuilderDockWindow(name, upperLeft.get());
        }
        for (String name : List.of("Open", "Time")) {   // one while editing, the other while the game runs
            imgui.internal.ImGui.dockBuilderDockWindow(name, lowerLeft);
        }
        for (String name : List.of("Inspector", "Inspector###editorInspector", "Object###editorObject",
                "Components###editorComponents", "Place###editorPlace", "Greybox###editorGreybox", "Lighting", "Shaders", "Camera",
                "Animation", NavPanel.NAME)) {
            imgui.internal.ImGui.dockBuilderDockWindow(name, right);
        }
        for (String name : List.of("Log", AssetBrowser.NAME, "Assets", "Build", CodeTools.NAME, "Keys", "Frame", "Events",
                "Debug draw")) {
            imgui.internal.ImGui.dockBuilderDockWindow(name, down);
        }
        imgui.internal.ImGui.dockBuilderDockWindow(SCENE_PANEL, rest.get());
        imgui.internal.ImGui.dockBuilderFinish(dock);
    }

    private void menuBar() {
        if (!ImGui.beginMainMenuBar()) {
            return;
        }
        for (String menu : MENUS) {
            if (!ImGui.beginMenu(menu)) {
                continue;
            }
            if (menu.equals("Project") && ImGui.beginMenu("Open")) {
                projectList();
                ImGui.endMenu();
            }
            if (menu.equals("Window") && ImGui.beginMenu("Theme")) {
                themes();
                ImGui.endMenu();
            }
            String group = null;
            for (Command c : commands.all()) {
                if (!c.menu().equals(menu) || c.id().startsWith("theme.")) {
                    continue;
                }
                String itsGroup = c.id().substring(0, c.id().indexOf('.'));
                if (group != null && !group.equals(itsGroup)) {
                    ImGui.separator();
                }
                group = itsGroup;
                if (ImGui.menuItem(c.label() + "###" + c.id(), commands.keyText(c), c.checked() != null
                        && c.checked().getAsBoolean(),
                        c.allowed().getAsBoolean())) {
                    chosen = c.run();
                }
                tooltip(c);
            }
            ImGui.endMenu();
        }
        ImGui.endMainMenuBar();
    }

    /** Each with its colours before its name. */
    private void themes() {
        float size = ImGui.getFontSize();
        for (Theme theme : Theme.ALL) {
            ImVec2 at = ImGui.getCursorScreenPos();
            ImGui.dummy(size * 2.6f, size);
            ImGui.sameLine();
            Command c = commands.find("theme." + theme.id());
            if (ImGui.menuItem(theme.name() + "###" + c.id(), "", c.checked().getAsBoolean())) {
                chosen = c.run();
            }
            int[] colours = {theme.back(), theme.panel(), theme.accent()};
            for (int i = 0; i < 3; i++) {
                ImGui.getWindowDrawList().addRectFilled(at.x + size * 0.8f * i, at.y, at.x + size * 0.8f * (i + 1),
                        at.y + size, Theme.packed(colours[i]), 0f);
            }
            ImGui.getWindowDrawList().addRect(at.x, at.y, at.x + size * 2.4f, at.y + size,
                    ImGui.getColorU32(ImGuiCol.Border));
        }
    }

    private void tooltip(Command c) {
        if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled | ImGuiHoveredFlags.DelayShort)) {
            String key = commands.keyText(c);
            ImGui.setTooltip(c.label() + (key.isEmpty() ? "" : " (" + key + ")") + "\n" + c.tooltip());
        }
    }

    /** The open files as tabs, and below them the tools. */
    private void tabsAndTools() {
        String active = activeId();
        if (!tabs.all().isEmpty() && ImGui.beginTabBar("files",
                ImGuiTabBarFlags.FittingPolicyScroll)) {
            List<String> unsaved = unsaved();
            String front = null;
            for (Tabs.Tab tab : tabs.all()) {
                ImBoolean stays = new ImBoolean(true);
                int flags = (unsaved.contains(tab.id) ? ImGuiTabItemFlags.UnsavedDocument : 0)
                        | (tab.id.equals(active) && !tab.id.equals(drawnTab) ? ImGuiTabItemFlags.SetSelected : 0);
                if (ImGui.beginTabItem(tab.id, stays, flags)) {
                    front = tab.id;
                    ImGui.endTabItem();
                }
                if (ImGui.isItemClicked() && (!tab.id.equals(active) || !host.tools().editing())) {
                    activate(tab.id);
                }
                if (ImGui.beginPopupContextItem("tab " + tab.id)) {
                    if (ImGui.menuItem("Open in code editor", "", false, isText(tab.id))) {
                        openText(tab.id);
                    }
                    if (ImGui.menuItem("Close")) {
                        stays.set(false);
                    }
                    ImGui.endPopup();
                }
                if (!stays.get()) {
                    closeTab(tab.id);
                }
            }
            drawnTab = front;
            ImGui.endTabBar();
        }
        boolean first = true;
        boolean gap = false;
        float square = ImGui.getFrameHeight() * 1.15f;
        for (String id : TOOLBAR) {
            if (id == null) {
                gap = true;
                continue;
            }
            Command c = commands.find(id);
            Icons icon = TOOLS.get(id);
            boolean stop = id.equals("game.play") && play.isRunning();
            boolean word = id.startsWith("game.") || !Icons.isShown();   // the others are known by their pictures
            String label = !word ? icon.or(c.name()) : stop ? Icons.STOP.before("Stop") : icon.before(c.name());
            float wide = word ? ImGui.calcTextSizeX(label) + 2f * ImGui.getStyle().getFramePaddingX() : square * 1.15f;
            if (!first) {
                ImGui.sameLine(0f, (gap ? 1f : 0.2f) * ImGui.getFontSize());
                if (gap && ImGui.getContentRegionAvailX() >= wide) {
                    ImVec2 at = ImGui.getCursorScreenPos();
                    float x = at.x - 0.5f * ImGui.getFontSize();
                    ImGui.getWindowDrawList().addLine(x, at.y + square * 0.2f, x, at.y + square * 0.8f,
                            ImGui.getColorU32(ImGuiCol.Border));
                }
                if (ImGui.getContentRegionAvailX() < wide) {
                    ImGui.newLine();   // a narrow panel, or large text
                }
            }
            first = false;
            gap = false;
            boolean on = c.checked() != null && c.checked().getAsBoolean();
            Theme theme = look.theme();
            boolean start = id.equals("game.play") && !stop;
            ImGui.pushStyleColor(ImGuiCol.Button, start ? Theme.packed(theme.accent())
                    : on ? Theme.packed(theme.chosen()) : ImGui.getColorU32(ImGuiCol.Button, Icons.isShown() && !word ? 0f : 1f));
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, start
                    ? Theme.packed(Theme.mix(theme.accent(), theme.text(), 0.2f)) : ImGui.getColorU32(ImGuiCol.ButtonHovered));
            ImGui.pushStyleColor(ImGuiCol.Text, start ? Theme.packed(theme.onAccent())
                    : on && !word ? Theme.packed(theme.light() ? theme.accent()
                            : Theme.mix(theme.accent(), theme.text(), 0.25f)) : ImGui.getColorU32(ImGuiCol.Text));
            ImGui.beginDisabled(!c.allowed().getAsBoolean());
            if (ImGui.button(label + "###" + id, wide, Icons.isShown() ? square : 0f)) {
                chosen = c.run();
            }
            ImGui.endDisabled();
            ImGui.popStyleColor(3);
            tooltip(c);
        }
        if (project.android() != null) {
            deviceButton();
        }
    }

    private void projectList() {
        projectList("Games", true);
        projectList("Demos", false);
    }

    private void projectList(String title, boolean games) {
        List<ProjectFile> shown = projects.projects().stream().filter(p -> p.isGame() == games).toList();
        if (!shown.isEmpty()) {
            ImGui.separatorText(title);
        }
        for (ProjectFile p : shown) {
            if (ImGui.selectable(p.name() + "##" + p.id(), project != null && p.folder().equals(project.folder()))) {
                whenSaved(() -> open(p));
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(p.folder().toString());
            }
        }
    }

    private void scenePanel() {
        ImGui.begin(view.window, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse);
        if (host != null) {
            tabsAndTools();
        }
        sceneDock = ImGui.getWindowDockID();
        ImVec2 at = ImGui.getCursorScreenPos();
        ImVec2 room = ImGui.getContentRegionAvail();
        view.x = at.x;
        view.y = at.y;
        view.width = Math.max(1f, room.x);
        view.height = Math.max(1f, room.y);
        view.focused = ImGui.isWindowFocused();
        view.hovered = false;
        if (host != null) {
            if (picture != null) {
                ImGui.image(picture.getTextureObjectHandle(), picture.getWidth(), picture.getHeight(), 0, 1, 1, 0);
                view.hovered = ImGui.isItemHovered();
                if (view.hovered && (ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                    ImGui.setWindowFocus();   // ImGui itself does so for the left button only
                }
                GamePanel.frame(view, play.isRunning() && !gameChosen ? SCENE_COLOUR : 0);
                assetOverPicture();
            }
            host.left = (int) at.x;
            host.top = (int) at.y;
            if (room.x >= 16f && room.y >= 16f && !resizeGame((int) room.x, (int) room.y)) {
                ImGui.end();
                return;
            }
            if (building || error != null) {   // over the picture: a reload that is building or has failed
                String text = error != null ? error : "Building...";
                float y = at.y + view.height - 34f;
                ImGui.getWindowDrawList().addRectFilled(at.x, y, at.x + view.width, at.y + view.height,
                        ImGui.getColorU32(0f, 0f, 0f, 0.8f));
                ImGui.setCursorScreenPos(at.x + 10f, y + 8f);
                if (error != null) {
                    Tones.PROBLEM.text(text);
                } else {
                    ImGui.text(text);
                }
            }
        } else if (building) {
            ImGui.text("Building " + project.name() + "...");
        } else if (project != null) {
            stopped();
        } else {
            startPage();
        }
        ImGui.end();
    }

    /** An asset of the browser is dragged over the picture, or let go there (F3-106). */
    private void assetOverPicture() {
        String id = ImGui.getDragDropPayload(AssetBrowser.DRAGGED);
        boolean over = id != null && ImGui.isMouseHoveringRect(view.x, view.y, view.x + view.width,
                view.y + view.height) && ImGui.beginDragDropTarget();
        if (over) {
            ImGui.acceptDragDropPayload(AssetBrowser.DRAGGED);
            ImGui.endDragDropTarget();
        }
        if (!over && !assetOver) {
            return;
        }
        boolean letGo = over && !ImGui.isMouseDown(0);
        assetOver = over && !letGo;
        browser.overScene = assetOver;
        inGame(() -> {
            String problem = over ? host.tools().dragOver(id, ImGui.getMousePosX() - view.x,
                    ImGui.getMousePosY() - view.y) : null;
            if (problem != null && letGo) {
                LOG.warn(id + ": " + problem);
            } else if (problem != null) {
                ImGui.setTooltip(problem);
            }
            if (!assetOver) {
                host.tools().endDragOver(letGo && problem == null);
            }
        });
    }

    private boolean resizeGame(int width, int height) {
        try {
            host.size(width, height);
            return true;
        } catch (RuntimeException | LinkageError problem) {
            failed(problem);
            return false;
        }
    }

    private void stopped() {
        ImGui.text(project.name() + " does not run.");
        if (error != null) {
            problemText(error);
        }
        if (kept != null && kept.id() != null) {
            ImGui.textWrapped(kept.id() + " is kept" + (kept.unsaved() ? ", with changes that are not saved." : "."));
        }
        ImGui.beginDisabled(gradle.isRunning());
        if (ImGui.button("Build and start again (Ctrl+R)")) {
            next = this::reload;
        }
        ImGui.endDisabled();
    }

    private void startPage() {
        look.beginTitle();
        ImGui.text("Ember3D");
        look.endTitle();
        ImGui.textDisabled("Open a game or a demo, or begin a new one");
        ImGui.spacing();
        ImGui.beginDisabled(gradle.isRunning());
        if (ImGui.button(Icons.ADD.before("New game...") + "###newGame")) {
            newGameAsked = true;
        }
        ImGui.endDisabled();
        if (error != null) {
            Tones.PROBLEM.text(error);
        }
        cards("Games", true);
        cards("Demos", false);
        for (String problem : projects.problems()) {
            Tones.PROBLEM.push();
            ImGui.textWrapped(problem);
            ImGui.popStyleColor();
        }
    }

    /** The projects as cards, as many beside each other as there is room for. */
    private void cards(String title, boolean games) {
        List<ProjectFile> shown = projects.projects().stream().filter(p -> p.isGame() == games).toList();
        if (shown.isEmpty()) {
            return;
        }
        ImGui.spacing();
        ImGui.separatorText(title);
        float em = ImGui.getFontSize();
        float gap = ImGui.getStyle().getItemSpacingX();
        float room = ImGui.getContentRegionAvailX();
        int across = Math.max(1, (int) ((room + gap) / (em * 13f + gap)));
        float width = (room - gap * (across - 1)) / across;
        for (int i = 0; i < shown.size(); i++) {
            ProjectFile p = shown.get(i);
            if (i % across != 0) {
                ImGui.sameLine();
            }
            ImVec2 at = ImGui.getCursorScreenPos();
            if (ImGui.button("###card " + p.id(), width, em * 3.4f)) {
                whenSaved(() -> open(p));
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(p.folder().toString());
            }
            var list = ImGui.getWindowDrawList();
            list.pushClipRect(at.x, at.y, at.x + width - em * 0.5f, at.y + em * 3.4f, true);
            list.addRectFilled(at.x, at.y + em * 0.5f, at.x + em * 0.2f, at.y + em * 2.9f,
                    ImGui.getColorU32(games ? ImGuiCol.CheckMark : ImGuiCol.TextDisabled), em * 0.1f);
            float x = at.x + em * 0.9f;
            if (Icons.isShown()) {
                list.addText(x, at.y + em * 1.2f, ImGui.getColorU32(games ? ImGuiCol.CheckMark : ImGuiCol.TextDisabled),
                        (games ? Icons.GAME : Icons.DEMO).or(""));
                x += em * 1.9f;
            }
            list.addText(x, at.y + em * 0.6f, ImGui.getColorU32(ImGuiCol.Text), p.name());
            list.addText(x, at.y + em * 1.75f, ImGui.getColorU32(ImGuiCol.TextDisabled), p.id());
            list.popClipRect();
        }
    }

    private void buildLines() {
        if (inBuildPanel != null) {
            inBuildPanel.run();
        }
        if (deviceRun != null) {
            deviceSteps();
        }
        List<String> lines = gradle.lines();
        if (lines.isEmpty()) {
            ImGui.textDisabled("Nothing was built yet: the classes on disk are up to date");
        }
        ImGuiListClipper.forEach(lines.size(), new ImListClipperCallback() {
            @Override
            public void accept(int i) {
                LogPanel.linked(lines.get(i), i, names, EditorProgram.this::follow);
            }
        });
        if (lines.size() != shownLines) {
            shownLines = lines.size();
            ImGui.setScrollHereY(1f);
        }
    }

    private void question() {
        if (question == null) {
            return;
        }
        if (askNow) {
            ImGui.openPopup(QUESTION + "##program");
            askNow = false;
        }
        centre();
        if (!ImGui.beginPopupModal(QUESTION + "##program", ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.text(question);
        if (saveProblem != null) {
            Tones.PROBLEM.text("Not saved: " + saveProblem);
        }
        boolean go = false;
        boolean end = false;
        if (ImGui.button("Save")) {
            saveProblem = save(questionFiles);
            go = saveProblem == null;
        }
        ImGui.sameLine();
        if (ImGui.button("Lose them")) {
            go = true;
        }
        ImGui.sameLine();
        if (ImGui.button("Keep editing")) {
            end = true;
        }
        if (go || end) {
            question = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
        if (go) {
            next = afterQuestion;
        }
    }

    private void foundQuestion() {
        if (found.isEmpty()) {
            return;
        }
        if (foundNow) {
            ImGui.openPopup(FOUND);
            foundNow = false;
        }
        centre();
        if (!ImGui.beginPopupModal(FOUND, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.text("The editor ended before these files of " + project.name() + " were saved:");
        for (Recovery.Found each : found) {
            ImGui.bulletText(each.id() + "   as it was on " + TIME.format(each.time().atZone(ZoneId.systemDefault())));
        }
        boolean restore = ImGui.button("Restore");
        ImGui.sameLine();
        boolean remove = ImGui.button("Remove them");
        if (restore || remove) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
        if (restore || remove) {
            next = () -> answerFound(restore);
        }
    }

    /** Writes open files that are about to be closed. Returns why it could not, or null. */
    String save(List<String> files) {
        try {
            for (String id : files) {
                (id.equals(activeId()) ? openFile() : tabs.find(id).kept).save(project.assets());
            }
            return null;
        } catch (IOException | RuntimeException e) {
            LOG.error("Not saved", e);
            return e.getMessage();
        }
    }

    private void newGame() {
        if (newGameAsked) {
            newGameAsked = false;
            newPackage.set(newPackage.get().isEmpty() ? "com.example.mygame" : newPackage.get());
            ImGui.openPopup(NEW_GAME);
        }
        centre();
        if (!ImGui.beginPopupModal(NEW_GAME, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.inputTextWithHint("folder", "my-game", newName);
        ImGui.inputTextWithHint("title", "My Game", newTitle);
        ImGui.inputText("Java package", newPackage);
        String name = newName.get().trim();
        String title = newTitle.get().trim();
        String javaPackage = newPackage.get().trim();
        String problem = newGameProblem(name, title, javaPackage);
        if (problem == null && projects.find(name) != null) {
            problem = name + " exists already";
        }
        ImGui.textDisabled(problem != null ? problem : "Makes games/" + name + " and opens it");
        ImGui.beginDisabled(problem != null || gradle.isRunning());
        if (ImGui.button("Create")) {
            creating = name;
            shownLines = 0;
            buildOpen.set(true);
            gradle.start("newGame", "-PgameName=" + name, "-PgamePackage=" + javaPackage, "-PgameTitle=" + title);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** What keeps a new game from being made, or null; only plain letters may reach the command line. */
    static String newGameProblem(String name, String title, String javaPackage) {
        if (!name.matches("[a-z][a-z0-9]*(-[a-z0-9]+)*")) {
            return "The folder: lower-case words joined by '-'";
        }
        if (!title.matches("[A-Za-z0-9][A-Za-z0-9 .-]*")) {
            return "The title: letters, digits, spaces, '.' and '-'";
        }
        return javaPackage.matches("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+") ? null
                : "The package: at least two parts, such as com.example.mygame";
    }

    private static void centre() {
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() / 2f,
                ImGuiCond.Appearing, 0.5f, 0.5f);
    }

    // ---- For the scripted checks ----

    Workspace workspace() {
        return workspace;
    }

    Commands commands() {
        return commands;
    }

    Tabs tabs() {
        return tabs;
    }

    SearchBox search() {
        return search;
    }

    LogLines log() {
        return log;
    }

    GameHost host() {
        return host;
    }

    EmbeddedTools.PanelView view() {
        return view;
    }

    String error() {
        return error;
    }

    boolean busy() {
        return gradle.isRunning() || building || next != null || wanted != null && host != null;
    }

    WeakReference<ClassLoader> lastClasses() {
        return lastClasses;
    }

    /** Notes the window's size for the next start. */
    private void rememberWindow() {
        long window = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
        workspace.maximised = GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
        if (!workspace.maximised && Gdx.graphics.getWidth() >= 640 && Gdx.graphics.getHeight() >= 400) {
            workspace.width = Gdx.graphics.getWidth();
            workspace.height = Gdx.graphics.getHeight();
        }
    }

    @Override
    public void dispose() {
        gradle.stop();
        if (devices != null) {
            devices.stop();
        }
        rememberWindow();
        close();
        workspace.saveChanges();
        workspace.layout.write(ImGui.saveIniSettingsToMemory());
        LogConfig.removeSink(log);
        if (picture != null) {
            picture.dispose();
        }
        gl3.shutdown();
        glfw.shutdown();
        ImGui.destroyContext();
    }

    ExportPanel export() {
        return export;
    }

    DiskPanel disk() {
        return disk;
    }

    PlaySession play() {
        return play;
    }

    boolean gameChosen() {
        return gameChosen;
    }

    /** Hands the pointer to the copy whose picture it is on, and keys to the panel that was clicked last. */
    private final class ToGame extends InputAdapter {

        private boolean hand(GameHost to, Predicate<InputProcessor> event) {
            if (to == null || to != host && to != play.game() && to != second.host() || question != null) {
                return false;
            }
            try {
                return to.deliver(event);
            } catch (RuntimeException | LinkageError problem) {
                if (to == host) {
                    failed(problem);
                } else {
                    play.failed(problem, to.file());
                }
                return false;
            }
        }

        /** The copy whose picture the pointer is on, or null. */
        private GameHost under() {
            return play.view.hovered ? play.game() : second.view.hovered ? second.host() : view.hovered ? host : null;
        }

        private GameHost withKeys() {
            return play.view.focused ? play.game() : second.view.focused ? second.host() : view.focused ? host : null;
        }

        @Override
        public boolean touchDown(int x, int y, int pointer, int button) {
            GameHost to = under();
            pressedIn = to;
            return hand(to, p -> p.touchDown(x - to.left, y - to.top, pointer, button));
        }

        @Override
        public boolean touchUp(int x, int y, int pointer, int button) {
            GameHost to = pressedIn;
            pressedIn = null;
            return hand(to, p -> p.touchUp(x - to.left, y - to.top, pointer, button));
        }

        @Override
        public boolean touchDragged(int x, int y, int pointer) {
            GameHost to = pressedIn;
            return hand(to, p -> p.touchDragged(x - to.left, y - to.top, pointer));
        }

        @Override
        public boolean mouseMoved(int x, int y) {
            GameHost to = under();
            return hand(to, p -> p.mouseMoved(x - to.left, y - to.top));
        }

        @Override
        public boolean scrolled(float amountX, float amountY) {
            return hand(under(), p -> p.scrolled(amountX, amountY));
        }

        @Override
        public boolean keyDown(int key) {
            return hand(withKeys(), p -> p.keyDown(key));
        }

        @Override
        public boolean keyUp(int key) {
            hand(host, p -> p.keyUp(key));   // always, to both: a key must not stay down
            hand(second.host(), p -> p.keyUp(key));
            return hand(play.game(), p -> p.keyUp(key));
        }

        @Override
        public boolean keyTyped(char character) {
            return hand(withKeys(), p -> p.keyTyped(character));
        }
    }
}
