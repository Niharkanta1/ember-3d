package dev.ember3d.editor;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.PanelFlags;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Commands;
import dev.ember3d.devtools.internal.editor.Document;
import dev.ember3d.devtools.internal.editor.KeptFile;
import dev.ember3d.devtools.internal.editor.Key;
import dev.ember3d.devtools.internal.editor.CollideSettings;
import dev.ember3d.devtools.internal.editor.GreyboxSettings;
import dev.ember3d.devtools.internal.editor.ObjectMarks;
import dev.ember3d.devtools.internal.editor.OpenFiles;
import dev.ember3d.devtools.internal.editor.OpenList;
import dev.ember3d.devtools.internal.editor.UndoMemory;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Another map beside the one that is edited (F3-123), to look at, to compare with and to copy from. It is a further
 * copy of the project that shows the map as it is saved and follows the file; nothing can be changed in it.
 */
final class SecondMap {

    private static final Log LOG = Log.get("editor");
    /** Frames between two pictures while the pointer is elsewhere. */
    private static final int EVERY = 4;
    /** The scene's commands that only look; their keys count here too. */
    private static final List<String> LOOKING = List.of("view.front", "view.back", "view.right", "view.left",
            "view.top", "view.bottom", "view.perspective", "view.nextLook", "scene.frame", "scene.frameAll");

    final EmbeddedTools.PanelView view = new EmbeddedTools.PanelView("Second map###secondMap");

    private final Consumer<Runnable> run;
    private final Consumer<String> edit;
    private final List<Command> looking;
    private GameHost host;
    private Texture picture;
    private String map;             // null: closed
    private String asked;           // to be opened as soon as the copy's editor is there
    private String error;
    private int age;

    /**
     * @param run runs what a button stands for, outside of ImGui's frame
     * @param edit opens a map in a tab
     */
    SecondMap(Consumer<Runnable> run, Consumer<String> edit) {
        this.run = run;
        this.edit = edit;
        looking = EmbeddedTools.commands(() -> host == null ? null : host.tools(), new PanelFlags()).stream()
                .filter(c -> LOOKING.contains(c.id())).toList();
    }

    boolean isShown() {
        return map != null;
    }

    String map() {
        return map;
    }

    GameHost host() {
        return host;
    }

    /** Shows a map, in place of another one. */
    void show(String id, GameHost beside) {
        map = id;
        asked = id;
        error = null;
        if (host == null) {
            start(beside);
        }
    }

    /** After the project was loaded again: goes on with the same map. */
    void startAgain(GameHost beside) {
        if (map != null && host == null) {
            show(map, beside);
        }
    }

    private void start(GameHost beside) {
        ProjectFile project = beside.file();
        GameHost next = new GameHost(project, project.sceneSaves(), (int) view.width, (int) view.height);
        next.left = (int) view.x;
        next.top = (int) view.y;
        try {
            next.open(null, beside, view, new PanelFlags(), new Alone(),
                    (its, config) -> config.firstScene = EmptyScene::new);
            next.tools().lookOnly();
            next.tools().startEditing();
            host = next;
        } catch (Exception | LinkageError problem) {
            next.close();
            failed(problem, project);
        }
    }

    /** Ends the copy but remembers the map, for {@link #startAgain}. */
    void pause() {
        view.hovered = false;
        view.focused = false;
        if (host != null) {
            GameHost ending = host;
            host = null;
            ending.close();
        }
    }

    void close() {
        pause();
        map = null;
        error = null;
        if (picture != null) {
            picture.dispose();
            picture = null;
        }
    }

    private void failed(Throwable problem, ProjectFile project) {
        LOG.error("The second map failed", problem);
        error = GameHost.describe(problem, project.id());
        pause();
    }

    void render() {
        if (host == null || !view.hovered && !view.focused && asked == null && --age > 0) {
            return;
        }
        age = EVERY;
        try {
            if (asked != null && host.tools().editing()) {
                String id = asked;
                asked = null;
                host.inside(() -> host.tools().open(id));
            }
            host.render();
            picture = host.copyPicture(picture);
        } catch (RuntimeException | LinkageError | StackOverflowError problem) {
            failed(problem, host.file());
        }
    }

    /** @param keys the program's commands, whose keys the user may have changed */
    void keys(Commands keys) {
        for (Command c : looking) {
            if (host != null && keys.keys(keys.find(c.id())).stream().anyMatch(Key::justPressed)) {
                host.inside(() -> {
                    if (c.allowed().getAsBoolean()) {
                        c.run().run();
                    }
                });
                return;
            }
        }
    }

    /** @param maps the project's maps, to choose from */
    void draw(List<String> maps) {
        ImBoolean open = new ImBoolean(true);
        ImGui.begin(view.window, open, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse);
        ImGui.setNextItemWidth(14f * ImGui.getFontSize());
        if (ImGui.beginCombo("##map", map)) {
            for (String id : maps) {
                if (ImGui.selectable(id, id.equals(map)) && !id.equals(map)) {
                    map = id;
                    asked = id;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        boolean copy = ImGui.button("Copy selected");
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("Copies the selected objects; Paste adds them to the map that is edited");
        }
        ImGui.sameLine();
        if (ImGui.button("Edit this map")) {
            String id = map;
            run.accept(() -> edit.accept(id));
        }
        view.focused = ImGui.isWindowFocused();
        copy |= view.focused && ImGui.getIO().getKeyCtrl() && ImGui.isKeyPressed(ImGuiKey.C, false);
        ImVec2 at = ImGui.getCursorScreenPos();
        ImVec2 room = ImGui.getContentRegionAvail();
        view.x = at.x;
        view.y = at.y;
        view.width = Math.max(1f, room.x);
        view.height = Math.max(1f, room.y);
        view.hovered = false;
        if (error != null) {
            ImGui.textWrapped(error);
        } else if (picture != null) {
            ImGui.image(picture.getTextureObjectHandle(), picture.getWidth(), picture.getHeight(), 0, 1, 1, 0);
            view.hovered = ImGui.isItemHovered();
            if (view.hovered && (ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                ImGui.setWindowFocus();
            }
        }
        ImGui.end();
        if (host != null) {
            host.left = (int) at.x;
            host.top = (int) at.y;
            boolean copies = copy;
            try {
                if (room.x >= 16f && room.y >= 16f) {
                    host.size((int) room.x, (int) room.y);
                }
                host.inside(() -> {
                    if (copies) {
                        host.tools().copySelected();
                    }
                    host.tools().drawScene();
                });
            } catch (RuntimeException | LinkageError problem) {
                failed(problem, host.file());
            }
        }
        if (!open.get()) {
            run.accept(this::close);
        }
    }

    /** It has no tabs, and leaves nothing behind. */
    private static final class Alone implements OpenFiles {
        private final OpenList list = new OpenList(() -> { });
        private final UndoMemory memory = new UndoMemory();

        @Override
        public void open(String id) {
        }

        @Override
        public void open(String id, String object) {
        }

        @Override
        public void leaving(KeptFile file) {
        }

        @Override
        public boolean hasUnsaved(String id) {
            return false;
        }

        @Override
        public JsonValue changed(String id) {
            return null;
        }

        @Override
        public Document<?> document(String id) {
            return null;
        }

        @Override
        public void chooseFile(String title, String save, List<String> endings, Consumer<Path> then) {
        }

        @Override
        public ObjectMarks marks(String id) {
            return ObjectMarks.NONE;
        }

        @Override
        public void keepMarks(String id, ObjectMarks marks) {
        }

        @Override
        public CollideSettings collide() {
            return new CollideSettings();
        }

        @Override
        public GreyboxSettings greybox() {
            return new GreyboxSettings();
        }

        @Override
        public boolean picture(String id, float size) {
            return false;
        }

        @Override
        public OpenList openList() {
            return list;
        }

        @Override
        public String startMap() {
            return null;
        }

        @Override
        public void setStartMap(String id) {
        }

        @Override
        public boolean isText(String id) {
            return false;
        }

        @Override
        public void openInCodeEditor(String id) {
        }

        @Override
        public String codeProblem(String className) {
            return "It is only looked at here";
        }

        @Override
        public void openCode(String className) {
        }

        @Override
        public void showUses(String className) {
        }

        @Override
        public UndoMemory undoMemory() {
            return memory;
        }
    }
}
