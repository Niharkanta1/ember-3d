package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.Icons;
import dev.ember3d.devtools.internal.Tones;
import imgui.ImGui;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** What takes disk space, and a button that cleans it (F3-172). */
final class DiskPanel {

    static final String NAME = "Disk space";
    private static final Log LOG = Log.get("editor");
    /** How long the editor stays after its window has closed, at most. */
    private static final long CLOSING = 20_000_000_000L;

    private final Path repo;
    private final Workspace workspace;
    private final BooleanSupplier building;
    private final Set<DiskSpace.Kind> chosen = EnumSet.noneOf(DiskSpace.Kind.class);
    private List<DiskSpace.Piece> pieces;
    private boolean busy;
    private boolean wasOpen;
    private String said = "";
    private String problem;

    DiskPanel(Path repo, Workspace workspace, BooleanSupplier building) {
        this.repo = repo;
        this.workspace = workspace;
        this.building = building;
        for (DiskSpace.Kind kind : DiskSpace.Kind.values()) {
            if (kind.chosen) {
                chosen.add(kind);
            }
        }
    }

    /** Once a frame, also while the panel is closed: looks again whenever it is opened. */
    void follow(boolean open) {
        if (open && !wasOpen && !busy) {
            look();
        }
        wasOpen = open;
    }

    private void look() {
        work(() -> { });
    }

    private interface Work {
        void run() throws IOException;
    }

    /** Does it on a thread of its own, and looks at the disk again afterwards. */
    private void work(Work first) {
        busy = true;
        problem = null;
        Thread thread = new Thread(() -> {
            List<DiskSpace.Piece> now = null;
            String wrong = null;
            try {
                first.run();
                now = new DiskSpace(repo).look();
            } catch (IOException | RuntimeException e) {
                LOG.error("Disk space", e);
                wrong = String.valueOf(e.getMessage());
            }
            List<DiskSpace.Piece> found = now;
            String said = wrong;
            Gdx.app.postRunnable(() -> {
                pieces = found == null ? pieces : found;
                problem = said;
                busy = false;
            });
        }, "editor-disk");
        thread.setDaemon(true);
        thread.start();
    }

    /** Removes what is ticked. */
    void clean() {
        if (pieces == null || busy || building.getAsBoolean()) {
            return;
        }
        List<DiskSpace.Piece> now = pieces.stream().filter(p -> chosen.contains(p.kind())).toList();
        work(() -> {
            DiskSpace.Cleaned done = new DiskSpace(repo).clean(now, System.nanoTime() + 600_000_000_000L);
            String text = DiskSpace.size(done.bytes()) + " are free again" + (done.left() == 0 ? "" : "; " + done.left()
                    + " file(s) are in use and stay");
            LOG.info("Cleaned: " + text);
            Gdx.app.postRunnable(() -> said = text);
        });
    }

    boolean isBusy() {
        return busy || pieces == null;
    }

    Map<DiskSpace.Kind, Long> sizes() {
        return DiskSpace.sizes(pieces);
    }

    Set<DiskSpace.Kind> chosen() {
        return chosen;
    }

    void draw() {
        ImGui.textWrapped("Files that the builds and the editor can make again. Your sources, maps, unsaved work and exports are "
                + "not among them.");
        ImGui.spacing();
        Map<DiskSpace.Kind, Long> sizes = pieces == null ? Map.of() : sizes();
        long all = 0L;
        if (ImGui.beginTable("kinds", 3, ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingStretchProp)) {
            for (DiskSpace.Kind kind : DiskSpace.Kind.values()) {
                long bytes = sizes.getOrDefault(kind, 0L);
                ImGui.tableNextRow();
                ImGui.tableNextColumn();
                if (ImGui.checkbox(kind.title, chosen.contains(kind)) && !chosen.remove(kind)) {
                    chosen.add(kind);
                }
                ImGui.tableNextColumn();
                ImGui.textDisabled(kind.cost);
                ImGui.tableNextColumn();
                ImGui.text(pieces == null ? "..." : bytes == 0L ? "-" : DiskSpace.size(bytes));
                all += chosen.contains(kind) ? bytes : 0L;
            }
            ImGui.endTable();
        }
        ImGui.spacing();
        ImGui.beginDisabled(busy || all == 0L || building.getAsBoolean());
        if (ImGui.button(Icons.DELETE.before(busy ? "Working..." : "Clean " + DiskSpace.size(all)) + "###clean")) {
            clean();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(busy);
        if (ImGui.button("Look again")) {
            said = "";
            look();
        }
        ImGui.endDisabled();
        if (building.getAsBoolean()) {
            ImGui.sameLine();
            ImGui.textDisabled("A build is running; clean when it is done");
        }
        if (problem != null) {
            Tones.PROBLEM.text(problem);
        } else if (!said.isEmpty()) {
            Tones.GOOD.text(said);
        }
        ImGui.spacing();
        ImGui.separator();
        if (ImGui.checkbox("When the editor closes, remove what was not used for", workspace.cleanAtEnd)) {
            workspace.cleanAtEnd = !workspace.cleanAtEnd;
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 6f);
        ImInt days = new ImInt(workspace.cleanDays);
        if (ImGui.inputInt("days", days)) {
            workspace.cleanDays(days.get());
        }
        ImGui.textDisabled("Built phone apps are never removed by themselves.");
    }

    /** After the window has closed: removes what is old, if the user wants that. */
    static void atEnd(Path repo, Workspace workspace) {
        if (!workspace.cleanAtEnd) {
            return;
        }
        long until = System.nanoTime() + CLOSING;
        try {
            DiskSpace disk = new DiskSpace(repo);
            List<DiskSpace.Piece> old = DiskSpace.old(disk.look(), workspace.cleanDays, System.currentTimeMillis());
            if (!old.isEmpty()) {
                DiskSpace.Cleaned done = disk.clean(old, until);
                LOG.info("Removed old build files at the end: " + DiskSpace.size(done.bytes()));
            }
        } catch (IOException | RuntimeException e) {
            LOG.error("Old build files were not removed", e);
        }
    }
}
