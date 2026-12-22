package dev.ember3d.devtools.internal;

import com.badlogic.gdx.Input;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.GameProject;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Document;
import dev.ember3d.devtools.internal.editor.Editor;
import dev.ember3d.devtools.internal.editor.Key;
import dev.ember3d.devtools.internal.editor.KeptFile;
import dev.ember3d.devtools.internal.editor.OpenFiles;
import dev.ember3d.devtools.internal.editor.ViewArea;
import dev.ember3d.input.InputCapture;
import imgui.ImGui;
import imgui.extension.imguizmo.ImGuizmo;
import imgui.type.ImBoolean;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The dev tools and the map and prefab editor inside another program's ImGui frame (F3-102): the editor program shows
 * the game in a panel and these panels around it. Every call is made with the game's own {@code Gdx.graphics} and
 * {@code Gdx.input}.
 */
public final class EmbeddedTools {

    private static final Log LOG = Log.get("devtools");

    /** The panel with the game's picture; the program sets the fields each frame, in ImGui's coordinates. */
    public static final class PanelView extends ViewArea {
        /** The ImGui name of the panel; what follows its {@code ###} never changes. */
        public String window;
        public float x;
        public float y;
        public float width = 1f;
        public float height = 1f;
        /** The mouse is on the picture, with nothing over it. */
        public boolean hovered;
        /** The panel was clicked last: keys go to the game. */
        public boolean focused;

        /** @param window the ImGui name of the panel */
        public PanelView(String window) {
            this.window = window;
        }

        @Override
        public float x() {
            return x;
        }

        @Override
        public float y() {
            return y;
        }

        @Override
        public float width() {
            return width;
        }

        @Override
        public float height() {
            return height;
        }

        @Override
        public float toolbarOffset() {
            return 6f;
        }

        @Override
        public boolean pointerTaken() {
            return !hovered;
        }

        @Override
        public boolean keyboardTaken() {
            return ImGui.getIO().getWantTextInput();
        }

        @Override
        public void beginHandles() {
            ImGui.begin(window);   // again in this frame: draws into the panel, so that others cover the handles
            ImGuizmo.setDrawList(ImGui.getWindowDrawList());
        }

        @Override
        public void endHandles() {
            ImGui.end();
        }
    }

    /** The panels a game's dev tools have, in the order of the menu; the first three are open at first. */
    private static final List<String> PANELS = List.of("Entities", "Inspector", "Time", "Frame", "Debug draw",
            "Events", "Assets", "Animation", "Camera", "Lighting", "Shaders");

    private final DevState state;
    private final Panels panels;
    private int reopenFrames;

    /**
     * @param game a game that has been created
     * @param open which panels are open; the program keeps it
     * @param files the program's tabs (F3-118)
     */
    public EmbeddedTools(EmberGame game, GameProject project, PanelView view, PanelFlags open, OpenFiles files) {
        state = new DevState(game.context(), project, view, open, Objects.requireNonNull(files, "files"));
        panels = new Panels(state);
        game.context().input().setCapture(new InputCapture() {
            @Override
            public boolean capturesKeyboard() {
                return !view.focused || ImGui.getIO().getWantTextInput();
            }

            @Override
            public boolean capturesPointer() {
                return !view.hovered;
            }
        });
        state.listen();
    }

    /** After each frame of the game, for the Frame panel: milliseconds. */
    public void frame(float whole, float engine) {
        state.frames.add(whole, engine);
        if (editing()) {
            reopenFrames = 0;   // it was asked for twice; else it would open again when the user closes it
        } else if (reopenFrames > 0 && state.editor.canOpen()) {
            reopenFrames = 0;
            state.editor.tryOpen();
        } else if (reopenFrames > 0 && --reopenFrames == 0) {
            LOG.warn("The game shows no scene the editor could open over; press F2 to try again");
        }
    }

    /** Draws every open panel, between {@code ImGui.newFrame} and {@code ImGui.render}. */
    public void draw() {
        panels.draw();
    }

    /**
     * What the tools can do, for the program's menus, keys and search. Run them with the game's own {@code Gdx}.
     *
     * @param tools the tools of the game that runs now, or null
     */
    public static List<Command> commands(Supplier<EmbeddedTools> tools, PanelFlags open) {
        List<Command> out = new ArrayList<>(Editor.commands(() -> {
            EmbeddedTools now = tools.get();
            return now == null ? null : now.state.editor;
        }));
        out.add(new Command("game.edit", "Game", "Edit", "Opens the map and prefab editor over the game, and goes back",
                List.of(Key.of(Input.Keys.F2)), Command.Context.EVERYWHERE, () -> tools.get() != null,
                () -> tools.get() != null && tools.get().editing(), () -> tools.get().toggleEditor()));
        for (String panel : PANELS) {
            ImBoolean flag = open.of(panel, PANELS.indexOf(panel) < 3);
            out.add(new Command("panel." + panel.toLowerCase(Locale.ROOT).replace(' ', '-'), "Window", panel,
                    "Opens or closes the panel " + panel, List.of(), Command.Context.PANELS, () -> true, flag::get,
                    () -> flag.set(!flag.get())));
        }
        return out;
    }

    /** Opens the map and prefab editor over the game, or returns to the game. */
    public void toggleEditor() {
        if (state.editor.isOpen()) {
            state.editor.requestClose();
        } else {
            state.editor.tryOpen();
        }
    }

    /** Whether the map and prefab editor is open. */
    public boolean editing() {
        return state.editor.isOpen();
    }

    /** Opens the map and prefab editor as soon as the game shows a scene. */
    public void startEditing() {
        if (!editing()) {
            reopenFrames = 600;
        }
    }

    /** The ID of what the editor shows, or will show when it opens; null for nothing. */
    public String openId() {
        return state.editor.openId();
    }

    /** Whether the open map or prefab has changes that are not saved. */
    public boolean unsaved() {
        return state.editor.openIsUnsaved();
    }

    /** Whether this is a map, prefab or model that is loaded. */
    public boolean canOpen(String id) {
        return state.editor.canOpen(id);
    }

    /** Whether the game has an asset with this ID. */
    public boolean hasAsset(String id) {
        return state.context.assets().contains(id);
    }

    /** An asset's file, relative to the game's assets. */
    public String assetPath(String id) {
        return state.context.assets().path(id);
    }

    /** The IDs of every map, prefab and model that is loaded. */
    public List<String> openable() {
        List<String> out = new ArrayList<>();
        for (String id : state.context.assets().ids()) {
            if (canOpen(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /** The first loaded map by ID; null when the game has none. */
    public String firstMap() {
        return state.editor.firstMap();
    }

    /** Opens an asset; the editor must be open. */
    public void open(String id) {
        state.editor.openAsset(id);
    }

    /** Shows a file that was left before; the editor must be open. */
    public void show(KeptFile kept) {
        state.editor.showKept(kept);
    }

    /** Closes the open file; its changes are lost. */
    public void closeFile() {
        state.editor.closeOpen();
    }

    /** The names of the open map's objects. */
    public List<String> objects() {
        return state.editor.objectNames();
    }

    /** Selects an object of the open map and looks at it; false when there is none with this name. */
    public boolean selectObject(String name) {
        return state.editor.selectObject(name);
    }

    /**
     * An asset is held over the picture, {@code x} and {@code y} from its upper left corner: shows it in the open map.
     * Returns why it cannot be put there, or null.
     */
    public String dragOver(String id, float x, float y) {
        return state.editor.dragOver(id, x, y);
    }

    /** The asset held over the picture was let go there ({@code down}), or has left it. */
    public void endDragOver(boolean down) {
        state.editor.endDragOver(down);
    }

    /** Whether the pointer and all keys belong to something in the scene now, such as a move with G (F3-107). */
    public boolean takesKeys() {
        return state.editor.takesKeys();
    }

    /** What the mouse does now, for the status line. */
    public String hint() {
        return editing() ? state.editor.hint() : "Ctrl + click selects a model; a click into the scene gives the game"
                + " the keyboard";
    }

    /** For the scripted checks: opens a map in the open editor and changes one thing in it. */
    public void openForCheck(String map) {
        state.editor.openForCheck(map);
    }

    /** For the scripted checks: the editor itself. */
    public Editor editorForCheck() {
        return state.editor;
    }

    /** For the scripted checks: the open map's selection, tool and view. */
    public Editor.SceneState sceneForCheck() {
        return state.editor.stateForCheck();
    }

    /** For the scripted checks: takes the last change back and plays the map. */
    public void playForCheck() {
        state.editor.playForCheck();
    }

    /** For the scripted checks: makes a prefab of objects of the open map. Returns why it cannot, or null. */
    public String makePrefabForCheck(String name, List<String> objects) {
        return state.editor.makePrefabForCheck(name, objects);
    }

    /** For the scripted checks: gives an object of the open map this {@code set}. */
    public void overrideForCheck(String object, String set) {
        state.editor.overrideForCheck(object, set);
    }

    /** For the scripted checks: chooses a child of the open prefab, and says where it is in the world. */
    public String choosePartForCheck(String path) {
        return state.editor.choosePartForCheck(path);
    }

    /** The open map or prefab, for {@link #restore} after a reload or to save it. */
    public KeptFile keep() {
        return state.editor.keep();
    }

    /** The document that is open, or that waits for the editor to open; null for none. Ends no drag. */
    public Document<?> document() {
        return state.editor.openDocument();
    }

    /** Goes on with what was open before the game was loaded again. */
    public void restore(KeptFile kept) {
        state.editor.restore(kept);
        reopenFrames = kept.editing() ? 600 : 0;
    }

    /** Before the game is disposed. */
    public void dispose() {
        state.stopListening();
    }
}
