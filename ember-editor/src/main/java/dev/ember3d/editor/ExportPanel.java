package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.Icons;
import dev.ember3d.devtools.internal.Tones;
import imgui.ImGui;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Makes programs and apps for players of the open project (F3-173). */
final class ExportPanel {

    static final String NAME = "Export";
    private static final Log LOG = Log.get("editor");

    private final Path repo;
    private final Consumer<Export.Target> start;
    private final String system = System.getProperty("os.name");
    private Export.Target running;
    private long began;
    private List<Export.Made> made = List.of();
    private String failed;

    /** @param start saves what is changed and starts the build */
    ExportPanel(Path repo, Consumer<Export.Target> start) {
        this.repo = repo;
        this.start = start;
    }

    boolean isRunning() {
        return running != null;
    }

    List<Export.Made> made() {
        return made;
    }

    String failed() {
        return failed;
    }

    void start(Export.Target target) {
        running = target;
        began = System.nanoTime();
        made = List.of();
        failed = null;
        start.accept(target);
    }

    void fail(String why) {
        running = null;
        failed = why;
    }

    /** The build has ended. */
    void built(boolean ok, List<String> lines) {
        running = null;
        made = ok ? Export.made(lines) : List.of();
        failed = !ok ? "The export failed; the Build panel says why"
                : made.isEmpty() ? "The build is done, but does not say what it made; look into the folder exports" : null;
        made.forEach(m -> LOG.info("Exported " + m.path() + " (" + DiskSpace.size(m.bytes()) + ")"));
    }

    /** Another project was opened, or none. */
    void clear() {
        made = List.of();
        failed = null;
    }

    void draw(ProjectFile project, int unsaved, boolean building) {
        if (project == null) {
            ImGui.textDisabled("Open a project first");
            return;
        }
        ImGui.textWrapped("Makes " + project.name() + " ready for players, without the editor and the tools for developers.");
        String sdk = System.getenv("ANDROID_HOME");
        for (Export.Target target : Export.Target.values()) {
            ImGui.separatorText(target.title(system));
            String problem = Export.problem(repo, project, target, sdk);
            ImGui.textWrapped(target.about(system));
            ImGui.beginDisabled(problem != null || running != null || building);
            String word = running == target ? String.format(Locale.ROOT, "Exporting... %d s",
                    (System.nanoTime() - began) / 1_000_000_000L) : unsaved > 0 ? "Save all and export" : "Export";
            if (ImGui.button(Icons.EXPORT.before(word) + "###" + target)) {
                start(target);
            }
            ImGui.endDisabled();
            if (problem != null) {
                Tones.WARNING.text(problem);
            }
        }
        if (failed != null) {
            ImGui.spacing();
            Tones.PROBLEM.text(failed);
        }
        if (!made.isEmpty()) {
            ImGui.separatorText("Done");
        }
        for (Export.Made each : made) {
            Tones.GOOD.push();
            ImGui.textWrapped(each.path().getFileName() + "   " + DiskSpace.size(each.bytes()));
            ImGui.popStyleColor();
            ImGui.pushID(each.path().toString());
            if (ImGui.button(Icons.FOLDER.before("Show the folder"))) {
                show(each.path());
            }
            if (each.isProgram()) {
                ImGui.sameLine();
                if (ImGui.button(Icons.PLAY.before("Start it"))) {
                    run(each.path());
                }
            }
            ImGui.popID();
            if (each.testKey()) {
                Tones.WARNING.push();
                ImGui.textWrapped("Signed with Android's test key: good for trying out, but Google Play refuses it. The guide "
                        + "says how to use your own key.");
                ImGui.popStyleColor();
            }
        }
    }

    private void show(Path path) {
        try {
            if (Export.isWindows(system)) {
                new ProcessBuilder("explorer.exe", path.getParent().toString()).start();
            } else {
                Gdx.net.openURI((Files.isDirectory(path) ? path : path.getParent()).toUri().toString());
            }
        } catch (IOException e) {
            LOG.error("The folder cannot be shown: " + path, e);
        }
    }

    private static void run(Path program) {
        try {
            new ProcessBuilder(program.toString()).directory(program.getParent().toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            LOG.error("It does not start: " + program, e);
        }
    }
}
