package dev.ember3d.editor;

import dev.ember3d.core.Log;
import dev.ember3d.tools.assets.BlenderFinder;
import dev.ember3d.tools.assets.DetailMaker;
import imgui.ImGui;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** The question of the asset browser that has Blender make the simpler models of a model (F3-159). */
final class DetailPanel {

    private static final Log LOG = Log.get("editor");

    private final Workspace workspace;
    private final FileChooser chooser;
    private final float[] middle = {DetailMaker.MIDDLE * 100f};
    private final float[] far = {DetailMaker.FAR * 100f};
    private String model;
    private boolean replace;
    private Path blender;
    private Thread thread;          // while Blender runs
    private volatile List<DetailMaker.Level> finished;   // set by the thread, taken by follow()
    private volatile String failure;
    private List<DetailMaker.Level> result;
    private String problem;

    DetailPanel(Workspace workspace, FileChooser chooser) {
        this.workspace = workspace;
        this.chooser = chooser;
    }

    /** @param there whether the model has simpler ones already, which are then written over */
    void show(String id, boolean there) {
        if (isRunning()) {
            return;   // shows how far that one is
        }
        model = id;
        replace = there;
        result = null;
        problem = null;
        blender = BlenderFinder.find(workspace.blender);
    }

    boolean isRunning() {
        return thread != null;
    }

    /** Once a frame: true when models have just been made. */
    boolean follow() {
        if (thread == null || thread.isAlive()) {
            return false;
        }
        thread = null;
        result = finished;
        finished = null;
        problem = failure;
        failure = null;
        if (result != null) {
            result.forEach(level -> LOG.info("Made " + level.line()));
        }
        return result != null;
    }

    /** What was made last; null before that, and when it failed. */
    List<DetailMaker.Level> result() {
        return result;
    }

    String problem() {
        return problem;
    }

    void start(Path assets) {
        String id = model;
        String program = blender == null ? null : blender.toString();
        float most = middle[0] / 100f;
        float least = far[0] / 100f;
        boolean over = replace;
        problem = null;
        thread = new Thread(() -> {
            try {
                finished = DetailMaker.make(assets, id, most, least, over, program);
            } catch (IOException | RuntimeException e) {
                LOG.error("No simpler models of " + id, e);
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }, "editor-detail");
        thread.setDaemon(true);
        thread.start();
    }

    /** What is in the window; the caller adds the button that closes it. */
    void draw(Path assets) {
        ImGui.text("Simpler models of " + model + ", for DetailLevels");
        if (result != null) {
            result.forEach(level -> ImGui.bulletText(level.line()));
            return;
        }
        ImGui.beginDisabled(isRunning());
        ImGui.setNextItemWidth(14f * ImGui.getFontSize());
        ImGui.sliderFloat("middle", middle, 10f, 80f, "%.0f %% of the triangles");
        ImGui.setNextItemWidth(14f * ImGui.getFontSize());
        ImGui.sliderFloat("far", far, 1f, 40f, "%.0f %% of the triangles");
        if (replace) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, "It has simpler models already; they are written over");
        }
        if (blender == null) {
            ImGui.textColored(1f, 0.6f, 0.3f, 1f, "This needs Blender, which was not found");
        } else {
            ImGui.textDisabled("Blender: " + blender);
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Choose...")) {
            chooser.ask("Where is Blender?", false, null, chosen -> {
                workspace.blender = chosen.get(0).toString();
                blender = BlenderFinder.find(workspace.blender);
            });
        }
        ImGui.endDisabled();
        if (problem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
        ImGui.beginDisabled(isRunning() || blender == null || far[0] >= middle[0]);
        if (ImGui.button(isRunning() ? "Blender is at work...###make" : "Make them###make")) {
            start(assets);
        }
        ImGui.endDisabled();
    }
}
