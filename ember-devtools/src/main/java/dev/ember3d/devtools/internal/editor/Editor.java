package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.data.PrefabException;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.PickHit;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.SpotLight;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.extension.imguizmo.ImGuizmo;
import imgui.extension.imguizmo.flag.Mode;
import imgui.extension.imguizmo.flag.Operation;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The editor's base (F3-055): opens a level, room or prefab in a still world over the waiting game, with a free camera,
 * selection, move, rotate and scale handles, snapping, undo and redo. Prefabs can be made, changed and saved (F3-056);
 * maps too, and played (F3-058); glTF levels are only looked at, because Blender writes them. Render thread only;
 * desktop dev builds only, so allocation is fine here.
 */
public final class Editor {

    /** What the handles do. */
    private enum Tool {
        MOVE("Move (W)", "Move", Input.Keys.W, Operation.TRANSLATE),
        ROTATE("Rotate (E)", "Rotate", Input.Keys.E, Operation.ROTATE_X | Operation.ROTATE_Y | Operation.ROTATE_Z),
        SCALE("Scale (R)", "Scale", Input.Keys.R, Operation.SCALE);

        final String label;
        final String word;
        final int key;
        final int operation;

        Tool(String label, String word, int key, int operation) {
            this.label = label;
            this.word = word;
            this.key = key;
            this.operation = operation;
        }
    }

    private static final Log LOG = Log.get("editor");
    /** How long Play waits for the game to take over the saved map. */
    private static final float PLAY_SECONDS = 5f;
    private static final float LOOK_DEGREES_PER_PIXEL = 0.2f;
    private static final float FAST = 4f;
    /** Radius of the marker of things without a model, for drawing and clicking, in metres. */
    private static final float MARKER = 0.35f;
    /** Grid lines on each side of the camera's focus. */
    private static final int GRID_LINES = 25;
    private static final Color GRID = new Color(0.24f, 0.25f, 0.28f, 1f);
    private static final Color GRID_STRONG = new Color(0.45f, 0.47f, 0.52f, 1f);
    private static final Color SPAWN = new Color(0.3f, 1f, 0.5f, 1f);
    private static final Color LIGHT = new Color(1f, 0.8f, 0.3f, 1f);
    private static final Color OTHER = new Color(0.7f, 0.7f, 1f, 1f);
    private static final String QUESTION = "Unsaved changes";
    private static final String MAKE_PREFAB = "Make prefab";

    private final EngineContext context;
    private final Renderer renderer;   // null on headless backends
    private final IntSupplier selection;
    private final IntConsumer select;
    private final GameProject project;   // null: the game says nothing about itself
    private final ViewArea view;
    private final OpenFiles files;       // null: one file at a time, in a game's dev build
    private final Commands ownKeys;      // null: the editor program reads the keys

    private EditorScene scene;   // not null from tryOpen() until the scene has exited
    private World world;         // not null while the scene runs
    private EditDocument document;

    // The open prefab (F3-056); null while a level or model is open.
    private PrefabDocument prefab;
    // The open map (F3-058); null while something else is open. It stays while the game runs, with its undo steps.
    private MapEditor map;
    private boolean mapAssetsChanged;        // its base or a prefab was changed on disk
    private float playIn = -1f;              // waiting for the game to take over the saved map
    private int previewRevision;
    private PrefabTree prefabTree;   // see prefabTree()
    private int prefabTreeOf;        // the assets' generation
    private String part = "";        // the path of the prefab's entity that is chosen (F3-105)
    private int partEntity = World.NONE;
    private boolean namePrefab;      // the question for a new prefab's name opens
    private String nameProblem;
    private Making making;
    private PrefabLibrary previews;
    private Schema schema;
    private PrefabPanel prefabPanel;
    private final List<String> invalid = new ArrayList<>();   // why the preview could not follow the last change
    private boolean shapes = true;
    /** By entity, why a component's shape cannot be drawn (F3-062); the dev tools fill it each frame. */
    private final IntMap<String> shapeProblems = new IntMap<>();
    private String saved;           // the toolbar's message about the last save
    private String saveError;
    private EditHistory levelHistory = new EditHistory(Document.UNDO_STEPS);   // of test moves in a level or model
    private final List<String> problems = new ArrayList<>();
    private String error;
    private boolean changedOnDisk;
    private boolean outsideAsked;   // about that change; not again until the next one

    private KeptFile restoring;   // to be opened with the editor (F3-102)

    private final FlyCamera fly = new FlyCamera();
    private boolean flying;
    private boolean panning;

    // Put back when the editor closes.
    private final Vector3 gamePosition = new Vector3();
    private final Vector3 gameDirection = new Vector3();
    private final Vector3 gameUp = new Vector3();
    private float gameFieldOfView;
    private float gameNear;
    private float gameFar;
    private boolean gameOverlay;
    private String gameEnvironment;
    private final List<PostEffect> switchedOff = new ArrayList<>();

    // Toolbar settings; kept until the game closes.
    private Tool tool = Tool.MOVE;
    private boolean moveAgain;   // a prefab took the place of Move, which the next map gets back
    private boolean worldAxes = true;
    private boolean snapping = true;
    private boolean grid = true;
    private boolean postEffects = true;
    private final float[] moveStep = {0.5f};
    private final float[] turnStep = {15f};
    private final float[] scaleStep = {0.1f};
    private final ImString filter = new ImString(64);

    // A change being made by a handle or the inspector; recorded as one edit when it ends.
    private int changing = -1;
    private Pose changingFrom;
    private boolean dragging;
    // The same for a document: which field its open step belongs to; null for none.
    private String changingKey;

    /** A button of a question. */
    private record Choice(String label, Runnable action) {
    }

    /** Waits for an answer while not null. */
    private String question;
    private final List<Choice> choices = new ArrayList<>();
    private boolean askNow;

    /** Runs when a text field in use has been left, a few frames from now (Ctrl + S and F2 while typing). */
    private Runnable whenSettled;
    private int settling;

    private final Transform handle = new Transform();   // the pose of the map object that has the handles
    private final ImString newMapName = new ImString(64);
    private String newMapBase;
    private final ImString newName = new ImString(64);
    private final ImBoolean newIsCopy = new ImBoolean(true);

    private final Ray ray = new Ray();
    private final PickHit hit = new PickHit();
    private final Vector3 point = new Vector3();
    private final BoundingBox box = new BoundingBox();
    private final BoundingBox all = new BoundingBox();
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 position = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Vector3 scale = new Vector3();
    private final float[] snap = new float[3];

    /**
     * @param selection the dev tools' selected entity
     * @param select selects an entity in the dev tools ({@link World#NONE} for none)
     * @param project what the game says about itself, or null
     * @param view where the game's picture is
     * @param files keeps other files open and reads the keys (F3-118); null when nothing does
     */
    public Editor(EngineContext context, Renderer renderer, IntSupplier selection, IntConsumer select,
            GameProject project, ViewArea view, OpenFiles files) {
        this.files = files;
        if (files == null) {
            ownKeys = new Commands();
            commands(() -> this).forEach(ownKeys::add);
        } else {
            ownKeys = null;
        }
        this.project = project;
        this.view = Objects.requireNonNull(view, "view");
        this.context = Objects.requireNonNull(context, "context");
        this.renderer = renderer;
        this.selection = Objects.requireNonNull(selection, "selection");
        this.select = Objects.requireNonNull(select, "select");
    }

    /** Whether the editor's scene is the one running. */
    public boolean isOpen() {
        return world != null && context.scenes().current() == scene;
    }

    /** Starts the editor with the next frame; false, with the reason in the log, when it cannot. */
    public boolean tryOpen() {
        if (scene != null) {
            return false;
        }
        if (renderer == null) {
            LOG.warn("The editor needs a renderer");
            return false;
        }
        if (context.scenes().current() == null || context.scenes().inTransition()) {
            LOG.warn("The editor cannot open while scenes change; try again");
            return false;
        }
        scene = new EditorScene(this);
        context.scenes().push(scene);
        return true;
    }

    /** Returns to the game; asks first when there are changes. */
    public void requestClose() {
        if (isOpen()) {
            settle(() -> {
                if (files != null) {
                    files.beforePlaying();
                }
                if (files != null && isFile()) {
                    context.scenes().pop();   // the file stays open, with its changes
                } else {
                    unlessChanged(() -> context.scenes().pop());
                }
            });
        }
    }

    /** Whether a prefab is open, whose components this draws itself (F3-056). */
    public boolean editsPrefab() {
        return isOpen() && prefab != null;
    }

    /** Whether a map is open, whose objects this lists itself (F3-058). */
    public boolean editsMap() {
        return isOpen() && map != null;
    }

    /** Whether the dev tools should draw colliders and other shapes for the open prefab or map. */
    public boolean showsShapes() {
        return (editsPrefab() || editsMap()) && shapes;
    }

    /** Where the dev tools note, by entity, why a shape cannot be drawn; shown beside the object. */
    public IntMap<String> shapeProblems() {
        return shapeProblems;
    }

    // ---- Kept while the game is loaded again (F3-102) ----

    /**
     * What is open now, to give to the editor of the game loaded next, to save, or to show again later. Undo steps are
     * shared, not copied: only one editor may go on with them. Test moves in a glTF level are not kept.
     */
    public KeptFile keep() {
        if (restoring != null) {
            return restoring;   // it waits for the editor to open
        }
        endDrag();
        finishChange();
        KeptFile kept = new KeptFile();
        kept.editing = isOpen();
        kept.fly.set(fly);
        if (!isFile()) {
            return kept;
        }
        kept.document = file();
        if (map != null) {
            kept.selected = List.copyOf(map.selection());
            kept.opened = List.copyOf(map.hierarchy().opened());
        }
        return kept;
    }

    /** Goes on with what {@link #keep} returned; for an editor that has not been opened yet. */
    public void restore(KeptFile kept) {
        if (scene != null || isFile()) {
            throw new IllegalStateException("The editor is in use already");
        }
        fly.set(kept.fly);
        restoring = kept;
    }

    /** Whether {@link #tryOpen} would work now. */
    public boolean canOpen() {
        return scene == null && renderer != null && context.scenes().current() != null
                && !context.scenes().inTransition();
    }

    /** The rest of {@link #restore}, once there is a world. */
    private void restoreInWorld() {
        KeptFile kept = restoring;
        restoring = null;
        if (kept != null) {
            show(kept);
        }
    }

    /** Goes on with a kept file in place of what is open; on failure what was open stays. */
    private void show(KeptFile kept) {
        fly.set(kept.fly);
        if (kept.document == null) {
            return;
        }
        try {
            if (kept.document instanceof MapDocument itsMap) {
                openMap(itsMap, kept.frame);
                map.hierarchy().open(kept.opened);
                for (int number : kept.selected) {
                    map.select(number, true);
                }
            } else {
                openPrefab((PrefabDocument) kept.document, kept.frame);
            }
            kept.frame = false;
            changedOnDisk = !file().isNew && !Objects.equals(readFile(), file().onDisk);
        } catch (RuntimeException e) {
            LOG.error("Cannot open " + kept.id() + " again", e);
            error = "Cannot open " + kept.id() + " again: " + e.getMessage();
        }
    }

    // ---- For the editor program (F3-118) ----

    /** The asset that is open now, or that waits for the editor to open; null for none. */
    public String openId() {
        return restoring != null ? restoring.id() : isOpen() && document != null ? document.asset() : null;
    }

    /** Whether the open map or prefab has changes that are not saved. */
    public boolean openIsUnsaved() {
        return restoring != null ? restoring.unsaved() : isFile() && unsaved();
    }

    /** The open map or prefab, or the one that waits for the editor to open; null for none. */
    public Document<?> openDocument() {
        return restoring != null ? restoring.document : file();
    }

    /** Whether an ID is something this can open. */
    public boolean canOpen(String id) {
        Assets assets = context.assets();
        return assets.contains(id) && assets.isLoaded(id)
                && ("model".equals(assets.type(id)) || isPrefab(assets, id) || isMap(assets, id));
    }

    /** Opens an asset in the open editor; {@link OpenFiles#leaving} gets the file that was open. */
    public void openAsset(String id) {
        finishChange();
        unlessChanged(() -> open(id, true));
    }

    /** Shows a kept file in the open editor; {@link OpenFiles#leaving} gets the file that was open. */
    public void showKept(KeptFile kept) {
        finishChange();
        unlessChanged(() -> show(kept));
    }

    /** Closes the open map or prefab without asking; its changes are lost. */
    public void closeOpen() {
        restoring = null;
        if (!isOpen() || document == null) {
            return;
        }
        endDrag();
        finishChange();
        select.accept(World.NONE);
        document.close();
        if (isFile()) {
            file().history.close();
        }
        closeFile();
        document = null;
        levelHistory.clear();
        problems.clear();
        error = null;
        changedOnDisk = false;
    }

    /** The names of the open map's objects. */
    public List<String> objectNames() {
        return map == null ? List.of() : map.document().state().items().stream().map(MapDocument.Item::name).toList();
    }

    /** Selects an object of the open map by its name and looks at it; false when there is none. */
    public boolean selectObject(String name) {
        for (MapDocument.Item item : map == null ? List.<MapDocument.Item>of() : map.document().state().items()) {
            if (item.name().equals(name)) {
                map.stopPlacing();
                map.select(item.number(), false);
                select.accept(map.mainEntity());
                frameSelection();
                return true;
            }
        }
        return false;
    }

    /** What the mouse and keys do now, for the status line. */
    public String hint() {
        if (map != null && map.isPlacing()) {
            return "Click puts one down; Escape ends placing";
        }
        return flying ? "W A S D and Q E fly, Shift faster" : dragging ? "Ctrl turns snapping round"
                : "Right mouse + W A S D flies, middle mouse pans, the wheel zooms; click selects, Shift + click adds";
    }

    /**
     * Everything the editor's keys and menus do.
     *
     * @param editor the editor now, or null while no game runs; commands stay while games come and go
     */
    public static List<Command> commands(Supplier<Editor> editor) {
        List<Command> out = new ArrayList<>();
        Command.Context typing = Command.Context.TYPING;
        Command.Context panels = Command.Context.PANELS;
        Command.Context scene = Command.Context.SCENE;
        add(out, editor, "file.save", "File", "Save", "Writes the open map or prefab",
                List.of(Key.ctrl(Input.Keys.S)), typing, Editor::isFile, null, e -> e.settle(() -> e.save(null)));
        add(out, editor, "edit.undo", "Edit", "Undo", "Takes the last change back",
                List.of(Key.ctrl(Input.Keys.Z)), panels, e -> !e.dragging && e.history().undoLabel() != null, null,
                Editor::undo);
        add(out, editor, "edit.redo", "Edit", "Redo", "Makes the change again that was taken back",
                List.of(Key.ctrl(Input.Keys.Y), Key.ctrlShift(Input.Keys.Z)), panels,
                e -> !e.dragging && e.history().redoLabel() != null, null, Editor::redo);
        out.replaceAll(c -> switch (c.id()) {
            case "edit.undo" -> c.showing(() -> named("Undo", editor.get(), e -> e.history().undoLabel()));
            case "edit.redo" -> c.showing(() -> named("Redo", editor.get(), e -> e.history().redoLabel()));
            default -> c;
        });
        add(out, editor, "edit.duplicate", "Edit", "Duplicate",
                "Copies the selected objects of the map, or child of the prefab",
                List.of(Key.ctrl(Input.Keys.D)), panels, e -> e.hasMap() || e.hasChild(), null,
                e -> e.once(e::duplicate));
        add(out, editor, "edit.delete", "Edit", "Delete",
                "Deletes the selected objects of the map, or child of the prefab",
                List.of(Key.of(Input.Keys.FORWARD_DEL), Key.of(Input.Keys.DEL)), panels,
                e -> e.hasMap() || e.hasChild(), null, e -> e.once(e::delete));
        add(out, editor, "edit.cut", "Edit", "Cut", "Copies the selected objects of the map and deletes them",
                List.of(Key.ctrl(Input.Keys.X)), panels, Editor::hasSelection, null, e -> {
                    e.copy();
                    e.once(e.map::deleteSelection);
                });
        add(out, editor, "edit.copy", "Edit", "Copy",
                "Copies the selected objects and what is below them, for this or another map",
                List.of(Key.ctrl(Input.Keys.C)), panels, Editor::hasSelection, null, Editor::copy);
        add(out, editor, "edit.paste", "Edit", "Paste", "Adds the copied objects where they were",
                List.of(Key.ctrl(Input.Keys.V)), panels, Editor::hasMap, null, e -> e.once(e::paste));
        add(out, editor, "edit.group", "Edit", "Group", "Puts the selected objects into a new group",
                List.of(Key.ctrl(Input.Keys.G)), panels, Editor::hasSelection, null,
                e -> e.once(e.map::groupSelection));
        add(out, editor, "edit.parent", "Edit", "Set parent",
                "Makes the object selected last the parent of the others; nothing moves",
                List.of(Key.ctrl(Input.Keys.P)), panels, e -> e.hasMap() && e.map.selection().size() > 1, null,
                e -> e.once(e.map::parentSelection));
        add(out, editor, "edit.clearParent", "Edit", "Clear parent",
                "Takes the selected objects out of their group or parent; nothing moves",
                List.of(Key.alt(Input.Keys.P)), panels, Editor::hasSelection, null,
                e -> e.once(e.map::freeSelection));
        add(out, editor, "prefab.make", "Edit", "Make prefab...",
                "Makes a prefab of the selected objects and what is below them", List.of(), panels,
                Editor::hasSelection, null, e -> e.settle(e::askForPrefabName));
        add(out, editor, "prefab.unpack", "Edit", "Unpack prefab",
                "Takes the prefabs of the selected objects apart into objects of the map", List.of(), panels,
                e -> e.hasMap() && e.map.hasPrefabSelected(), null, e -> e.once(e.map::unpackSelection));
        add(out, editor, "prefab.apply", "Edit", "Apply changes to prefab",
                "Writes what the selected object changes into its prefab, for all that use it", List.of(), panels,
                e -> e.hasMap() && e.map.hasOverrides(), null, e -> e.settle(() -> e.applyToPrefab(key -> true)));
        add(out, editor, "prefab.takeBack", "Edit", "Take back changes of prefab",
                "Makes the selected objects as their prefabs again", List.of(), panels,
                e -> e.hasMap() && e.map.hasPrefabSelected(), null, e -> e.once(e.map::takeBackOverrides));
        add(out, editor, "edit.selectAll", "Edit", "Select all", "Selects every object of the map",
                List.of(Key.ctrl(Input.Keys.A)), panels, Editor::hasMap, null, e -> e.map.selectAll());
        add(out, editor, "edit.stopPlacing", "Edit", "Stop placing", "Ends putting down objects with each click",
                List.of(Key.of(Input.Keys.ESCAPE)), panels, e -> e.hasMap() && e.map.isPlacing(), null,
                e -> e.map.stopPlacing());
        for (Tool tool : Tool.values()) {
            add(out, editor, "tool." + tool.word.toLowerCase(Locale.ROOT), "Scene", tool.word,
                    tool.word + " the selected objects with handles", List.of(Key.of(tool.key)), scene,
                    e -> e.toolKeys() && (e.prefab == null || tool != Tool.MOVE || e.hasChild()), e -> e.tool == tool,
                    e -> e.tool = tool);
        }
        add(out, editor, "scene.worldAxes", "Scene", "World axes",
                "Handles along the world's axes, or along the object's own", List.of(Key.of(Input.Keys.X)), scene,
                Editor::toolKeys, e -> e.worldAxes, e -> e.worldAxes = !e.worldAxes);
        add(out, editor, "scene.snap", "Scene", "Snap",
                "Moves, turns and scales in steps; Ctrl turns it round in a drag",
                List.of(), scene, Editor::toolKeys, e -> e.snapping, e -> e.snapping = !e.snapping);
        add(out, editor, "scene.grid", "Scene", "Grid", "Shows the ground grid", List.of(Key.of(Input.Keys.G)), scene,
                Editor::toolKeys, e -> e.grid, e -> e.grid = !e.grid);
        add(out, editor, "scene.shapes", "Scene", "Shapes", "Shows colliders and other shapes of the open file",
                List.of(Key.of(Input.Keys.C)), scene, Editor::toolKeys, e -> e.shapes, e -> e.shapes = !e.shapes);
        add(out, editor, "scene.postEffects", "Scene", "Post effects", "Shows the game's post effects while editing",
                List.of(), scene, Editor::toolKeys, e -> e.postEffects, e -> {
                    e.postEffects = !e.postEffects;
                    e.usePostEffects(e.postEffects);
                });
        add(out, editor, "scene.frame", "Scene", "Look at selection", "Moves the camera to the selected objects",
                List.of(Key.of(Input.Keys.F)), panels, Editor::toolKeys, null, Editor::frameSelection);
        add(out, editor, "scene.frameAll", "Scene", "Look at everything", "Moves the camera so that everything shows",
                List.of(Key.of(Input.Keys.HOME)), panels, Editor::toolKeys, null, Editor::frameAll);
        add(out, editor, "game.play", "Game", "Play map", "Saves the open map and plays it in the game",
                List.of(Key.of(Input.Keys.F5)), typing, e -> e.map != null && e.playIn < 0f, null,
                e -> e.settle(e::play));
        return out;
    }

    private static void add(List<Command> out, Supplier<Editor> editor, String id, String menu, String name,
            String tooltip, List<Key> keys, Command.Context context, Predicate<Editor> allowed,
            Predicate<Editor> checked, Consumer<Editor> run) {
        BooleanSupplier on = checked == null ? null : () -> editor.get() != null && checked.test(editor.get());
        out.add(new Command(id, menu, name, tooltip, keys, context, () -> {
            Editor e = editor.get();
            return e != null && e.isOpen() && e.question == null && allowed.test(e);
        }, on, () -> run.accept(editor.get())));
    }

    private static String named(String name, Editor editor, Function<Editor, String> label) {
        String what = editor == null || !editor.isOpen() ? null : label.apply(editor);
        return what == null ? name : name + " " + what;
    }

    private boolean hasMap() {
        return map != null && !dragging;   // undoing or deleting in a drag would mix two changes
    }

    private boolean hasSelection() {
        return hasMap() && map.main() != null;
    }

    private void copy() {
        Gdx.app.getClipboard().setContents(map.copied());
    }

    private void paste() {
        if (!map.paste(Gdx.app.getClipboard().getContents())) {
            LOG.info("Nothing to paste: the clipboard holds no objects of a map");
        }
    }

    private boolean toolKeys() {
        return !dragging && !flying;   // W and E fly then
    }

    /** For the scripted checks: opens a map and duplicates its first object, one undo step. */
    public void openForCheck(String id) {
        open(id, true);
        map.select(map.document().state().items().get(0).number(), false);
        once(map::duplicateSelection);
    }

    /** For the scripted checks: takes every change back, so that nothing is saved, and plays the map. */
    public void playForCheck() {
        while (history().undo()) {
            continue;
        }
        play();
    }

    public String makePrefabForCheck(String name, List<String> objects) {
        map.choose(map.document().state().items().stream().filter(i -> objects.contains(i.name()))
                .map(MapDocument.Item::number).toList());
        return makePrefab(name);
    }

    public void overrideForCheck(String object, String set) {
        selectObject(object);
        MapDocument.Item item = map.main();
        once(() -> changeMap("check", "Change " + object,
                state -> state.with(item.with("set", new JsonReader().parse(set)))));
    }

    public String choosePartForCheck(String path) {
        choosePart(path);
        followSelection();
        return part + " " + (selected() == World.NONE ? null
                : world.transforms().getWorldPosition(selected(), new Vector3()));
    }

    private float roomCell() {
        return project == null ? 0f : project.roomCell();
    }

    // ---- The scene's calls ----

    void entered(World world) {
        this.world = world;
        select.accept(World.NONE);
        PerspectiveCamera camera = renderer.camera();
        gamePosition.set(camera.position);
        gameDirection.set(camera.direction);
        gameUp.set(camera.up);
        gameFieldOfView = camera.fieldOfView;
        gameNear = camera.near;
        gameFar = camera.far;
        camera.fieldOfView = 50f;
        camera.near = 0.1f;
        camera.far = 1000f;
        gameEnvironment = renderer.environment().current();
        gameOverlay = context.debug().isVisible();
        context.debug().setVisible(true);   // the grid, the markers and the selection are debug shapes
        usePostEffects(postEffects);
        fly.applyTo(camera);
        if (map != null) {   // it was open when the editor closed
            document = new EditDocument(world, map.document().id());
            map.enter(world);
            changedOnDisk = !Objects.equals(readFile(), file().onDisk);
        }
        restoreInWorld();
    }

    void exited() {
        if (files != null) {   // F2 and Play leave the file open, with its undo steps
            restoring = keep();
            restoring.editing = false;
        }
        PerspectiveCamera camera = renderer.camera();
        camera.position.set(gamePosition);
        camera.direction.set(gameDirection);
        camera.up.set(gameUp);
        camera.fieldOfView = gameFieldOfView;
        camera.near = gameNear;
        camera.far = gameFar;
        renderer.environment().show(gameEnvironment);
        context.debug().setVisible(gameOverlay);
        usePostEffects(true);
        select.accept(World.NONE);
        context.input().releaseAll();   // keys held in the editor must not act in the game
        problems.clear();
        if (changingKey != null) {
            finishChange();
        }
        document = null;
        if (files == null && map != null && !unsaved()) {
            map.leave();   // it opens again with the editor
        } else {
            closeFile();
            previews = null;
        }
        playIn = -1f;
        mapAssetsChanged = false;
        question = null;
        choices.clear();
        whenSettled = null;
        error = null;
        changing = -1;
        changingFrom = null;
        dragging = false;
        levelHistory.clear();
        flying = false;
        panning = false;
        changedOnDisk = false;
        world = null;
        scene = null;
    }

    /** Once per frame before the world is drawn: keys, the camera, the grid and the markers. */
    void update() {
        if (changedOnDisk && document != null && changing < 0 && changingKey == null) {
            if (unsaved()) {
                askAboutOutside(false);
            } else if (isFile()) {
                takeTheirs();
            } else {
                open(document.asset(), false);
            }
        }
        moveCamera();
        if (ownKeys != null) {
            Command pressed = ownKeys.pressed(Key::justPressed,
                    c -> c == Command.Context.TYPING || !view.keyboardTaken());
            if (pressed != null) {
                pressed.run().run();
            }
        }
        followPrefab();
        followMap();
        fly.applyTo(renderer.camera());
        shapes();
        waitToPlay();
        waitForPrefab();
    }

    void assetReloaded(AssetReloaded event) {
        if (document == null) {
            return;
        }
        if (prefab != null) {
            if (event.id().equals(prefab.id())) {
                fileChanged();
            } else if (isPrefab(context.assets(), event.id())) {
                previewRevision = prefab.revision() - 1;   // it may be in this one
            }
        } else if (map != null) {
            if (event.id().equals(map.document().id())) {
                fileChanged();
            } else {
                mapAssetsChanged = true;
            }
        } else if (event.id().equals(document.asset()) || isPrefab(context.assets(), event.id())) {
            changedOnDisk = true;   // a level shows its prefabs too
        }
    }

    private void fileChanged() {
        if (!Objects.equals(readFile(), file().onDisk)) {
            changedOnDisk = true;
            outsideAsked = false;
        }
    }

    /** Shows what something else wrote into the open file; undo brings back what was there. */
    private void takeTheirs() {
        changedOnDisk = false;
        String text = readFile();
        if (text == null) {
            file().keepMine(null);
            error = file().path + " is gone; Save writes it again";
            return;
        }
        try {
            file().takeTheirs(text);
            LOG.info("Took over " + file().path + ", which was changed on disk");
        } catch (RuntimeException e) {
            file().keepMine(text);
            error = file().path + " was changed on disk and cannot be shown: " + e.getMessage();
            LOG.warn(error);
        }
    }

    /** @param again also when the user has closed the question before */
    private void askAboutOutside(boolean again) {
        if (!isFile() || question != null || outsideAsked && !again) {
            return;
        }
        outsideAsked = true;
        ask(file().path + " was changed on disk, and has changes here that are not saved.",
                new Choice("Keep mine", () -> {
                    file().keepMine(readFile());
                    changedOnDisk = false;
                }), new Choice("Take theirs", this::takeTheirs));
    }

    // ---- Opening ----

    /** Opens a model or prefab asset; on failure what was open stays. */
    private void open(String asset, boolean frame) {
        if (!"model".equals(context.assets().type(asset))) {
            changedOnDisk = false;
            try {
                if (isMap(context.assets(), asset)) {
                    openMap(at(new MapDocument(asset, context.assets().get(asset, JsonValue.class)),
                            context.assets().path(asset), false), frame);
                    return;
                }
                openPrefab(at(new PrefabDocument(asset, previews().data(asset), schema()),
                        context.assets().path(asset), false), frame);
            } catch (RuntimeException e) {
                LOG.error("Cannot open " + asset, e);
                error = "Cannot open " + asset + ": " + e.getMessage();
            }
            return;
        }
        IntArray before = new IntArray();
        world.entities(before);
        List<String> found = new ArrayList<>();
        IntArray made;
        changedOnDisk = false;
        try {
            made = load(asset, found);
        } catch (RuntimeException e) {
            LOG.error("Cannot open " + asset, e);
            error = "Cannot open " + asset + ": " + e.getMessage();
            IntArray now = new IntArray();
            world.entities(now);
            for (int i = 0; i < now.size; i++) {
                if (!before.contains(now.get(i))) {
                    world.destroy(now.get(i));
                }
            }
            return;
        }
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, asset);
        for (int i = 0; i < made.size; i++) {
            int entity = made.get(i);
            if (world.name(entity) == null) {
                world.setName(entity, asset);
            }
            document.add(entity);
        }
        levelHistory.clear();
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        problems.addAll(found);
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + asset + " (" + document.size() + " objects)");
    }

    /** Creates the asset's entities in the editor's world; the waiting game hears nothing of it. */
    private IntArray load(String asset, List<String> found) {
        Level level = new LevelLoader(context.assets(), previews()).setStrict(false).load(world, asset);
        if (isLevel(level)) {
            found.addAll(level.problems());
            return new IntArray(level.entities());
        }
        level.unload();   // a plain model, perhaps with a skeleton: one thing, not its parts
        int entity = world.create();
        world.add(entity, new Transform());
        world.add(entity, new Model(asset));
        return IntArray.with(entity);
    }

    /** Whether a model is more than meshes: it has nodes with properties (prefabs, spawn points, ...) or lights. */
    private boolean isLevel(Level level) {
        IntArray entities = level.entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            LevelNode node = world.get(e, LevelNode.class);
            if (isLight(e) || node != null && !node.properties.equals("{}")) {
                return true;
            }
        }
        return !level.problems().isEmpty();
    }

    /** The game's prefabs, publishing to nobody. */
    private PrefabLibrary previews() {
        if (previews == null) {
            previews = context.prefabs().withEvents(new QuietEvents());
        }
        return previews;
    }

    // ---- Prefabs (F3-056) ----

    /** Tells a document where its file is. */
    private <D extends Document<?>> D at(D next, String path, boolean isNew) {
        next.path = path;
        next.isNew = isNew;
        next.manifest = context.config().assetManifest;
        next.onDisk = isNew ? null : readFile(path);
        if (files != null) {
            next.share(files.undoMemory());
        }
        return next;
    }

    private void openPrefab(PrefabDocument next, boolean frame) {
        String id = next.id();
        next.meet(schema());
        if (next.components() == null || !next.components().isObject()) {
            throw new IllegalArgumentException("it has no \"components\" object");
        }
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, id);
        prefab = next;
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
        if (tool == Tool.MOVE) {
            tool = Tool.ROTATE;   // a prefab has no position
            moveAgain = true;
        }
        previewRevision = prefab.revision() - 1;
        prefabTree = null;
        part = "";
        followPrefab();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + id + (next.isNew ? " (new)" : ""));
    }

    private Schema schema() {
        if (schema == null) {
            schema = new Schema(context.prefabs().registry());
            prefabPanel = new PrefabPanel(context.assets(), schema, new FitWords(context.prefabs().registry()),
                    this::changeComponents);
        }
        return schema;
    }

    /** Closes the open prefab or map. */
    private void closeFile() {
        if (map != null) {
            map.leave();
            map = null;
        }
        prefab = null;
        prefabTree = null;
        making = null;
        invalid.clear();
        changingKey = null;
        outsideAsked = false;
        saved = null;
        saveError = null;
    }

    /** Spawns the preview again when the data has changed; the last good one stays when it is invalid. */
    private void followPrefab() {
        if (prefab == null) {
            return;
        }
        followSelection();
        if (previewRevision == prefab.revision()) {
            return;
        }
        previewRevision = prefab.revision();
        if (prefabTree().node(part) == null) {
            part = "";   // undone or gone
        }
        invalid.clear();
        int entity;
        try {
            entity = previews().spawnData(world, prefab.id(), prefab.json(), 0f, 0f, 0f);
        } catch (PrefabException e) {
            invalid.addAll(e.problems());
            return;
        } catch (RuntimeException e) {
            invalid.add(String.valueOf(e.getMessage()));
            return;
        }
        world.setName(entity, prefab.id());
        if (document.size() == 0) {
            document.add(entity);
            choosePart("");
            return;
        }
        int old = document.entity(0);
        boolean wasSelected = selected() != World.NONE;
        document.replace(0, entity);
        if (old != World.NONE) {
            world.destroy(old);
        }
        if (wasSelected) {
            choosePart(part);
        }
    }

    /** The open prefab's entities, those of the prefabs in it included. */
    private PrefabTree prefabTree() {
        int generation = context.assets().generation();
        if (prefabTree == null || prefabTree.root() != prefab.json() || prefabTreeOf != generation) {
            prefabTree = new PrefabTree(prefab.json(), id -> previews().data(id));
            prefabTreeOf = generation;
        }
        return prefabTree;
    }

    /** Makes the entity that was clicked in the scene the chosen part. */
    private void followSelection() {
        int now = selected();
        if (now == partEntity || !invalid.isEmpty()) {
            return;   // an invalid prefab still shows its last good entities, which the data does not match
        }
        String found = "";
        for (PrefabTree.Node node : prefabTree().nodes()) {
            if (now != World.NONE && entityOf(node.path) == now) {
                found = node.path;
            }
        }
        part = found;
        partEntity = now;
    }

    /** The entity of a part of the open prefab, or {@link World#NONE}. */
    private int entityOf(String path) {
        int root = document.entity(0);
        if (path.isEmpty() || root == World.NONE) {
            return root;
        }
        try {
            return previews().child(world, root, path);
        } catch (IllegalArgumentException e) {
            return World.NONE;   // it is in the data, but not in what could be spawned
        }
    }

    private void choosePart(String path) {
        part = path;
        int entity = entityOf(path);
        select.accept(entity == World.NONE ? document.entity(0) : entity);
        partEntity = selected();
    }

    /** A child of the open prefab's own file is chosen: it can be moved, copied and deleted. */
    private boolean hasChild() {
        PrefabTree.Node node = prefab == null || dragging ? null : prefabTree().node(part);
        return node != null && node.isOwnChild();
    }

    private void duplicate() {
        if (map != null) {
            map.duplicateSelection();
            return;
        }
        PrefabTree tree = prefabTree();
        PrefabTree.Node node = tree.node(part);
        String name = tree.freeName(node.parent, node.name().replaceAll("-\\d+$", ""));
        JsonValue copy = new MapDocument.Item(0, node.json).with("name", new JsonValue(name)).json();
        changePrefab("duplicate", "Duplicate " + part, root -> tree.changed(root).withChild(node.parent, copy));
        part = PrefabTree.join(node.parent, name);
    }

    private void delete() {
        if (map != null) {
            map.deleteSelection();
            return;
        }
        PrefabTree tree = prefabTree();
        String path = part;
        changePrefab("delete", "Delete " + path, root -> tree.changed(root).without(path));
        part = tree.node(path).parent;
    }

    private void changeComponents(String key, String label, UnaryOperator<JsonValue> change) {
        PrefabTree tree = prefabTree();
        String path = part;
        changePrefab(path + " " + key, path.isEmpty() ? label : label + " of " + path, root -> {
            PrefabTree now = tree.changed(root);
            return now.withView(path, change.apply(now.view(path)));
        });
    }

    private void changePrefab(String key, String label, UnaryOperator<JsonValue> change) {
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            prefab.beginStep(label);
        }
        prefab.change(change.apply(prefab.stepStart()));
    }

    /** What the tree in the Components panel asks for. */
    private final class PartChanges implements PrefabPanel.Parts {
        @Override
        public void choose(String path) {
            settle(() -> choosePart(path));
        }

        @Override
        public void change(String key, String label, UnaryOperator<JsonValue> change, String chosen) {
            if (chosen.equals(part)) {
                changePrefab(key, label, change);   // a number being dragged
            } else {
                once(() -> changePrefab(key, label, change));
                part = chosen;
            }
        }

        @Override
        public void duplicate() {
            settle(() -> once(Editor.this::duplicate));
        }

        @Override
        public void delete() {
            settle(() -> once(Editor.this::delete));
        }
    }

    // ---- Prefabs of a map's objects (F3-105) ----

    /** A prefab was written; its objects change when the game has loaded it. */
    private record Making(String id, MapDocument.State from, PrefabMaker.Made made, String label, float[] left) {
    }

    private void askForPrefabName() {
        if (assetsDir() == null) {
            saveError = cannotSave();
            return;
        }
        newName.set("");
        nameProblem = null;
        namePrefab = true;
    }

    private void prefabName() {
        if (namePrefab) {
            namePrefab = false;
            ImGui.openPopup(MAKE_PREFAB);
        }
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() / 2f,
                ImGuiCond.Appearing, 0.5f, 0.5f);
        if (!ImGui.beginPopupModal(MAKE_PREFAB, new ImBoolean(true), ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        if (map == null || map.main() == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        ImGui.text("A prefab of " + map.what() + " and what is below");
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(22f * ImGui.getFontSize());
        boolean enter = ImGui.inputTextWithHint("##prefabName", "name", newName, ImGuiInputTextFlags.EnterReturnsTrue);
        String name = newName.get().trim();
        String problem = nameTaken(name);
        ImGui.textDisabled(problem != null ? problem : newId(name) + "\n" + PrefabFiles.FOLDER + name + ".json");
        if (nameProblem != null) {
            ImGui.pushTextWrapPos(26f * ImGui.getFontSize());
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, nameProblem);
            ImGui.popTextWrapPos();
        }
        ImGui.beginDisabled(problem != null);
        if (ImGui.button("Make prefab") || enter && problem == null) {
            nameProblem = makePrefab(name);
            if (nameProblem == null) {
                ImGui.closeCurrentPopup();
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** Why a new prefab cannot have this name, or null. */
    private String nameTaken(String name) {
        String problem = PrefabFiles.problem(assetsDir(), name);
        return problem == null && context.assets().contains(newId(name)) ? newId(name) + " exists already" : problem;
    }

    /** Writes a prefab of the selection; the objects change when the game knows it. Returns why it cannot, or null. */
    String makePrefab(String name) {
        finishChange();
        map.follow();
        String id = newId(name);
        PrefabMaker.Made made;
        try {
            made = map.madePrefab(id);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        String problem = problemOf(id, made.prefab());
        if (problem != null) {
            return problem;
        }
        String path = PrefabFiles.FOLDER + name + ".json";
        try {
            PrefabFiles.save(assetsDir(), path, made.prefab());
            PrefabFiles.addToManifest(assetsDir(), context.config().assetManifest, id, path);
        } catch (IOException e) {
            LOG.error("Cannot write " + path, e);
            return "Not written: " + e.getMessage();
        }
        LOG.info("Made " + id);
        if (!made.lost().isEmpty()) {
            LOG.warn(id + " cannot hold the properties for the game of " + String.join(", ", made.lost()));
        }
        making = new Making(id, map.document().state(), made, "Make " + id + " of " + map.what(),
                new float[] {PLAY_SECONDS});
        return null;
    }

    /** Why a prefab cannot be spawned, or null. */
    private String problemOf(String id, JsonValue data) {
        World checked = new World(false);
        try {
            previews().spawnData(checked, id, data, 0f, 0f, 0f);
            return null;
        } catch (PrefabException e) {
            return String.join("\n", e.problems());
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage());
        } finally {
            checked.clear();
        }
    }

    private void waitForPrefab() {
        if (making == null || map == null) {
            return;
        }
        Making now = making;
        if (context.assets().contains(now.id()) && context.assets().isLoaded(now.id())) {
            making = null;
            finishChange();
            if (map.document().state() != now.from()) {
                saveError = now.id() + " is made, but the map was changed meanwhile; its objects stay";
                return;
            }
            once(() -> changeMap("make", now.label(), state -> now.made().state()));
            map.select(now.made().instance(), false);
            return;
        }
        now.left()[0] -= context.time().unscaledDelta();
        if (now.left()[0] < 0f) {
            making = null;
            saveError = "The game did not load " + now.id() + "; is hot reload on?";
        }
    }

    /** Writes changes of the main object into its prefab, as one step with taking them off the object. */
    void applyToPrefab(Predicate<String> keys) {
        finishChange();
        MapDocument.Item item = map.main();
        String id = item.text("prefab");
        String path = context.assets().path(id);
        if (assetsDir() == null || files != null && files.hasUnsaved(id)) {
            saveError = assetsDir() == null ? cannotSave() : id + " has changes that are not saved; save it first";
            return;
        }
        try {
            String before = PrefabFiles.read(assetsDir(), path);
            PrefabMaker.Applied applied = PrefabMaker.apply(new PrefabTree(previews().data(id), previews()::data),
                    MapDocument.value(item.json(), "set"), keys);
            if (before == null || applied.count() == 0) {
                saveError = before == null ? path + " is gone" : "The place of a prefab's child cannot be applied";
                return;
            }
            String problem = problemOf(id, applied.prefab());
            if (problem != null) {
                saveError = problem;
                return;
            }
            String after = PrefabFiles.save(assetsDir(), path, applied.prefab());
            MapDocument.State now = map.document().state();
            map.document().perform(new FileEdit(map.document().edit(now,
                    now.with(item.with("set", applied.set())),
                    "Apply " + applied.count() + " change(s) of " + item.name() + " to " + id),
                    assetsDir().resolve(path), before, after));
            saveError = null;
            LOG.info("Wrote " + applied.count() + " change(s) of " + item.name() + " into " + path);
        } catch (IOException | RuntimeException e) {
            LOG.error("Cannot change " + id, e);
            saveError = "Not applied: " + e.getMessage();
        }
    }

    // ---- Maps (F3-058) ----

    private void openMap(MapDocument next, boolean frame) {
        String id = next.id();
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, id);   // the map keeps its objects itself
        map = new MapEditor(context, renderer, previews(), schema(), next, roomCell(),
                shapeProblems, this::changeMap, new MapEditor.Scene() {
                    @Override
                    public void look() {
                        frameSelection();
                    }

                    @Override
                    public void settle(Runnable action) {
                        Editor.this.settle(action);
                    }

                    @Override
                    public void makePrefab() {
                        Editor.this.settle(Editor.this::askForPrefabName);
                    }

                    @Override
                    public void applyToPrefab(Predicate<String> keys) {
                        Editor.this.settle(() -> Editor.this.applyToPrefab(keys));
                    }
                }, project);
        map.enter(world);
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
        if (moveAgain && tool == Tool.ROTATE) {
            tool = Tool.MOVE;
        }
        moveAgain = false;
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + id + (next.isNew ? " (new)" : "") + " (" + next.state().items().size() + " objects)");
    }

    /** Shows the map as it is now, and keeps the dev tools' selection on its main object. */
    private void followMap() {
        if (map == null) {
            return;
        }
        if (mapAssetsChanged && changingKey == null) {
            mapAssetsChanged = false;
            map.assetsChanged();
        }
        map.follow();
        if (changingKey == null) {
            map.check();
        }
        if (selection.getAsInt() != map.mainEntity()) {
            select.accept(map.mainEntity());
        }
    }

    private void changeMap(String key, String label, UnaryOperator<MapDocument.State> change) {
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            map.document().beginStep(label);
        }
        MapDocument.State before = map.document().stepStart();
        map.document().change(map.snapped(before, change.apply(before)));
    }

    /** A change that is complete at once, so that the next one is another step. */
    private void once(Runnable change) {
        finishChange();
        change.run();
        finishChange();
    }

    /** Why the map cannot be played now, or null. */
    private String cannotPlay() {
        if (project == null) {
            return "This game has no scene for maps: give DevTools.wrap its GameProject";
        }
        if (assetsDir() == null) {
            return cannotSave();
        }
        return map.problems().isEmpty() ? null : "Repair the map's problems to play it";
    }

    /** Saves the map and starts it in the game's scene, in place of the scene that waits. */
    private void play() {
        finishChange();
        map.follow();
        map.check();
        if (cannotPlay() != null) {
            return;   // the toolbar says why
        }
        map.stopPlacing();
        if (files != null) {
            files.beforePlaying();
        }
        if (unsaved()) {
            save(() -> playIn = PLAY_SECONDS);
        } else {
            playIn = PLAY_SECONDS;
        }
    }

    private void waitToPlay() {
        if (playIn < 0f || map == null) {
            return;
        }
        MapDocument open = map.document();
        Assets assets = context.assets();
        if (assets.contains(open.id()) && assets.isLoaded(open.id())
                && PrefabDocument.same(assets.get(open.id(), JsonValue.class), open.json())) {
            playIn = -1f;
            Scene played = project.mapScene(open.id());
            if (played == null) {
                saveError = "This game has no scene for maps (GameProject.mapScene)";
                return;
            }
            LOG.info("Playing " + open.id());
            context.scenes().pop();
            context.scenes().replace(played);   // not on top: the waiting scene would hear its events
            return;
        }
        playIn -= context.time().unscaledDelta();
        if (playIn < 0f) {
            saveError = "The game did not take over " + file().path + "; is hot reload on?";
        }
    }

    /** A prefab's handles change its preview; when a drag ends, the turn or scale goes into the data. */
    private void poseToData(Pose now) {
        JsonValue after = prefab.json();
        String what = "Scale ";
        if (!now.rotation().equals(changingFrom.rotation())) {
            Quaternion q = now.rotation();
            after = prefab.withValue(after, "Transform", "rotation",
                    PrefabPanel.array(rounded(q.getYaw()), rounded(q.getPitch()), rounded(q.getRoll())));
            what = "Rotate ";
        }
        if (now.sx() != changingFrom.sx() || now.sy() != changingFrom.sy() || now.sz() != changingFrom.sz()) {
            after = prefab.withValue(after, "Transform", "scale",
                    PrefabPanel.array(rounded(now.sx()), rounded(now.sy()), rounded(now.sz())));
        }
        prefab.perform(prefab.edit(after, what + prefab.id()));
    }

    /** To 0.001, so that float noise of the handles does not get into files. */
    private static float rounded(float value) {
        return Math.round(value * 1000f) / 1000f;
    }

    private Path assetsDir() {
        String dir = context.config().assetsDir;
        return dir == null || dir.isBlank() ? null : Path.of(dir);
    }

    /** Whether what is open can be saved: a prefab or a map. */
    private boolean isFile() {
        return prefab != null || map != null;
    }

    /** The open prefab or map; null for none. */
    private Document<?> file() {
        return map != null ? map.document() : prefab;
    }

    private EditHistory history() {
        return isFile() ? file().history : levelHistory;
    }

    /** The open file's text now; null when there is none or it cannot be read. */
    private String readFile() {
        return readFile(file().path);
    }

    private String readFile(String path) {
        Path dir = assetsDir();
        try {
            return dir == null ? null : PrefabFiles.read(dir, path);
        } catch (IOException e) {
            return null;
        }
    }

    /** Whether leaving now would lose something. */
    private boolean unsaved() {
        return isFile() ? file().unsaved() : levelHistory.unsaved();
    }

    /** Saves the prefab or map, after asking when its file was changed by something else; then runs {@code next}. */
    private void save(Runnable next) {
        finishChange();
        followPrefab();
        if (!isFile() || cannotSave() != null) {
            return;   // the toolbar says why
        }
        String now = readFile();
        if (Objects.equals(now, file().onDisk)) {
            write(next);
        } else {
            ask(file().path + " was changed on disk since you opened it.", new Choice("Keep mine", () -> {
                file().keepMine(now);
                write(next);
            }), new Choice("Take theirs", this::takeTheirs), new Choice("Cancel", () -> { }));
        }
    }

    /** Why the open prefab or map cannot be saved now, or null. A map may have problems: it is still being made. */
    private String cannotSave() {
        if (assetsDir() == null) {
            return "No assets folder to save to: start the game with its dev launcher";
        }
        return invalid.isEmpty() ? null : "Fix the problems in the Components panel first";
    }

    private void write(Runnable next) {
        saved = null;
        saveError = null;
        try {
            file().save(assetsDir());
        } catch (IOException | RuntimeException e) {
            LOG.error("Cannot save " + file().id(), e);
            saveError = "Not saved: " + e;
            return;
        }
        changedOnDisk = false;
        saved = "Saved " + file().path;
        LOG.info(saved);
        if (next != null) {
            next.run();
        }
    }

    /** {@code prefab.<name>}, or only the name when the manifest has prefabs and none has that prefix. */
    private String newId(String name) {
        boolean any = false;
        for (String id : context.assets().ids()) {
            if (isPrefab(context.assets(), id)) {
                if (id.startsWith("prefab.")) {
                    return "prefab." + name;
                }
                any = true;
            }
        }
        return any ? name : "prefab." + name;
    }

    private void newPrefab() {
        if (ImGui.button("New prefab")) {
            newName.set("");
            ImGui.openPopup("newPrefab");
        }
        if (!ImGui.beginPopup("newPrefab")) {
            return;
        }
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(220f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        String id = newId(name);
        if (prefab != null) {
            ImGui.checkbox("Copy of " + prefab.id(), newIsCopy);
        }
        String problem = PrefabFiles.problem(assetsDir(), name);
        if (problem == null && context.assets().contains(id)) {
            problem = id + " exists already";
        }
        ImGui.textDisabled(problem != null ? problem : id + "\n" + PrefabFiles.FOLDER + name + ".json");
        ImGui.beginDisabled(problem != null);
        if (ImGui.button("Create")) {
            finishChange();
            boolean copy = prefab != null && newIsCopy.get();
            JsonValue data = copy ? prefab.json() : PrefabDocument.empty(context.prefabs().version());
            Runnable create = () -> openPrefab(at(new PrefabDocument(id, data, schema()),
                    PrefabFiles.FOLDER + name + ".json", true), true);
            ImGui.closeCurrentPopup();
            if (copy && files == null) {
                create.run();   // the changes go on in the copy
            } else {
                unlessChanged(create);
            }
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    private void newMap() {
        if (ImGui.button("New map")) {
            newMapName.set("");
            newMapBase = document == null || isFile() ? null : document.asset();   // the level that is open
            ImGui.openPopup("newMap");
        }
        if (!ImGui.beginPopup("newMap")) {
            return;
        }
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(220f);
        ImGui.inputTextWithHint("##mapName", "name", newMapName);
        ImGui.setNextItemWidth(220f);
        if (ImGui.beginCombo("base", newMapBase == null ? "(none)" : newMapBase)) {
            if (ImGui.selectable("(none)", newMapBase == null)) {
                newMapBase = null;
            }
            for (String id : MapEditor.bases(context.assets())) {
                if (ImGui.selectable(id, id.equals(newMapBase))) {
                    newMapBase = id;
                }
            }
            ImGui.endCombo();
        }
        String name = newMapName.get().trim();
        String id = "map." + name;
        String problem = PrefabFiles.problem(assetsDir(), name, MapFiles.FOLDER, MapFiles.ENDING);
        if (problem == null && context.assets().contains(id)) {
            problem = id + " exists already";
        }
        String path = MapFiles.FOLDER + name + MapFiles.ENDING;
        ImGui.textDisabled(problem != null ? problem : id + "\n" + path);
        ImGui.beginDisabled(problem != null);
        if (ImGui.button("Create")) {
            ImGui.closeCurrentPopup();
            finishChange();
            JsonValue data = MapDocument.empty(newMapBase);
            unlessChanged(() -> openMap(at(new MapDocument(id, data), path, true), true));
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    private boolean isLight(int e) {
        return world.has(e, PointLight.class) || world.has(e, SpotLight.class) || world.has(e, DirectionalLight.class);
    }

    /** Runs the action now, or after the user has saved or agreed to lose the changes. */
    private void unlessChanged(Runnable action) {
        if (files != null && isFile()) {
            files.leaving(keep());
            action.run();
        } else if (!unsaved()) {
            action.run();
        } else if (isFile()) {
            ask(file().id() + " has changes that are not saved.", new Choice("Save", () -> save(action)),
                    new Choice("Lose them", action), new Choice("Keep editing", () -> { }));
        } else {
            ask("Lose " + levelHistory.changesSinceOpen()
                    + " change(s)? Blender writes glTF levels; make a map to keep objects.",
                    new Choice("Lose them", action), new Choice("Keep editing", () -> { }));
        }
    }

    private void ask(String text, Choice... answers) {
        question = text;
        choices.clear();
        choices.addAll(List.of(answers));
        askNow = true;
    }

    /** Leaves a text field in use, so that its text counts, and then runs the action. */
    private void settle(Runnable action) {
        whenSettled = action;
        settling = 2;
    }

    private void settled() {
        if (whenSettled == null) {
            return;
        }
        if (settling == 2) {
            ImGui.setWindowFocus("Editor");   // the toolbar
        }
        if (settling-- == 0) {
            Runnable action = whenSettled;
            whenSettled = null;
            finishChange();
            action.run();
        }
    }

    // ---- Camera and keys ----

    private void moveCamera() {
        boolean free = !view.pointerTaken() && question == null;
        flying = Gdx.input.isButtonPressed(Input.Buttons.RIGHT) && (flying || free);
        panning = Gdx.input.isButtonPressed(Input.Buttons.MIDDLE) && (panning || free);
        if (flying) {
            fly.look(Gdx.input.getDeltaX() * LOOK_DEGREES_PER_PIXEL, -Gdx.input.getDeltaY() * LOOK_DEGREES_PER_PIXEL);
            float metres = Math.max(4f, fly.distance * 0.75f) * context.time().unscaledDelta();
            if (shift()) {
                metres *= FAST;
            }
            fly.fly(held(Input.Keys.D, Input.Keys.A) * metres, held(Input.Keys.E, Input.Keys.Q) * metres,
                    held(Input.Keys.W, Input.Keys.S) * metres);
        } else if (panning) {
            float height = Math.max(1, Gdx.graphics.getHeight());
            fly.pan(-Gdx.input.getDeltaX() / height, Gdx.input.getDeltaY() / height, renderer.camera().fieldOfView);
        }
    }

    private static int held(int plus, int minus) {
        return (Gdx.input.isKeyPressed(plus) ? 1 : 0) - (Gdx.input.isKeyPressed(minus) ? 1 : 0);
    }

    private static boolean ctrl() {
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
    }

    private static boolean shift() {
        return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
    }

    private void undo() {
        finishChange();
        String other = history().undoBlockedBy();
        saveError = other == null ? null : "Undo the later changes in " + other + " first";
        history().undo();
    }

    private void redo() {
        finishChange();
        String other = history().redoBlockedBy();
        saveError = other == null ? null : "Redo the earlier changes in " + other + " first";
        history().redo();
    }

    private void frameSelection() {
        if (map != null) {
            all.inf();
            IntArray chosen = map.selectedEntities();
            for (int i = 0; i < chosen.size; i++) {
                all.ext(extent(chosen.get(i), box));
            }
            if (all.isValid()) {
                frame(all);
            }
            return;
        }
        int e = selected();
        if (e != World.NONE) {
            frame(extent(e, box));
        }
    }

    private void frameAll() {
        if (document == null) {
            return;
        }
        all.inf();
        IntArray shown = shown();
        for (int i = 0; i < shown.size; i++) {
            if (world.has(shown.get(i), Transform.class)) {
                all.ext(extent(shown.get(i), box));
            }
        }
        if (map != null) {
            map.extendByRoom(all);
        }
        if (all.isValid()) {
            frame(all);
        }
    }

    /** The entities of what is open, a map's base included. */
    private IntArray shown() {
        IntArray out = new IntArray();
        if (map != null) {
            world.entities(out);
        } else {
            for (int i = 0; document != null && i < document.size(); i++) {
                if (document.entity(i) != World.NONE) {
                    out.add(document.entity(i));
                }
            }
            for (int i = 0; prefab != null && i < out.size; i++) {   // grows
                world.transforms().getChildren(out.get(i), out);
            }
        }
        return out;
    }

    private void frame(BoundingBox around) {
        PerspectiveCamera camera = renderer.camera();
        fly.frame(around, camera.fieldOfView, camera.viewportWidth / Math.max(1f, camera.viewportHeight));
    }

    /** The entity's model box in the world, or a small box around its position. */
    private BoundingBox extent(int e, BoundingBox out) {
        IntArray below = new IntArray();
        world.transforms().getChildren(e, below);
        boolean any = renderer.picking().bounds(world, e, out);
        if (!any) {
            out.inf();
        }
        BoundingBox each = new BoundingBox();
        for (int i = 0; i < below.size; i++) {   // the entities of a prefab (F3-105)
            out.ext(extent(below.get(i), each));
        }
        if (!any && below.size == 0) {
            world.transforms().getWorldPosition(e, position);
            out.set(point.set(position).sub(MARKER), position.add(MARKER));
        }
        return out;
    }

    // ---- Shapes in the world ----

    private void shapes() {
        DebugOverlay debug = context.debug();
        if (grid) {
            fly.focus(point);
            int cx = Math.round(point.x);
            int cz = Math.round(point.z);
            for (int i = -GRID_LINES; i <= GRID_LINES; i++) {
                debug.line(cx + i, cz - GRID_LINES, cx + i, cz + GRID_LINES, gridColor(cx + i));
                debug.line(cx - GRID_LINES, cz + i, cx + GRID_LINES, cz + i, gridColor(cz + i));
            }
        }
        if (map != null) {
            map.shapes();
            if (map.isPlacing() && !view.pointerTaken()) {
                context.input().pointerRay(ray);
                map.movePlacing(ray, snapping != ctrl() ? moveStep[0] : 0f);
            }
        }
        IntArray shown = shown();
        for (int i = 0; i < shown.size; i++) {
            int e = shown.get(i);
            if (hasMarker(e)) {
                world.transforms().getWorldPosition(e, position);
                debug.sphere(position.x, position.y, position.z, MARKER,
                        world.has(e, SpawnPoint.class) ? SPAWN : isLight(e) ? LIGHT : OTHER);
            }
        }
    }

    private static Color gridColor(int metre) {
        return Math.floorMod(metre, 10) == 0 ? GRID_STRONG : GRID;
    }

    /** Whether a thing is shown as a marker, because it has no model to see or click. */
    private boolean hasMarker(int e) {
        return e != World.NONE && world.has(e, Transform.class) && !world.has(e, Model.class)
                && (map == null || isLight(e) || world.transforms().getParent(e) == World.NONE);
    }

    // ---- Panels and handles ----

    /** The handles, the toolbar, the Open panel and the question. Between {@code ImGui.newFrame} and its render. */
    public void draw() {
        if (!isOpen()) {
            return;
        }
        settled();
        ImGuizmo.beginFrame();
        boolean onHandle = handles();
        if (!dragging && (changing >= 0 || changingKey != null) && !ImGui.isAnyItemActive()) {
            finishChange();   // an inspector or component field was let go
        }
        ImGuiIO io = ImGui.getIO();
        if (!view.pointerTaken() && question == null) {
            if (io.getMouseWheel() != 0f) {
                fly.zoom(io.getMouseWheel());
            }
            if (!onHandle && !flying && Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
                if (map != null && map.isPlacing()) {
                    once(map::place);
                } else {
                    pick();
                }
            }
        }
        toolbar();
        openPanel();
        if (prefab != null) {
            List<String> shown = new ArrayList<>(invalid);
            String shape = document.size() == 0 ? null : shapeProblems.get(document.entity(0));
            if (shape != null) {
                shown.add(shape);   // does not keep the prefab from being saved
            }
            prefabPanel.draw(prefab, prefabTree(), prefabTree().node(part) == null ? "" : part, shown,
                    new PartChanges());
        } else if (map != null) {
            map.draw();
        }
        question();
        prefabName();
    }

    /**
     * An asset is held over the view (F3-106): shows it in the open map, on the surface under the mouse.
     *
     * @param x from the view's left edge, in pixels
     * @param y from its upper edge
     * @return why it cannot be put there, or null
     */
    public String dragOver(String id, float x, float y) {
        if (!isOpen() || map == null || question != null) {
            return "Open a map to put it there";
        }
        if (!map.canPlace(id)) {
            return "Only prefabs and models that are loaded can be put into a map";
        }
        ray.set(renderer.camera().getPickRay(x, y, 0f, 0f, view.width(), view.height()));
        map.drag(id, ray, snapping != ctrl() ? moveStep[0] : 0f);
        return null;
    }

    /** The asset held over the view was let go there ({@code down}), or has left it. */
    public void endDragOver(boolean down) {
        if (map != null) {
            finishChange();
            map.endDrag(down);
            finishChange();
        }
    }

    /** Draws the selected object's handles and applies a drag. Returns whether the mouse is on them. */
    private boolean handles() {
        int object = document == null ? -1 : document.object(selected());
        Transform t = document == null ? null : document.transform(object);
        MapDocument.Item item = map == null || map.isPlacing() ? null : map.main();
        if (item != null) {
            t = dragging ? handle : map.tree().pose(item, handle);   // a drag keeps its own exact pose
        }
        boolean child = hasChild() || prefab != null && dragging && changing < 0;
        if (child && selected() != World.NONE) {
            t = handle;
            if (!dragging) {
                HandleMath.decompose(world.transforms().getWorldMatrix(selected(), new Matrix4()), t.position,
                        t.rotation, t.scale);
            }
        } else if (prefab != null && tool == Tool.MOVE) {
            t = null;   // only a child has a place
        }
        if (t == null) {
            endDrag();
            return false;
        }
        PerspectiveCamera camera = renderer.camera();
        ImGuizmo.setOrthographic(false);
        view.beginHandles();
        ImGuizmo.setRect(view.x(), view.y(), view.width(), view.height());
        ImGuizmo.enable(!flying && question == null);
        // Only what the tool changes is read back from the matrix, so the other parts keep their exact values.
        matrix.set(t.position, t.rotation, tool == Tool.SCALE ? t.scale : scale.set(1f, 1f, 1f));
        int mode = worldAxes && tool != Tool.SCALE ? Mode.WORLD : Mode.LOCAL;
        if (snapping != ctrl()) {
            float step = tool == Tool.MOVE ? moveStep[0] : tool == Tool.ROTATE ? turnStep[0] : scaleStep[0];
            snap[0] = step;
            snap[1] = step;
            snap[2] = step;
            ImGuizmo.manipulate(camera.view.val, camera.projection.val, tool.operation, mode, matrix.val, null, snap);
        } else {
            ImGuizmo.manipulate(camera.view.val, camera.projection.val, tool.operation, mode, matrix.val);
        }
        view.endHandles();
        boolean using = ImGuizmo.isUsing();
        if (using) {
            if (!dragging) {
                finishChange();
                dragging = true;
                changing = item != null || child ? -1 : object;
                changingFrom = Pose.of(t);
            }
            HandleMath.decompose(matrix, position, rotation, scale);
            switch (tool) {
                case MOVE -> t.position.set(position);
                case ROTATE -> {
                    if (snapping != ctrl()) {
                        HandleMath.snapTurn(changingFrom.rotation(), rotation, turnStep[0]);
                    }
                    t.rotation.set(rotation);
                }
                case SCALE -> t.scale.set(Math.copySign(scale.x, t.scale.x), Math.copySign(scale.y, t.scale.y),
                        Math.copySign(scale.z, t.scale.z));
            }
            t.skipInterpolation();
            if (item != null) {
                List<Integer> numbers = map.selection();
                Pose from = changingFrom;
                changeMap("drag",
                        (tool == Tool.MOVE ? "Move " : tool == Tool.ROTATE ? "Rotate " : "Scale ") + map.what(),
                        state -> MapDocument.transformed(state, numbers, from, handle));
            } else if (child) {
                PrefabTree tree = prefabTree();
                String path = part;
                String key = tool == Tool.MOVE ? "position" : tool == Tool.ROTATE ? "rotation" : "scale";
                Matrix4 to = new Matrix4(t.position, t.rotation, t.scale);
                changePrefab("drag", (tool == Tool.MOVE ? "Move " : tool == Tool.ROTATE ? "Rotate " : "Scale ") + path,
                        root -> tree.changed(root).placed(path, to, Set.of(key)));
            }
        } else {
            endDrag();
        }
        return using || ImGuizmo.isOver();
    }

    private void endDrag() {
        if (dragging) {
            dragging = false;
            finishChange();
        }
    }

    /** Records the change being made as one edit, if it changed anything. */
    private void finishChange() {
        if (changingKey != null) {
            file().endStep();
            changingKey = null;
        }
        if (changing < 0) {
            return;
        }
        Transform t = document == null ? null : document.transform(changing);
        if (t != null) {
            Pose now = Pose.of(t);
            if (!now.equals(changingFrom) && prefab != null) {
                poseToData(now);
            } else if (!now.equals(changingFrom)) {
                levelHistory.record(new TransformEdit(document, changing, changingFrom, now));
            }
        }
        changing = -1;
        changingFrom = null;
    }

    /** Before the inspector draws an object's {@code Transform}: its pose, to notice and undo typed changes. */
    public Object beforeInspector(Transform t) {
        return Pose.of(t);
    }

    /** After the inspector drew it, with what {@link #beforeInspector} returned. */
    public void afterInspector(int entity, Transform t, Object before) {
        if (document == null || dragging || before.equals(Pose.of(t))) {
            return;
        }
        t.skipInterpolation();
        int object = document.object(entity);
        if (changing != object) {
            finishChange();
            changing = object;
            changingFrom = (Pose) before;
        }
    }

    private void pick() {
        context.input().pointerRay(ray);
        boolean any = map == null ? renderer.picking().pick(world, ray, hit)
                : renderer.picking().pick(world, ray, e -> map.number(e) >= 0, hit);   // not the base
        int found = any ? hit.entity : World.NONE;
        float nearest = found == World.NONE ? Float.MAX_VALUE : hit.distance;
        IntArray shown = shown();
        for (int i = 0; i < shown.size; i++) {
            int e = shown.get(i);
            if (!hasMarker(e) || map != null && map.number(e) < 0) {
                continue;
            }
            world.transforms().getWorldPosition(e, position);
            if (Intersector.intersectRaySphere(ray, position, MARKER, point)) {
                float distance = point.dst(ray.origin);
                if (distance < nearest) {
                    nearest = distance;
                    found = e;
                }
            }
        }
        if (map == null) {
            select.accept(found);
            return;
        }
        int number = map.number(found);
        boolean also = shift();
        if (also && number < 0) {
            return;
        }
        if (ImGui.getIO().getWantTextInput()) {
            settle(() -> map.select(number, also));   // the text being typed still belongs to the old selection
        } else {
            map.select(number, also);
        }
    }

    private int selected() {
        int e = selection.getAsInt();
        return world != null && world.isAlive(e) ? e : World.NONE;
    }

    private void toolbar() {
        ImGui.setNextWindowPos(view.x() + view.width() / 2f, view.y() + view.toolbarOffset(),
                ImGuiCond.Always, 0.5f, 0f);
        if (ImGui.begin("Editor", ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings)) {
            if (files == null) {
                toolButtons();
            }
            step("m", moveStep, 0.05f, 10f, "%.2f");
            step("deg", turnStep, 1f, 90f, "%.0f");
            step("scale", scaleStep, 0.01f, 1f, "%.2f");
            if (files == null) {
                if (ImGui.checkbox("Grid (G)", grid)) {
                    grid = !grid;
                }
                ImGui.sameLine();
                if (ImGui.checkbox("Post effects", postEffects)) {
                    postEffects = !postEffects;
                    usePostEffects(postEffects);
                }
                historyButton("Undo", history().undoLabel(), this::undo);
                ImGui.sameLine();
                historyButton("Redo", history().redoLabel(), this::redo);
                ImGui.sameLine();
            }
            if (!isFile()) {
                ImGui.textDisabled(levelHistory.changesSinceOpen() + " change(s); only maps and prefabs can be saved");
            } else {
                if (files == null) {
                    saveButton();
                }
                saveState();
            }
            if (changedOnDisk && document != null) {
                ImGui.textColored(1f, 0.8f, 0.3f, 1f, "Changed on disk");
                ImGui.sameLine();
                if (ImGui.button(isFile() ? "Choose..." : "Reopen")) {
                    String asset = document.asset();
                    if (isFile()) {
                        askAboutOutside(true);
                    } else {
                        unlessChanged(() -> open(asset, false));
                    }
                }
            }
        }
        ImGui.end();
    }

    private void toolButtons() {
        if (ImGui.button("Back to game (F2)")) {
            requestClose();
        }
        for (Tool each : Tool.values()) {
            ImGui.sameLine();
            ImGui.beginDisabled(prefab != null && each == Tool.MOVE && !hasChild());   // a prefab has no position
            if (ImGui.radioButton(each.label, tool == each)) {
                tool = each;
            }
            ImGui.endDisabled();
        }
        ImGui.sameLine();
        if (ImGui.button(worldAxes ? "World axes (X)" : "Local axes (X)")) {
            worldAxes = !worldAxes;
        }
        if (ImGui.checkbox("Snap (Ctrl)", snapping)) {
            snapping = !snapping;
        }
        ImGui.sameLine();
    }

    private void saveButton() {
        String reason = cannotSave();
        ImGui.beginDisabled(reason != null || !unsaved());
        if (ImGui.button("Save (Ctrl+S)")) {
            save(null);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.checkbox("Shapes (C)", shapes)) {
            shapes = !shapes;
        }
        if (map != null) {
            String why = cannotPlay();
            ImGui.sameLine();
            ImGui.beginDisabled(why != null || playIn >= 0f);
            if (ImGui.button(playIn >= 0f ? "Starting..." : "Play (F5)")) {
                settle(this::play);
            }
            ImGui.endDisabled();
        }
    }

    /** Whether the file is saved, or why it cannot be saved or played. */
    private void saveState() {
        String reason = cannotSave();
        String why = map == null ? null : cannotPlay();
        if (why != null) {
            if (files == null) {
                ImGui.sameLine();
            }
            ImGui.textDisabled(why);
        }
        if (saveError != null || reason != null) {
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, saveError != null ? saveError : reason);
        } else {
            ImGui.textDisabled(unsaved() ? isFile() && file().isNew ? "New, not saved yet" : "Not saved"
                    : saved != null ? saved : "No changes");
        }
    }

    private static void step(String label, float[] value, float least, float most, String format) {
        ImGui.setNextItemWidth(4.6f * ImGui.getFontSize());
        if (ImGui.dragFloat(label, value, least, least, most, format)) {
            value[0] = Math.max(least, Math.min(most, value[0]));   // typed values are not limited by ImGui
        }
        ImGui.sameLine();
    }

    private static void historyButton(String name, String label, Runnable action) {
        ImGui.beginDisabled(label == null);
        if (ImGui.button((label == null ? name : name + ": " + label) + "###" + name)) {
            action.run();
        }
        ImGui.endDisabled();
    }

    private void openPanel() {
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() - 290f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(280f, 420f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Open")) {
            ImGui.text(document == null ? "Choose a map, room, model or prefab" : "Open: " + document.asset());
            if (error != null) {
                ImGui.textColored(1f, 0.4f, 0.4f, 1f, "Error:");
                ImGui.textWrapped(error);
            }
            if (!problems.isEmpty() && ImGui.collapsingHeader(problems.size() + " problem(s)###problems")) {
                for (String problem : problems) {
                    ImGui.textWrapped(problem);
                }
            }
            newPrefab();
            ImGui.sameLine();
            newMap();
            ImGui.inputTextWithHint("##openFilter", "filter", filter);
            String wanted = filter.get().trim().toLowerCase(Locale.ROOT);
            if (ImGui.beginChild("openList")) {
                Assets assets = context.assets();
                for (String id : assets.ids()) {
                    if (!"model".equals(assets.type(id)) && !isPrefab(assets, id) && !isMap(assets, id)
                            || !id.toLowerCase(Locale.ROOT).contains(wanted)) {
                        continue;
                    }
                    ImGui.beginDisabled(!assets.isLoaded(id));
                    if (ImGui.selectable(id, document != null && document.asset().equals(id))) {
                        if (files != null) {
                            files.open(id);
                        } else {
                            finishChange();
                            unlessChanged(() -> open(id, true));
                        }
                    }
                    ImGui.endDisabled();
                }
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    /** Whether an ID is a prefab. Games list prefabs as {@code json} too, so those are told by what is in the file. */
    static boolean isPrefab(Assets assets, String id) {
        String type = assets.type(id);
        if ("prefab".equals(type)) {
            return true;
        }
        if (!"json".equals(type) || !assets.isLoaded(id)) {
            return false;
        }
        JsonValue json = assets.get(id, JsonValue.class);
        JsonValue components = json.isObject() ? json.get("components") : null;
        return components != null && components.isObject();
    }

    /** Whether an ID is a map (F3-057). */
    static boolean isMap(Assets assets, String id) {
        return "json".equals(assets.type(id)) && assets.isLoaded(id)
                && MapDocument.isMap(assets.get(id, JsonValue.class));
    }

    /** Asks, when something waits for an answer. */
    private void question() {
        if (question == null) {
            return;
        }
        if (askNow) {
            ImGui.openPopup(QUESTION);
            askNow = false;
        }
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() / 2f,
                ImGuiCond.Always, 0.5f, 0.5f);
        if (!ImGui.beginPopupModal(QUESTION, new ImBoolean(true), ImGuiWindowFlags.AlwaysAutoResize)) {
            question = null;   // closed with its cross
            return;
        }
        ImGui.text(question);
        Runnable action = null;
        for (int i = 0; i < choices.size(); i++) {
            if (i > 0) {
                ImGui.sameLine();
            }
            if (ImGui.button(choices.get(i).label())) {
                action = choices.get(i).action();
            }
        }
        if (action != null) {
            question = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
        if (action != null) {
            action.run();
        }
    }

    /** Switches the game's post effects off, or those it switched off on again. */
    private void usePostEffects(boolean on) {
        if (on) {
            switchedOff.forEach(effect -> effect.enabled = true);
            switchedOff.clear();
            return;
        }
        PostEffects chain = renderer.postEffects();
        for (int i = 0; i < chain.size(); i++) {
            PostEffect effect = chain.get(i);
            if (effect.enabled) {
                effect.enabled = false;
                switchedOff.add(effect);
            }
        }
    }
}
