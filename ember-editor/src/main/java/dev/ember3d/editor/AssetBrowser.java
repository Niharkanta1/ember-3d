package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import dev.ember3d.core.Log;
import dev.ember3d.tools.assets.Importer;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDragDropFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * The asset browser (F3-106): the open project's assets in their folders with thumbnails; finds, imports, renames and
 * deletes them, says where they are used, and is where they are dragged from. Reads the files on a thread of its own,
 * and again whenever one of them has changed.
 */
final class AssetBrowser {

    static final String NAME = "Asset browser";
    /** What ImGui calls a dragged asset; its ID is the content. The panels of the dev tools take it too. */
    static final String DRAGGED = "ember.asset";
    private static final Log LOG = Log.get("editor");
    private static final Set<String> OPENED = Set.of("model", "prefab", "map", "material", "environment", "tile map",
            "tile set", "dungeon", "terrain", "effect", "trail", "shader");
    private static final Set<String> VIEWED = Set.of("png", "jpg", "jpeg", "json", "txt", "glsl", "vert", "frag");
    private static final String RENAME = "Rename asset";
    private static final String DELETE = "Delete asset";
    private static final String DETAIL = "Simpler models";
    private static final long LOOK_AGAIN = 2_000_000_000L;
    private static final int MOST_LINES = 14;

    /** What the browser needs of the program around it. */
    interface Program {
        void open(String id);

        /** Does it before the next frame, once the changes in these of the open files are saved or given up. */
        void whenSaved(List<String> ids, Runnable action);

        /** Files were renamed or deleted: loads the game again, with the open files under their new names. */
        void changed(Set<String> ids, Map<String, String> renamed);

        /** Shows the uses of an asset in the panel for them (F3-168). */
        void showUses(String id);

        /** Whether an asset's file is a text for the code editor. */
        boolean isText(String id);

        void openInCodeEditor(String id);

        /** Whether the running game has a component of this name. */
        boolean hasComponent(String name);
    }

    private final Program program;
    private final Workspace workspace;
    private final Thumbnails thumbnails = new Thumbnails();
    private final FileChooser chooser = new FileChooser();
    private final ImportPanel importing;
    private final DetailPanel detail;
    private final ImString search = new ImString(80);
    private final ImString newName = new ImString(100);
    private final int[] size = new int[1];
    private final Deque<AssetFiles.Rename> renames = new ArrayDeque<>();
    /** For the checks: what moves a file to the recycle bin. */
    Predicate<Path> trash = AssetFiles::toRecycleBin;

    private ProjectFile project;
    private volatile List<Path> sources = List.of();   // of the other modules it is made of
    private ExecutorService reader;
    private volatile AssetIndex next;    // set by the reader, taken by follow()
    private volatile String nextProblem;
    private volatile boolean looking;
    private volatile boolean codeChanged;
    private volatile long seen;          // what the files looked like when they were read last
    private long looked;
    private AssetIndex index;
    private String problem;
    private List<String> leaks = List.of();
    private List<String> folders = List.of();
    private List<AssetInfo> shown = List.of();
    private String shownFor;
    private String type = "";
    private String folder = "";
    private String chosen;               // the ID
    private String showing;              // the ID to scroll to, or null
    private String popup;                // to open in this frame
    private String popupProblem;
    private boolean popupDone;           // closes the open question
    /** An asset is held over the scene, which shows it: no label over it. */
    boolean overScene;
    private List<AssetIndex.Use> popupUses = List.of();
    /** For the scripted checks: where the chosen asset is on the screen. */
    final float[] chosenAt = new float[2];
    private Object held;                 // ImGui keeps only a weak reference to what is dragged

    AssetBrowser(Program program, Workspace workspace) {
        this.program = program;
        this.workspace = workspace;
        importing = new ImportPanel(workspace, chooser);
        detail = new DetailPanel(workspace, chooser);
    }

    void open(ProjectFile file) {
        close();
        project = file;
        reader = Executors.newSingleThreadExecutor(code -> {
            Thread thread = new Thread(code, "editor-assets");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** The project was built: the folders its code is in are known, and its code may have changed. */
    void sources(List<Path> folders) {
        sources = folders;
        codeChanged = true;
        looked = 0;
    }

    void close() {
        sources = List.of();
        importing.stop();
        if (reader != null) {
            reader.shutdownNow();
            reader = null;
        }
        thumbnails.clear();
        project = null;
        index = null;
        next = null;
        nextProblem = null;
        problem = null;
        looking = false;
        seen = 0;
        looked = 0;
        leaks = List.of();
        folders = List.of();
        shown = List.of();
        shownFor = null;
        type = "";
        folder = "";
        chosen = null;
        renames.clear();
    }

    // ---- Following the files ----

    /** Once a frame, also while the panel is closed. */
    void follow() {
        chooser.follow();
        if (project == null) {
            return;
        }
        Importer.Result done = importing.follow();
        if (done != null) {
            looked = 0;
            for (Importer.Item item : done.items()) {
                if (item.ok() && item.id() != null) {
                    folder = "";
                    search.set("");
                    type = "";
                    chosen = item.id();
                    showing = chosen;
                    break;
                }
            }
        }
        if (detail.follow()) {
            looked = 0;
        }
        if (next != null) {
            AssetIndex now = next;
            next = null;
            take(now);
        }
        if (nextProblem != null) {
            problem = nextProblem;
            nextProblem = null;
        }
        if (!looking && !importing.isRunning() && !detail.isRunning() && System.nanoTime() - looked > LOOK_AGAIN) {
            looked = System.nanoTime();
            looking = true;
            ProjectFile of = project;
            reader.execute(() -> look(of));
        }
        thumbnails.upload();
    }

    private void look(ProjectFile of) {
        try {
            long now = signature(of.assets());
            if (now != seen || codeChanged) {
                codeChanged = false;
                next = AssetIndex.read(of.assets(), of.folder(), sources);
                seen = now;
            }
        } catch (IOException | RuntimeException e) {
            nextProblem = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            looking = false;
        }
    }

    /** Another number when any file came, went or was written. */
    private static long signature(Path folder) throws IOException {
        long out = 17;
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.toList()) {
                if (Files.isRegularFile(file) && !file.toString().endsWith(".part")) {
                    out = out * 31 + file.hashCode();
                    out = out * 31 + Files.getLastModifiedTime(file).toMillis();
                    out = out * 31 + Files.size(file);
                }
            }
        }
        return out;
    }

    private void take(AssetIndex now) {
        index = now;
        problem = null;
        folders = now.folders();
        shownFor = null;
        List<String> before = leaks;
        leaks = now.leaks();
        leaks.stream().filter(l -> !before.contains(l)).limit(5).forEach(l -> LOG.warn(l
                + ", which is not in git: others will not have it"));
        if (!folder.isEmpty() && !folders.contains(folder)) {
            folder = "";
        }
        thumbnails.follow(now, project.folder().resolve("build/editor/thumbs"));
    }

    /** For the scripted checks. */
    Program program() {
        return program;
    }

    AssetIndex index() {
        return index;
    }

    Thumbnails thumbnails() {
        return thumbnails;
    }

    /** Asks for a file with the system's window, for the panels of the game's editor (F3-114). */
    void chooseFile(String title, String save, List<String> endings, Consumer<Path> then) {
        FileNameExtensionFilter filter = new FileNameExtensionFilter(String.join(", ", endings),
                endings.toArray(new String[0]));
        if (save != null) {
            chooser.save(title, save, filter, then);
        } else {
            chooser.ask(title, false, filter, files -> then.accept(files.get(0)));
        }
    }

    /** Draws an asset's thumbnail, for the panels of the game's editor; false when there is none yet (F3-107). */
    boolean picture(String id, float size) {
        AssetInfo asset = index == null ? null : index.get(id);
        Texture texture = asset == null ? null : thumbnails.of(asset);
        if (texture == null) {
            return false;
        }
        float by = Math.min(size / texture.getWidth(), size / texture.getHeight());
        float w = texture.getWidth() * by;
        float h = texture.getHeight() * by;
        float x = ImGui.getCursorScreenPosX() + (size - w) / 2f;
        float y = ImGui.getCursorScreenPosY() + (size - h) / 2f;
        ImGui.getWindowDrawList().addImage(texture.getTextureObjectHandle(), x, y, x + w, y + h);
        ImGui.dummy(size, size);
        return true;
    }

    ImportPanel importing() {
        return importing;
    }

    /** Files were dropped on the window, or chosen. */
    void bring(List<Path> files) {
        if (project == null) {
            LOG.warn("Open a project first; files are imported into its assets");
        } else {
            importing.show(files);
        }
    }

    void chooseFiles() {
        chooser.ask("Import into " + project.name(), true, ImportPanel.filter(), this::bring);
    }

    // ---- The panel ----

    /** The Import window, which is open beside every panel. */
    void drawImport() {
        if (project != null) {
            importing.draw(project.assets(), program.hasComponent("RigidBody"), this::show);
        }
    }

    /** Shows an asset in its folder. */
    void show(String id) {
        AssetInfo info = index == null ? null : index.get(id);
        if (info != null) {
            search.set("");
            type = "";
            folder = info.folder();
            chosen = id;
            showing = id;
        }
    }

    void draw() {
        if (project == null) {
            ImGui.textDisabled("Open a game or demo");
            return;
        }
        if (index == null) {
            ImGui.textDisabled(problem == null ? "Reading the assets..." : problem);
            return;
        }
        bar();
        float em = ImGui.getFontSize();
        if (ImGui.beginChild("assetFolders", 11f * em, 0f, true)) {
            folderTree();
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("assetGrid", 0f, 0f, true)) {
            grid();
        }
        ImGui.endChild();
        popups();
    }

    private void bar() {
        float em = ImGui.getFontSize();
        ImGui.beginDisabled(importing.isRunning());
        if (ImGui.button("Import...")) {
            chooseFiles();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.setNextItemWidth(12f * em);
        ImGui.inputTextWithHint("##assetSearch", "search", search);
        ImGui.sameLine();
        ImGui.setNextItemWidth(8f * em);
        if (ImGui.beginCombo("##assetType", type.isEmpty() ? "all types" : type)) {
            if (ImGui.selectable("all types", type.isEmpty())) {
                type = "";
            }
            for (String each : index.types()) {
                if (ImGui.selectable(each, each.equals(type))) {
                    type = each;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(6f * em);
        size[0] = workspace.thumbnails;
        if (ImGui.sliderInt("##assetSize", size, 30, 100, "size %d%%")) {
            workspace.thumbnails = size[0];
        }
        if (!renames.isEmpty()) {
            ImGui.sameLine();
            if (ImGui.button("Undo rename")) {
                undoRename();
            }
            if (!renames.isEmpty() && ImGui.isItemHovered()) {
                ImGui.setTooltip(renames.peek().newId() + " is called " + renames.peek().oldId()
                        + " again, everywhere");
            }
        }
        ImGui.sameLine();
        ImGui.textDisabled(shown.size() + (shown.size() == 1 ? " asset" : " assets"));
        if (!leaks.isEmpty()) {
            ImGui.sameLine();
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, leaks.size() + " private in use");
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip("Files in git use assets that are not; others will not have them:\n"
                        + String.join("\n", leaks.subList(0, Math.min(MOST_LINES, leaks.size()))));
            }
        }
        if (problem != null) {
            ImGui.sameLine();
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
    }

    private void folderTree() {
        int flags = ImGuiTreeNodeFlags.OpenOnArrow | ImGuiTreeNodeFlags.SpanAvailWidth;
        ImGui.setNextItemOpen(true, ImGuiCond.Once);
        boolean open = ImGui.treeNodeEx("assets", flags | (folder.isEmpty() ? ImGuiTreeNodeFlags.Selected : 0));
        if (ImGui.isItemClicked()) {
            folder = "";
        }
        if (open) {
            folders("");
            ImGui.treePop();
        }
    }

    private void folders(String above) {
        for (String each : folders) {
            int slash = each.lastIndexOf('/');
            if (!above.equals(slash < 0 ? "" : each.substring(0, slash))) {
                continue;
            }
            boolean leaf = folders.stream().noneMatch(f -> f.startsWith(each + "/"));
            int flags = ImGuiTreeNodeFlags.OpenOnArrow | ImGuiTreeNodeFlags.SpanAvailWidth
                    | (leaf ? ImGuiTreeNodeFlags.Leaf : 0) | (each.equals(folder) ? ImGuiTreeNodeFlags.Selected : 0);
            if (!folder.equals(each) && folder.startsWith(each + "/") && showing != null) {
                ImGui.setNextItemOpen(true);
            }
            boolean open = ImGui.treeNodeEx(each.substring(slash + 1) + "###" + each, flags);
            if (ImGui.isItemClicked()) {
                folder = each;
            }
            if (open) {
                folders(each);
                ImGui.treePop();
            }
        }
    }

    private void collect() {
        String wanted = search.get() + "|" + type + "|" + folder;
        if (!wanted.equals(shownFor)) {
            shownFor = wanted;
            shown = index.find(search.get(), type).stream().filter(a -> folder.isEmpty()
                    || a.path().startsWith(folder + "/")).toList();
        }
    }

    /** Only the rows in view are drawn, and only their thumbnails are made. */
    private void grid() {
        collect();
        float em = ImGui.getFontSize();
        float picture = ThumbnailMaker.SIZE * workspace.thumbnails / 100f * em / 15f;
        float wide = picture + 0.6f * em;
        float high = picture + ImGui.getTextLineHeight() + 0.9f * em;
        int columns = Math.max(1, (int) (ImGui.getContentRegionAvailX() / wide));
        int rows = (shown.size() + columns - 1) / columns;
        float top = ImGui.getCursorPosY();
        if (showing != null) {
            for (int i = 0; i < shown.size(); i++) {
                if (shown.get(i).id().equals(showing)) {
                    ImGui.setScrollY(Math.max(0f, i / columns * high - high / 2f));
                }
            }
            showing = null;
        }
        int first = Math.max(0, (int) (ImGui.getScrollY() / high));
        int last = Math.min(rows, (int) ((ImGui.getScrollY() + ImGui.getWindowHeight()) / high) + 1);
        float left = ImGui.getCursorPosX();
        for (int i = first * columns; i < Math.min(shown.size(), last * columns); i++) {
            ImGui.setCursorPos(left + i % columns * wide, top + i / columns * high);
            ImGui.pushID(shown.get(i).id());
            tile(shown.get(i), picture, wide, high);
            ImGui.popID();
        }
        ImGui.setCursorPosY(top + rows * high);
        ImGui.dummy(1f, 1f);
        if (shown.isEmpty()) {
            ImGui.textDisabled(index.all().isEmpty() ? "No assets yet: drop files onto the window"
                    : "Nothing here has this name and type");
        }
    }

    private void tile(AssetInfo asset, float picture, float wide, float high) {
        float em = ImGui.getFontSize();
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        if (ImGui.selectable("##tile", asset.id().equals(chosen), 0, wide - 0.3f * em, high - 0.3f * em)) {
            chosen = asset.id();
        }
        if (asset.id().equals(chosen)) {
            chosenAt[0] = x + picture / 2f;
            chosenAt[1] = y + picture / 2f;
        }
        boolean hovered = ImGui.isItemHovered();
        if (hovered && ImGui.isMouseDoubleClicked(0)) {
            open(asset);
        }
        if (ImGui.beginDragDropSource(ImGuiDragDropFlags.SourceNoPreviewTooltip)) {
            chosen = asset.id();
            held = asset.id();
            ImGui.setDragDropPayload(DRAGGED, held);
            ImGui.endDragDropSource();
            if (!overScene) {
                ImGui.setTooltip(asset.id());
            }
        }
        ImDrawList draw = ImGui.getWindowDrawList();
        float px = x + 0.15f * em;
        float py = y + 0.15f * em;
        Texture texture = thumbnails.of(asset);
        if (texture != null) {
            float by = Math.min(picture / texture.getWidth(), picture / texture.getHeight());
            by = asset.type().equals("texture") ? Math.min(by, 3f) : by;
            float w = texture.getWidth() * by;
            float h = texture.getHeight() * by;
            draw.addImage(texture.getTextureObjectHandle(), px + (picture - w) / 2f, py + (picture - h) / 2f,
                    px + (picture + w) / 2f, py + (picture + h) / 2f);
        } else {
            draw.addRect(px, py, px + picture, py + picture, ImGui.getColorU32(ImGuiCol.Border), 4f);
            draw.addText(px + (picture - ImGui.calcTextSizeX(asset.type())) / 2f, py + picture / 2f - 0.5f * em,
                    ImGui.getColorU32(ImGuiCol.TextDisabled), asset.type());
        }
        if (asset.isPrivate() || asset.isMissing()) {
            String mark = asset.isMissing() ? "missing" : "private";
            int colour = asset.isMissing() ? ImGui.getColorU32(1f, 0.45f, 0.4f, 1f)
                    : ImGui.getColorU32(1f, 0.8f, 0.3f, 1f);
            draw.addRectFilled(px, py, px + ImGui.calcTextSizeX(mark) + 0.4f * em, py + 1.1f * em,
                    ImGui.getColorU32(0f, 0f, 0f, 0.7f), 3f);
            draw.addText(px + 0.2f * em, py, colour, mark);
        }
        String name = name(asset);
        while (name.length() > 4 && ImGui.calcTextSizeX(name) > wide - 0.4f * em) {
            name = name.substring(0, name.length() - (name.endsWith("...") ? 4 : 1)) + "...";
        }
        draw.addText(px, py + picture + 0.2f * em, ImGui.getColorU32(ImGuiCol.Text), name);
        if (hovered && ImGui.getDragDropPayload() == null) {
            tooltip(asset);
        }
        menu(asset);
    }

    /** The ID without its type, which the picture and the folder say already. */
    private static String name(AssetInfo asset) {
        String id = asset.id();
        int dot = id.indexOf('.');
        return dot > 0 && dot < id.length() - 1 ? id.substring(dot + 1) : id;
    }

    private void tooltip(AssetInfo asset) {
        int uses = index.usesOf(asset.id()).size();
        String why = thumbnails.problem(asset.id());
        ImGui.setTooltip(asset.id() + "\n" + asset.path() + "\n" + asset.type()
                + (asset.isMissing() ? ", its file is missing" : ", " + size(asset.bytes()))
                + "\n" + (uses == 0 ? "not used by a file of the game" : uses == 1 ? "used once" : "used " + uses
                + " times") + (asset.isPrivate() ? "\nprivate: .gitignore keeps it out of git" : "")
                + (why == null ? "" : "\nno picture: " + why));
    }

    private static String size(long bytes) {
        return bytes < 1024 ? bytes + " bytes" : bytes < 1024 * 1024 ? bytes / 1024 + " KB"
                : String.format(Locale.ROOT, "%.1f MB", bytes / 1048576f);
    }

    private void menu(AssetInfo asset) {
        if (!ImGui.beginPopupContextItem("assetMenu")) {
            return;
        }
        chosen = asset.id();
        if (ImGui.menuItem("Open")) {
            open(asset);
        }
        if (ImGui.menuItem("Where it is used...")) {
            program.showUses(asset.id());
        }
        if (ImGui.menuItem("Rename...", "", false, !asset.isMissing())) {
            askForName(asset.id());
        }
        if (ImGui.menuItem("Delete...")) {
            ask(DELETE);
        }
        if (asset.type().equals("model") && ImGui.menuItem("Make simpler models...", "", false, !asset.isMissing())) {
            askForDetail(asset.id());
        }
        ImGui.separator();
        if (ImGui.menuItem("Open in code editor", "", false, !asset.isMissing() && program.isText(asset.id()))) {
            program.openInCodeEditor(asset.id());
        }
        if (ImGui.menuItem("Copy its ID")) {
            ImGui.setClipboardText(asset.id());
        }
        if (ImGui.menuItem("Show its folder")) {
            Gdx.net.openURI(project.assets().resolve(asset.folder()).toUri().toString());
        }
        ImGui.endPopup();
    }

    private void open(AssetInfo asset) {
        String ending = asset.path().substring(asset.path().lastIndexOf('.') + 1);
        boolean byHand = asset.type().equals("shader") && !Files.exists(project.assets().resolve(
                asset.path().replaceAll("\\.shader\\.json$", ".graph.json")));
        if (OPENED.contains(asset.type()) && !asset.isMissing() && !byHand) {
            program.open(asset.id());
        } else if (VIEWED.contains(ending) && !asset.isMissing()) {
            Gdx.net.openURI(project.assets().resolve(asset.path()).toUri().toString());
        } else {
            LOG.info("The editor cannot open " + asset.id());
        }
    }

    // ---- Renaming and deleting ----

    /** Opens the question for a new name. */
    void askForName(String id) {
        chosen = id;
        newName.set(AssetFiles.stem(index.get(id).path()));
        ask(RENAME);
    }

    /** Opens the question whether to delete. */
    void askToDelete(String id) {
        chosen = id;
        ask(DELETE);
    }

    /** Opens the question how simple the models for far away are to be (F3-159). */
    void askForDetail(String id) {
        chosen = id;
        String path = index.get(id).path();
        int dot = path.lastIndexOf('.');
        detail.show(id, Files.exists(project.assets().resolve(path.substring(0, dot) + "-middle" + path.substring(dot)))
                || Files.exists(project.assets().resolve(path.substring(0, dot) + "-far" + path.substring(dot))));
        ask(DETAIL);
    }

    DetailPanel detail() {
        return detail;
    }

    private void ask(String which) {
        popup = which;
        popupProblem = null;
        popupUses = index.usesOf(chosen);
    }

    private void popups() {
        if (popup != null) {
            ImGui.openPopup(popup);
            popup = null;
        }
        for (String each : List.of(RENAME, DELETE, DETAIL)) {
            ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() / 2f,
                    ImGuiCond.Appearing, 0.5f, 0.5f);
            if (ImGui.beginPopupModal(each, ImGuiWindowFlags.AlwaysAutoResize)) {
                if (popupDone) {
                    ImGui.closeCurrentPopup();
                }
                switch (each) {
                    case RENAME -> renameQuestion();
                    case DELETE -> deleteQuestion();
                    default -> {
                        detail.draw(project.assets());
                        cancel("Close");
                    }
                }
                ImGui.endPopup();
            }
        }
        popupDone = false;
    }

    private void renameQuestion() {
        ImGui.text("Rename " + chosen);
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(22f * ImGui.getFontSize());
        ImGui.inputText("##newName", newName);
        boolean enter = ImGui.isKeyPressed(ImGuiKey.Enter);
        long data = popupUses.stream().filter(u -> u.kind() == AssetIndex.Kind.DATA).map(AssetIndex.Use::file)
                .distinct().count();
        ImGui.textDisabled(data == 0 ? "No map, prefab or other file names it" : "Also changes " + data
                + (data == 1 ? " file that names it" : " files that name it"));
        List<AssetIndex.Use> others = popupUses.stream().filter(u -> u.kind() != AssetIndex.Kind.DATA).toList();
        if (!others.isEmpty()) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, "The code or a Blender file names it too. Change these by hand,\n"
                    + "or the game may not run:");
            lines(others);
        }
        problemLine();
        if (ImGui.button("Rename") || enter) {
            rename(chosen, newName.get().trim());
        }
        cancel("Cancel");
    }

    private void deleteQuestion() {
        ImGui.text("Move " + chosen + " to the recycle bin?");
        if (popupUses.isEmpty()) {
            ImGui.textDisabled("No file of the game names it");
        } else {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, "It is used in " + popupUses.size() + (popupUses.size() == 1
                    ? " place, which will miss it:" : " places, which will miss it:"));
            lines(popupUses);
        }
        problemLine();
        if (ImGui.button("Move to the recycle bin")) {
            delete(chosen);
        }
        cancel("Keep it");
    }

    private static void lines(List<AssetIndex.Use> uses) {
        uses.subList(0, Math.min(MOST_LINES, uses.size())).forEach(u -> ImGui.bulletText(u.toString()));
        if (uses.size() > MOST_LINES) {
            ImGui.textDisabled("and " + (uses.size() - MOST_LINES) + " more");
        }
    }

    private void problemLine() {
        if (popupProblem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, popupProblem);
        }
    }

    private static void cancel(String word) {
        ImGui.sameLine();
        if (ImGui.button(word) || ImGui.isKeyPressed(ImGuiKey.Escape)) {
            ImGui.closeCurrentPopup();
        }
    }

    /** Renames an asset everywhere, after a look whether it can be done. */
    void rename(String id, String name) {
        AssetFiles.Rename planned;
        try {
            planned = AssetFiles.rename(index, id, name);
        } catch (IOException e) {
            popupProblem = e.getMessage();
            return;
        }
        popupDone = true;
        program.whenSaved(documents(planned), () -> {
            try {
                // Read anew: saving has changed files.
                AssetFiles.Rename rename = AssetFiles.rename(AssetIndex.read(project.assets(), project.folder(),
                        sources), id, name);
                rename.apply();
                renames.push(rename);
                LOG.info("Renamed " + id + " to " + rename.newId() + " in " + (rename.texts().size() - 1)
                        + " other files");
                rename.byHand().forEach(u -> LOG.warn(u + " still names " + id));
                after(documents(rename), Map.of(id, rename.newId()), rename.newId());
            } catch (IOException e) {
                LOG.error("Not renamed: " + e.getMessage(), e);
            }
        });
    }

    /** Takes the last rename back, in all files. */
    void undoRename() {
        AssetFiles.Rename last = renames.pop();
        List<String> open = documents(last);
        open.add(last.newId());
        program.whenSaved(open, () -> {
            try {
                last.undo();
                LOG.info(last.newId() + " is called " + last.oldId() + " again");
                after(open, Map.of(last.newId(), last.oldId()), last.oldId());
            } catch (IOException e) {
                LOG.error("The rename of " + last.oldId() + " cannot be taken back: " + e.getMessage(), e);
            }
        });
    }

    private void delete(String id) {
        popupDone = true;
        program.whenSaved(List.of(), () -> {
            try {
                AssetFiles.delete(AssetIndex.read(project.assets(), project.folder(), sources), id, trash);
                LOG.info("Moved " + id + " to the recycle bin");
                after(List.of(id), Map.of(), null);
            } catch (IOException e) {
                LOG.error("Not deleted: " + e.getMessage(), e);
            }
        });
    }

    private void after(List<String> ids, Map<String, String> renamed, String choose) {
        looked = 0;
        chosen = choose;
        showing = choose;
        program.changed(new TreeSet<>(ids), renamed);
    }

    /** The assets whose files a rename touches. */
    private List<String> documents(AssetFiles.Rename rename) {
        List<String> out = new ArrayList<>(List.of(rename.oldId()));
        for (String file : rename.changedFiles()) {
            AssetInfo info = index.ofFile(file);
            if (info != null) {
                out.add(info.id());
            }
        }
        return out;
    }
}
