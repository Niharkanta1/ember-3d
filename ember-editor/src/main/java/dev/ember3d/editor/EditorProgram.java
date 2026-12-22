package dev.ember3d.editor;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.editor.KeptFile;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImVec2;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiWindowFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.internal.flag.ImGuiDockNodeFlags;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The editor's window (F3-102, ADR3-014): the start page, the open project's game in the Game panel, and around it the
 * dev tools and the map and prefab editor. An error in the project's code ends its game and nothing else; the open map
 * and its undo steps are kept here and given to the game loaded next.
 */
class EditorProgram extends ApplicationAdapter {

    static final String TITLE = "Ember3D Editor";
    private static final Log LOG = Log.get("editor");
    private static final String GAME_PANEL = "Game";
    private static final String QUESTION = "Unsaved changes";
    private static final String NEW_GAME = "New game";
    private static final float[] RED = {1f, 0.45f, 0.4f, 1f};

    private final ProjectList projects;
    private final GradleRunner gradle;
    private final String openAtStart;
    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private final EmbeddedTools.PanelView view = new EmbeddedTools.PanelView(GAME_PANEL);


    private ProjectFile project;    // the open one, whether its game runs or not
    private GameHost host;          // its game, while it runs
    private KeptFile kept;          // what was open when its game ended, until the next one has taken it
    private String error;           // why no game runs
    private boolean building;       // the open project
    private String creating;        // the folder name of the new game being made
    private WeakReference<ClassLoader> lastClasses;

    private Texture picture;
    private boolean layoutDone;
    private boolean pressedInside;  // a button went down on the picture: the game also gets the rest of the drag

    private String question;
    private String saveProblem;
    private Runnable afterQuestion;
    private boolean askNow;
    private Runnable next;          // to do before the next frame, outside of ImGui's

    private boolean newGameAsked;
    private final ImString newName = new ImString(41);
    private final ImString newTitle = new ImString(61);
    private final ImString newPackage = new ImString(100);
    private final ImBoolean buildOpen = new ImBoolean(true);
    private int shownLines;

    /** For the scripted checks: changes to a game's configuration. */
    Consumer<EngineConfig> configChange;
    /** For the scripted checks: moves ImGui's pointer. */
    Runnable beforePanels;

    /** @param openAtStart the folder name of a project to open at once, or null */
    EditorProgram(Path repo, ProjectList projects, String openAtStart) {
        this.projects = projects;
        this.gradle = new GradleRunner(repo);
        this.openAtStart = openAtStart;
        view.width = 960f;   // until the panel has been laid out
        view.height = 600f;
    }

    @Override
    public void create() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);   // keeping the layout is F3-118's
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
        io.setConfigWindowsMoveFromTitleBarOnly(true);   // a drag in the picture must not move the panel
        io.getFonts().addFontDefaultVector();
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
        projects.opened(next);
        buildOrLoad();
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
        long start = System.nanoTime();
        GameHost started = new GameHost(project, (int) view.width, (int) view.height);
        started.left = (int) view.x;
        started.top = (int) view.y;
        try {
            started.open(ClasspathFile.read(project.classpathFile()), view, configChange);
            if (kept != null) {
                started.inside(() -> started.tools().restore(kept));
                kept = null;
            }
            host = started;
            LOG.info(project.name() + " runs after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        } catch (Exception | LinkageError problem) {
            lastClasses = started.close();
            failed(problem);
        }
    }

    /** Ends the game and keeps what was open in it. */
    private void endGame() {
        if (host == null) {
            return;
        }
        try {
            host.inside(() -> kept = host.tools().keep());
        } catch (RuntimeException | LinkageError e) {
            LOG.error("The open file could not be kept", e);
        }
        lastClasses = host.close();
        host = null;
        pressedInside = false;
    }

    /** An exception out of the project's code. */
    private void failed(Throwable problem) {
        LOG.error(project.name() + " failed", problem);
        error = GameHost.describe(problem, project.id());
        endGame();
    }

    /** Back to the start page. What is not saved is lost. */
    void close() {
        endGame();
        kept = null;
        project = null;
        building = false;
        error = null;
    }

    private boolean unsaved() {
        KeptFile file = openFile();
        return file != null && file.unsaved();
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
        if (!unsaved()) {
            next = action;
            return;
        }
        question = openFile().id() + " has changes that are not saved.";
        saveProblem = null;
        afterQuestion = action;
        askNow = true;
    }

    /** The window's cross was clicked. Returns whether the window may close now. */
    boolean closeRequested() {
        if (!unsaved()) {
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
        if (host != null) {
            try {
                host.render();
                copyPicture();
                if (host.exitAsked()) {   // its Quit button: back to editing, over a new start of the game
                    endGame();
                    if (kept != null) {
                        kept.setEditing(true);
                    }
                    load();
                }
            } catch (RuntimeException | LinkageError | StackOverflowError problem) {
                failed(problem);
            }
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        gl3.newFrame();
        glfw.newFrame();
        if (beforePanels != null) {
            beforePanels.run();
        }
        ImGui.newFrame();
        panels();
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
    }

    private void followGradle() {
        Boolean result = gradle.poll();
        if (result == null) {
            return;
        }
        if (creating != null) {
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
                error = "The build failed; the Build panel says why."
                        + (host == null ? "" : " The game goes on with its last classes.");
            }
        }
    }

    /** The game drew into the window's lower left corner; the panel shows a copy of that. */
    private void copyPicture() {
        if (picture == null || picture.getWidth() != host.width() || picture.getHeight() != host.height()) {
            if (picture != null) {
                picture.dispose();
            }
            picture = new Texture(host.width(), host.height(), Pixmap.Format.RGB888);
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
        picture.bind(0);
        Gdx.gl.glCopyTexSubImage2D(GL20.GL_TEXTURE_2D, 0, 0, 0, 0, 0, picture.getWidth(), picture.getHeight());
    }

    private void panels() {
        int dock = ImGui.dockSpaceOverViewport();
        if (!layoutDone) {
            layoutDone = true;
            layout(dock);
        }
        menuBar();
        gamePanel();
        buildPanel();
        if (host != null) {
            try {
                host.inside(host.tools()::draw);
            } catch (RuntimeException | LinkageError problem) {
                failed(problem);
            }
        }
        question();
        newGame();
        ImGuiIO io = ImGui.getIO();
        if (io.getKeyCtrl() && Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            next = this::reload;
        }
        if (host != null && question == null && Gdx.input.isKeyJustPressed(Input.Keys.F2)) {
            host.inside(host.tools()::toggleEditor);
        }
    }

    /** Where the panels stand at first. */
    private static void layout(int dock) {
        imgui.internal.ImGui.dockBuilderRemoveNode(dock);
        imgui.internal.ImGui.dockBuilderAddNode(dock, ImGuiDockNodeFlags.DockSpace);
        imgui.internal.ImGui.dockBuilderSetNodeSize(dock, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        ImInt rest = new ImInt(dock);
        int left = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Left, 0.19f, null, rest);
        int right = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Right, 0.26f, null, rest);
        int down = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Down, 0.22f, null, rest);
        ImInt upperLeft = new ImInt(left);
        int lowerLeft = imgui.internal.ImGui.dockBuilderSplitNode(left, ImGuiDir.Down, 0.45f, null, upperLeft);
        for (String name : List.of("Entities", "Map###editorMap")) {
            imgui.internal.ImGui.dockBuilderDockWindow(name, upperLeft.get());
        }
        imgui.internal.ImGui.dockBuilderDockWindow("Open", lowerLeft);
        for (String name : List.of("Inspector", "Object###editorObject", "Components###editorComponents",
                "Place###editorPlace", "Lighting", "Shaders", "Camera", "Animation")) {
            imgui.internal.ImGui.dockBuilderDockWindow(name, right);
        }
        for (String name : List.of("Build", "Time", "Frame", "Events", "Assets", "Debug draw")) {
            imgui.internal.ImGui.dockBuilderDockWindow(name, down);
        }
        imgui.internal.ImGui.dockBuilderDockWindow(GAME_PANEL, rest.get());
        imgui.internal.ImGui.dockBuilderFinish(dock);
    }

    private void menuBar() {
        if (!ImGui.beginMainMenuBar()) {
            return;
        }
        if (ImGui.beginMenu("Project")) {
            if (ImGui.beginMenu("Open")) {
                projectList();
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New game...", "", false, !gradle.isRunning())) {
                newGameAsked = true;
            }
            if (ImGui.menuItem("Reload changed code", "Ctrl+R", false, project != null && !gradle.isRunning())) {
                next = this::reload;
            }
            if (ImGui.menuItem("Close", "", false, project != null)) {
                whenSaved(this::close);
            }
            ImGui.separator();
            if (ImGui.menuItem("Exit")) {
                whenSaved(() -> Gdx.app.exit());
            }
            ImGui.endMenu();
        }
        ImGui.endMainMenuBar();   // the dev tools add theirs to the same bar
    }

    private void projectList() {
        for (ProjectFile p : List.copyOf(projects.projects())) {
            if (ImGui.selectable(p.name() + "##" + p.id(), project != null && p.folder().equals(project.folder()))) {
                whenSaved(() -> open(p));
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(p.folder().toString());
            }
        }
    }

    private void gamePanel() {
        ImGui.begin(GAME_PANEL, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse);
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
                    ImGui.textColored(RED[0], RED[1], RED[2], RED[3], text);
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
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, RED[0], RED[1], RED[2], RED[3]);
            ImGui.textWrapped(error);
            ImGui.popStyleColor();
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
        ImGui.text("Open a game or demo");
        if (error != null) {
            ImGui.textColored(RED[0], RED[1], RED[2], RED[3], error);
        }
        ImGui.separator();
        projectList();
        for (String problem : projects.problems()) {
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, RED[0], RED[1], RED[2], RED[3]);
            ImGui.textWrapped(problem);
            ImGui.popStyleColor();
        }
        ImGui.separator();
        ImGui.beginDisabled(gradle.isRunning());
        if (ImGui.button("New game...")) {
            newGameAsked = true;
        }
        ImGui.endDisabled();
    }

    private void buildPanel() {
        if (!buildOpen.get()) {
            return;
        }
        if (ImGui.begin("Build", buildOpen)) {
            List<String> lines = gradle.lines();
            if (lines.isEmpty()) {
                ImGui.textDisabled("Nothing was built yet: the classes on disk are up to date");
            }
            for (String line : lines) {
                ImGui.textUnformatted(line);
            }
            if (lines.size() != shownLines) {
                shownLines = lines.size();
                ImGui.setScrollHereY(1f);
            }
        }
        ImGui.end();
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
            ImGui.textColored(RED[0], RED[1], RED[2], RED[3], "Not saved: " + saveProblem);
        }
        boolean go = false;
        boolean end = false;
        if (ImGui.button("Save")) {
            saveProblem = save();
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

    /** Writes the open file. Returns why it could not, or null. */
    String save() {
        try {
            openFile().save(project.assets());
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
        return gradle.isRunning() || building || next != null;
    }

    WeakReference<ClassLoader> lastClasses() {
        return lastClasses;
    }

    @Override
    public void dispose() {
        gradle.stop();
        endGame();
        if (picture != null) {
            picture.dispose();
        }
        gl3.shutdown();
        glfw.shutdown();
        ImGui.destroyContext();
    }

    /** Hands the pointer to the game while it is on the picture, and keys while the Game panel was clicked last. */
    private final class ToGame extends InputAdapter {

        private boolean hand(boolean wanted, Predicate<InputProcessor> event) {
            if (!wanted || host == null || question != null) {
                return false;
            }
            try {
                return host.deliver(event);
            } catch (RuntimeException | LinkageError problem) {
                failed(problem);
                return false;
            }
        }

        private int x(int x) {
            return x - host.left;
        }

        private int y(int y) {
            return y - host.top;
        }

        @Override
        public boolean touchDown(int x, int y, int pointer, int button) {
            pressedInside = view.hovered;
            return hand(view.hovered, p -> p.touchDown(x(x), y(y), pointer, button));
        }

        @Override
        public boolean touchUp(int x, int y, int pointer, int button) {
            boolean wanted = pressedInside;
            pressedInside = false;
            return hand(wanted, p -> p.touchUp(x(x), y(y), pointer, button));
        }

        @Override
        public boolean touchDragged(int x, int y, int pointer) {
            return hand(pressedInside, p -> p.touchDragged(x(x), y(y), pointer));
        }

        @Override
        public boolean mouseMoved(int x, int y) {
            return hand(view.hovered, p -> p.mouseMoved(x(x), y(y)));
        }

        @Override
        public boolean scrolled(float amountX, float amountY) {
            return hand(view.hovered, p -> p.scrolled(amountX, amountY));
        }

        @Override
        public boolean keyDown(int key) {
            return hand(view.focused, p -> p.keyDown(key));
        }

        @Override
        public boolean keyUp(int key) {
            return hand(true, p -> p.keyUp(key));   // always: a key must not stay down
        }

        @Override
        public boolean keyTyped(char character) {
            return hand(view.focused, p -> p.keyTyped(character));
        }
    }
}
