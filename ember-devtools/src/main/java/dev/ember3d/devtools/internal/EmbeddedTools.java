package dev.ember3d.devtools.internal;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Document;
import dev.ember3d.devtools.internal.editor.Editor;
import dev.ember3d.devtools.internal.editor.GameValue;
import dev.ember3d.devtools.internal.editor.KeptFile;
import dev.ember3d.devtools.internal.editor.OpenFiles;
import dev.ember3d.devtools.internal.editor.ViewArea;
import dev.ember3d.ecs.World;
import dev.ember3d.input.InputCapture;
import dev.ember3d.scene3d.LevelNode;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.extension.imguizmo.ImGuizmo;
import imgui.type.ImBoolean;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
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
        public void beginHandles() {
            ImGui.begin(window);   // again in this frame: draws into the panel, so that others cover the handles
            ImGuizmo.setDrawList(ImGui.getWindowDrawList());
        }

        @Override
        public ImDrawList drawList() {
            return ImGui.getWindowDrawList();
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
    private boolean drawn;      // the game drew a frame that has no debug shapes yet

    /**
     * @param game a game that has been created
     * @param open which panels are open; the program keeps it
     * @param files the program's tabs (F3-118); null for a copy that is only played (F3-108)
     */
    public EmbeddedTools(EmberGame game, GameProject project, PanelView view, PanelFlags open, OpenFiles files) {
        state = new DevState(game.context(), project, view, open, files);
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
        drawn = true;
        if (editing()) {
            reopenFrames = 0;   // it was asked for twice; else it would open again when the user closes it
        } else if (reopenFrames > 0 && state.editor.canOpen()) {
            reopenFrames = 0;
            state.editor.tryOpen();
        } else if (reopenFrames > 0 && --reopenFrames == 0) {
            LOG.warn("The game shows no scene the editor could open over");
        }
    }

    /** Draws every open panel, between {@code ImGui.newFrame} and {@code ImGui.render}. */
    public void draw() {
        panels.draw(drawn);
        drawn = false;
    }

    /** Draws only what belongs to the scene, while the played copy's panels are shown (F3-108). */
    public void drawScene() {
        panels.drawScene(drawn);
        drawn = false;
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
        for (String panel : PANELS) {
            ImBoolean flag = open.of(panel, PANELS.indexOf(panel) < 3);
            out.add(new Command("panel." + panel.toLowerCase(Locale.ROOT).replace(' ', '-'), "Window", panel,
                    "Opens or closes the panel " + panel, List.of(), Command.Context.PANELS, () -> true, flag::get,
                    () -> flag.set(!flag.get())));
        }
        return out;
    }

    /** Only looks at maps from now on: the editor shows no panels and handles and changes nothing (F3-123). */
    public void lookOnly() {
        state.editor.lookOnly();
    }

    /** Copies the selected objects of the open map to the clipboard. */
    public void copySelected() {
        state.editor.copySelected();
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

    // ---- Playing (F3-108) ----

    /** A scene on the stack of the played game, with the maps its entities came from. */
    public record PlayedScene(String name, List<String> maps) {
        @Override
        public String toString() {
            return maps.isEmpty() ? name : name + " (" + maps.get(0)
                    + (maps.size() > 1 ? " and " + (maps.size() - 1) + " more" : "") + ")";
        }
    }

    /** The scenes on the stack, the running one first. Looks at every entity: not for each frame. */
    public List<PlayedScene> scenes() {
        List<PlayedScene> out = new ArrayList<>();
        for (Scene scene : state.context.scenes().stack()) {
            World world = state.context.scenes().worldOf(scene);
            Set<String> maps = new LinkedHashSet<>();
            Set<String> others = new HashSet<>();
            IntArray entities = new IntArray();
            world.entities(entities);
            for (int i = 0; i < entities.size; i++) {
                LevelNode from = world.get(entities.get(i), LevelNode.class);
                if (from != null && from.level != null && !maps.contains(from.level) && others.add(from.level)
                        && isMap(from.level)) {
                    maps.add(from.level);
                }
            }
            out.add(new PlayedScene(scene.getClass().getSimpleName(), List.copyOf(maps)));
        }
        return out;
    }

    /** Lets the Inspector give values of this copy to the map they came from. */
    public void setToMap(ToMap toMap) {
        state.toMap = toMap;
    }

    /** Whether this is a map that is loaded. */
    public boolean isMap(String id) {
        return Editor.isMap(state.context.assets(), id);
    }

    /** Whether the open file is a map, saved or not. */
    public boolean showsMap() {
        return state.editor.showsMap();
    }

    /** Whether the open file is an effect or a trail. */
    public boolean showsEffect() {
        return state.editor.showsEffect();
    }

    /** Shows what the program adds to maps; null for nothing. */
    public void extra(MapExtra extra) {
        state.editor.extra(extra);
    }

    /**
     * The next click in the scene gives a point instead of selecting; Escape ends it.
     *
     * @param hint what the status line says meanwhile
     */
    public void askPoint(String hint, Consumer<Vector3> then) {
        state.editor.askPoint(hint, then);
    }

    /** Whether a click is waited for. */
    public boolean asksPoint() {
        return state.editor.asksPoint();
    }

    /** The objects of the open map that have a property, such as {@code navLink}; none without a map. */
    public List<MapExtra.Marked> marked(String property) {
        return state.editor.marked(property);
    }

    /** Puts an object without a look into the open map, one undo step, and selects it. */
    public void addMarker(String name, Vector3 position, JsonValue properties) {
        state.editor.addMarker(name, position, properties);
    }

    /** Changes the properties of an object of the open map, one undo step. */
    public void setProperties(int number, String label, JsonValue properties) {
        state.editor.setProperties(number, label, properties);
    }

    /** The open map as it is now, another object after each change; only to be compared. Null without a map. */
    public Object mapState() {
        return state.editor.mapState();
    }

    /** The open map as it would be saved now; null without one. */
    public String mapText() {
        return state.editor.mapText();
    }

    /** Whether a shader graph is open (F3-119), which has a ground of its own beside the scene. */
    public boolean showsGraph() {
        return state.editor.showsGraph();
    }

    /** Whether the open file is a dungeon, saved or not. */
    public boolean showsDungeon() {
        return state.editor.showsDungeon();
    }

    /** What keeps the open map or dungeon from being played. */
    public List<String> problemsToPlay() {
        return state.editor.problemsToPlay();
    }

    /** The panels of the open map that were in front of the others on their side when they were last drawn. */
    public List<String> inFront() {
        return state.editor.inFront();
    }

    /** Whether the open map has the spawn point of the player. */
    public boolean hasPlayer() {
        return state.editor.hasPlayer();
    }

    /** The map that is a piece of a land and is shown, itself or with the land's ground; null else (F3-184). */
    public String pieceShown() {
        return state.editor.pieceShown();
    }

    /** Whether a map is a piece of a land. */
    public boolean isPiece(String map) {
        return state.editor.isPiece(map);
    }

    /** Whether the shown map, or the piece whose ground is shown, says where the player starts. */
    public boolean saysWherePlayerStarts() {
        return state.editor.saysWherePlayerStarts();
    }

    /** The place in the middle of the view. */
    public Vector3 lookedAt() {
        return state.editor.lookedAt();
    }

    /** Where the played game's camera is now. */
    public void gameCamera(PerspectiveCamera camera) {
        state.editor.gameCamera(camera);
    }

    /** Takes a value of the played game into the open map. Returns why it cannot, or null. */
    public String take(GameValue value) {
        return state.editor.take(value);
    }

    /** Runs an action once a text field in use has been left, so that its text counts. */
    public void settle(Runnable action) {
        state.editor.settle(action);
    }

    /** For the scripted checks: gives a component of a map object in this copy to its map, as the button does. */
    public void takeForCheck(String object, String component) {
        World world = state.world();
        int entity = world.findByName(object);
        state.toMap.take(panels.gameValue(world.get(entity, LevelNode.class), component,
                world.get(entity, componentType(component))));
    }

    private Class<?> componentType(String name) {
        ComponentRegistry registry = state.context.prefabs().registry();
        return registry.types().get(List.copyOf(registry.names()).indexOf(name));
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
        return editing() ? state.editor.hint() : "";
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

    /** For the scripted checks: makes a prefab of objects of the open map. Returns why it cannot, or null. */
    public String makePrefabForCheck(String name, List<String> objects) {
        return state.editor.makePrefabForCheck(name, objects);
    }

    /** For the scripted checks: gives an object of the open map this {@code set}. */
    public void overrideForCheck(String object, String set) {
        state.editor.overrideForCheck(object, set);
    }

    /** For the scripted checks: shows the open material on this model. */
    public void showMaterialOn(String asset) {
        state.editor.showMaterialOn(asset);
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
