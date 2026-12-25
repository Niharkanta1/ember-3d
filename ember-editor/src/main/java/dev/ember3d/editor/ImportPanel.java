package dev.ember3d.editor;

import dev.ember3d.core.Log;
import dev.ember3d.tools.assets.BlenderFinder;
import dev.ember3d.tools.assets.Importer;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImBoolean;
import imgui.type.ImFloat;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.filechooser.FileNameExtensionFilter;

/** The Import window (F3-106): what comes in and how, then what became of each file. Imports on a thread of its own. */
final class ImportPanel {

    private static final Log LOG = Log.get("editor");
    static final String TITLE = "Import";

    private final Workspace workspace;
    private final FileChooser chooser;
    private final ImBoolean open = new ImBoolean();
    private final ImString into = new ImString(80);
    private final ImFloat scale = new ImFloat(1f);
    private final ImBoolean toBase = new ImBoolean();
    private final ImBoolean corners = new ImBoolean();
    private final ImBoolean replace = new ImBoolean();
    private final ImBoolean music = new ImBoolean();
    private final ImBoolean colliders = new ImBoolean(true);

    private List<Path> dropped = List.of();
    private List<Path> files = List.of();
    private List<String> surfaces = List.of();
    private Path blender;           // where it is, looked for when files need it
    private String problem;
    private Thread thread;          // while an import runs
    private volatile String now = "";
    private volatile boolean stop;
    private volatile Importer.Result finished;   // set by the thread, taken by follow()
    private volatile String failure;
    private Importer.Result result;

    ImportPanel(Workspace workspace, FileChooser chooser) {
        this.workspace = workspace;
        this.chooser = chooser;
    }

    /** Shows the window for these files and folders. */
    void show(List<Path> chosen) {
        if (isRunning()) {
            LOG.warn("An import is running; wait until it is done");
            return;
        }
        dropped = List.copyOf(chosen);
        result = null;
        problem = null;
        try {
            files = Importer.collect(dropped);
        } catch (IOException e) {
            files = List.of();
            problem = e.getMessage();
        }
        surfaces = Importer.surfaces(files);
        findBlender();
        open.set(true);
    }

    private void findBlender() {
        blender = Importer.needBlender(files) ? BlenderFinder.find(workspace.blender) : null;
    }

    boolean isRunning() {
        return thread != null;
    }

    /** Once a frame: returns the result of an import that has just ended, else null. */
    Importer.Result follow() {
        if (thread == null || thread.isAlive()) {
            return null;
        }
        thread = null;
        result = finished;
        finished = null;
        problem = failure;
        failure = null;
        if (result != null) {
            LOG.info("Imported " + (result.items().size() - result.failed()) + " files, " + result.failed()
                    + " failed");
        }
        return result;
    }

    /** What the last import made, until files are chosen again. */
    Importer.Result result() {
        return result;
    }

    void stop() {
        stop = true;
    }

    /** @param physics whether the game has fixed bodies, which collision meshes can be for */
    void start(Path assets, boolean physics) {
        Importer.Settings settings;
        try {
            settings = new Importer.Settings(assets, into.get(), scale.get(), toBase.get(), replace.get(),
                    music.get(), physics && colliders.get(), corners.get(), blender == null ? null : blender.toString());
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
            return;
        }
        problem = null;
        result = null;
        stop = false;
        now = "";
        List<Path> from = dropped;
        thread = new Thread(() -> {
            try {
                finished = new Importer(settings, line -> now = line, () -> stop).run(from);
            } catch (IOException | RuntimeException e) {
                LOG.error("The import failed", e);
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }, "editor-import");
        thread.setDaemon(true);
        thread.start();
    }

    void close() {
        open.set(false);
    }

    /** For the scripted checks: how to import. */
    void set(String folder, boolean replaceFiles) {
        into.set(folder);
        replace.set(replaceFiles);
    }

    void draw(Path assets, boolean physics, Consumer<String> place) {
        if (!open.get()) {
            return;
        }
        float em = ImGui.getFontSize();
        ImGui.setNextWindowSize(52f * em, 26f * em, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() / 2f,
                ImGuiCond.FirstUseEver, 0.5f, 0.5f);
        if (ImGui.begin(TITLE, open)) {
            if (result == null) {
                settings(assets, physics);
            } else {
                report(place);
            }
        }
        ImGui.end();
    }

    private void settings(Path assets, boolean physics) {
        ImGui.beginDisabled(isRunning());
        ImGui.text(files.isEmpty() ? "There is nothing to import here" : files.size()
                + (files.size() == 1 ? " file" : " files") + " into " + assets.getParent().getParent().getFileName());
        if (ImGui.beginChild("importFiles", 0f, 7f * ImGui.getFontSize(), true)) {
            for (Path file : files.subList(0, Math.min(200, files.size()))) {
                ImGui.textUnformatted(file.getFileName().toString());
                if (ImGui.isItemHovered()) {
                    ImGui.setTooltip(file.toString());
                }
            }
            if (files.size() > 200) {
                ImGui.textDisabled("and " + (files.size() - 200) + " more");
            }
        }
        ImGui.endChild();
        if (!surfaces.isEmpty()) {
            ImGui.textWrapped((surfaces.size() == 1 ? "The pictures of a surface become a material: "
                    : "The pictures of " + surfaces.size() + " surfaces become materials: ")
                    + String.join(", ", surfaces.subList(0, Math.min(12, surfaces.size()))));
        }
        ImGui.pushItemWidth(12f * ImGui.getFontSize());
        ImGui.inputTextWithHint("folder", "none", into);
        tip("A folder in the assets for all of this, for example the name of a pack.\nWithout one, files go into"
                + " models/, textures/ and sfx/ of the assets.");
        if (Importer.needBlender(files)) {
            ImGui.inputFloat("scale", scale);
            tip("For FBX and OBJ: 0.01 for a file in centimetres that does not say so");
            ImGui.checkbox("origin in the middle of the base", toBase);
            tip("For FBX and OBJ; without it, the origin stays where the file has it");
        }
        ImGui.popItemWidth();
        ImGui.checkbox("replace files that are there", replace);
        if (has("ogg", "wav")) {
            ImGui.checkbox("sounds are music", music);
        }
        if (has("fbx", "obj", "gltf", "glb")) {
            ImGui.checkbox("dark corners", corners);
            tip("Works out where a model hides light from itself and bakes it into its vertices, as fine as those are."
                    + "\nPhones draw it for games that ask for RenderFeature.DARK_CORNERS");
        }
        if (physics && has("fbx", "obj", "gltf", "glb")) {
            ImGui.checkbox("prefabs with colliders", colliders);
            tip("Makes a prefab with a fixed body of every model that has a collision mesh:\none of the same name in a"
                    + " folder Collision, or with _collision at the end");
        }
        if (Importer.needBlender(files)) {
            if (blender == null) {
                ImGui.textColored(1f, 0.6f, 0.3f, 1f, "FBX and OBJ need Blender, which was not found");
            } else {
                ImGui.textDisabled("Blender: " + blender);
            }
            ImGui.sameLine();
            if (ImGui.smallButton("Choose...")) {
                chooser.ask("Where is Blender?", false, null, chosen -> {
                    workspace.blender = chosen.get(0).toString();
                    findBlender();
                });
            }
        }
        if (ImGui.button("Import##start")) {
            start(assets, physics);
        }
        ImGui.endDisabled();
        if (isRunning()) {
            ImGui.sameLine();
            if (ImGui.button("Stop")) {
                stop = true;
            }
            ImGui.sameLine();
            ImGui.text(now);
        }
        if (problem != null) {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
            ImGui.textWrapped(problem);
            ImGui.popStyleColor();
        }
    }

    private boolean has(String... extensions) {
        return files.stream().anyMatch(f -> List.of(extensions).contains(
                f.toString().substring(f.toString().lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)));
    }

    private static void tip(String text) {
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip(text);
        }
    }

    private void report(Consumer<String> show) {
        long failed = result.failed();
        ImGui.text(result.items().size() - failed + " imported" + (failed == 0 ? "" : ", " + failed + " failed")
                + (result.prefabs().isEmpty() ? "" : ", " + result.prefabs().size() + " prefabs with colliders"));
        float below = ImGui.getFrameHeightWithSpacing();
        if (ImGui.beginTable("importReport", 6, ImGuiTableFlags.Borders | ImGuiTableFlags.RowBg
                | ImGuiTableFlags.ScrollY | ImGuiTableFlags.Resizable, 0f, -below)) {
            ImGui.tableSetupColumn("file", ImGuiTableColumnFlags.WidthStretch, 2.4f);
            ImGui.tableSetupColumn("size, m", ImGuiTableColumnFlags.WidthStretch, 2.2f);
            ImGui.tableSetupColumn("triangles", ImGuiTableColumnFlags.WidthStretch, 1.2f);
            ImGui.tableSetupColumn("bones", ImGuiTableColumnFlags.WidthStretch, 0.7f);
            ImGui.tableSetupColumn("clips", ImGuiTableColumnFlags.WidthStretch, 0.7f);
            ImGui.tableSetupColumn("notes", ImGuiTableColumnFlags.WidthStretch, 3.4f);
            ImGui.tableSetupScrollFreeze(0, 1);
            ImGui.tableHeadersRow();
            List<Importer.Item> items = result.items();
            for (int pass = 0; pass < 2; pass++) {   // what failed comes first
                for (int i = 0; i < items.size(); i++) {
                    if (items.get(i).ok() == (pass == 1)) {
                        ImGui.pushID(i);
                        row(items.get(i), show);
                        ImGui.popID();
                    }
                }
            }
            ImGui.endTable();
        }
        if (ImGui.button("Close")) {
            open.set(false);
        }
    }

    private void row(Importer.Item item, Consumer<String> show) {
        ImGui.tableNextRow();
        ImGui.tableNextColumn();
        if (ImGui.selectable(item.ok() ? item.id() : item.source().getFileName().toString()) && item.ok()) {
            show.accept(item.id());
        }
        var report = item.report();
        ImGui.tableNextColumn();
        ImGui.text(report == null ? "" : String.format(Locale.ROOT, "%.2f x %.2f x %.2f", report.size()[0],
                report.size()[1], report.size()[2]));
        ImGui.tableNextColumn();
        ImGui.text(report == null ? "" : String.valueOf(report.triangles()));
        ImGui.tableNextColumn();
        ImGui.text(report == null || report.bones() == 0 ? "" : String.valueOf(report.bones()));
        ImGui.tableNextColumn();
        ImGui.text(report == null || report.clips().isEmpty() ? "" : String.valueOf(report.clips().size()));
        ImGui.tableNextColumn();
        if (!item.ok()) {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
            ImGui.textWrapped(item.problem());
            ImGui.popStyleColor();
        }
        item.notes().forEach(ImGui::textWrapped);
        if (report != null) {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.8f, 0.3f, 1f);
            report.warnings().forEach(ImGui::textWrapped);
            ImGui.popStyleColor();
        }
    }

    /** For the chooser: what can be imported. */
    static FileNameExtensionFilter filter() {
        return new FileNameExtensionFilter("Models, pictures and sounds", "gltf", "glb", "fbx", "obj", "png", "jpg",
                "jpeg", "ogg", "wav");
    }
}
