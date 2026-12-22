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
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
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
        MOVE("Move (W)", Operation.TRANSLATE),
        ROTATE("Rotate (E)", Operation.ROTATE_X | Operation.ROTATE_Y | Operation.ROTATE_Z),
        SCALE("Scale (R)", Operation.SCALE);

        final String label;
        final int operation;

        Tool(String label, int operation) {
            this.label = label;
            this.operation = operation;
        }
    }

    private static final Log LOG = Log.get("editor");
    private static final int UNDO_STEPS = 200;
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

    private final EngineContext context;
    private final Renderer renderer;   // null on headless backends
    private final IntSupplier selection;
    private final IntConsumer select;
    private final GameProject project;   // null: the game says nothing about itself
    private final ViewArea view;

    private EditorScene scene;   // not null from tryOpen() until the scene has exited
    private World world;         // not null while the scene runs
    private EditDocument document;

    // The open prefab (F3-056); null while a level or model is open.
    private PrefabDocument prefab;
    // The open map (F3-058); null while something else is open. It stays while the game runs, with its undo steps.
    private MapEditor map;
    private MapDocument.State changingMap;   // the map before the change being made
    private boolean mapAssetsChanged;        // its base or a prefab was changed on disk
    private float playIn = -1f;              // waiting for the game to take over the saved map
    // The open prefab's or map's file.
    private String filePath;      // relative to the assets folder
    private boolean fileIsNew;    // its file or its manifest entry is not written yet
    private String fileOnDisk;    // the file's text when opened or saved; null when there was none
    private int previewRevision;
    private PrefabLibrary previews;
    private Schema schema;
    private PrefabPanel prefabPanel;
    private final List<String> invalid = new ArrayList<>();   // why the preview could not follow the last change
    private boolean shapes = true;
    /** By entity, why a component's shape cannot be drawn (F3-062); the dev tools fill it each frame. */
    private final IntMap<String> shapeProblems = new IntMap<>();
    private String saved;           // the toolbar's message about the last save
    private String saveError;
    private EditHistory history = new EditHistory(UNDO_STEPS);
    private final List<String> problems = new ArrayList<>();
    private String error;
    private boolean changedOnDisk;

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
    // The same for a prefab's data: which field, and the data before.
    private String changingKey;
    private String changingLabel;
    private JsonValue changingData;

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
     */
    public Editor(EngineContext context, Renderer renderer, IntSupplier selection, IntConsumer select,
            GameProject project, ViewArea view) {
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
            settle(() -> unlessChanged(() -> context.scenes().pop()));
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
     * What is open now, to give to the editor of the game loaded next or to save. The map's undo steps are shared, not
     * copied: only one editor may go on with them. Test moves in a glTF level are not kept.
     */
    public KeptFile keep() {
        endDrag();
        finishChange();
        KeptFile kept = new KeptFile();
        kept.editing = isOpen();
        kept.fly.set(fly);
        if (!isFile()) {
            return kept;
        }
        kept.id = fileId();
        kept.path = filePath;
        kept.isNew = fileIsNew;
        kept.manifest = context.config().assetManifest;
        kept.onDisk = fileOnDisk;
        if (map != null) {
            kept.map = map.document();
            kept.history = history;
            kept.selected = List.copyOf(map.selection());
        } else {
            kept.prefab = prefab.json();
            kept.prefabChanged = history.unsaved();
        }
        return kept;
    }

    /** Goes on with what {@link #keep} returned; for an editor that has not been opened yet. */
    public void restore(KeptFile kept) {
        if (scene != null || isFile()) {
            throw new IllegalStateException("The editor is in use already");
        }
        fly.set(kept.fly);
        if (kept.map != null) {
            map = new MapEditor(context, renderer, previews(), schema(), kept.map, roomCell(), shapeProblems,
                    this::changeMap, project);
            history = kept.history;
            filePath = kept.path;
            fileIsNew = kept.isNew;
            fileOnDisk = kept.onDisk;
        }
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
        if (kept == null) {
            return;
        }
        if (kept.map != null) {
            for (int number : kept.selected) {
                map.select(number, true);
            }
        } else if (kept.prefab != null) {
            try {
                JsonValue before = kept.isNew || !kept.prefabChanged ? kept.prefab : previews().data(kept.id);
                openPrefab(kept.id, kept.path, before, kept.isNew, false);
                if (kept.prefabChanged && !kept.isNew) {
                    history.run(prefab.edit(kept.prefab, "Changes from before the reload"));
                }
                fileOnDisk = kept.onDisk;
            } catch (RuntimeException e) {
                LOG.error("Cannot open " + kept.id + " again", e);
                error = "Cannot open " + kept.id + " again: " + e.getMessage();
            }
        }
    }

    /** For the scripted checks: opens a map and duplicates its first object, one undo step. */
    public void openForCheck(String id) {
        open(id, true);
        map.select(map.document().state().items().get(0).number(), false);
        once(map::duplicateSelection);
    }

    /** For the scripted checks: takes every change back, so that nothing is saved, and plays the map. */
    public void playForCheck() {
        while (history.undo()) {
            continue;
        }
        play();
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
            changedOnDisk = !Objects.equals(readFile(), fileOnDisk);
        }
        restoreInWorld();
    }

    void exited() {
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
        document = null;
        if (map != null && !unsaved()) {
            map.leave();   // it opens again with the editor
        } else {
            history = new EditHistory(UNDO_STEPS);   // not cleared: a KeptFile may hold the old one (F3-102)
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
        changingMap = null;
        changingKey = null;
        dragging = false;
        flying = false;
        panning = false;
        changedOnDisk = false;
        world = null;
        scene = null;
    }

    /** Once per frame before the world is drawn: keys, the camera, the grid and the markers. */
    void update() {
        if (changedOnDisk && document != null && changing < 0 && changingKey == null && !unsaved()) {
            open(document.asset(), false);
        }
        moveCamera();
        if (question == null) {
            if (isFile() && ctrl() && Gdx.input.isKeyJustPressed(Input.Keys.S)) {   // also while typing
                settle(() -> save(null));
            } else if (map != null && Gdx.input.isKeyJustPressed(Input.Keys.F5)) {
                settle(this::play);
            } else if (!view.keyboardTaken()) {
                keys();
            }
        }
        followPrefab();
        followMap();
        fly.applyTo(renderer.camera());
        shapes();
        waitToPlay();
    }

    void assetReloaded(AssetReloaded event) {
        if (document == null) {
            return;
        }
        if (prefab != null) {
            changedOnDisk |= event.id().equals(prefab.id()) && !Objects.equals(readFile(), fileOnDisk);
        } else if (map != null) {
            if (event.id().equals(map.document().id())) {
                changedOnDisk |= !Objects.equals(readFile(), fileOnDisk);
            } else {
                mapAssetsChanged = true;
            }
        } else if (event.id().equals(document.asset()) || isPrefab(context.assets(), event.id())) {
            changedOnDisk = true;   // a level shows its prefabs too
        }
    }

    // ---- Opening ----

    /** Opens a model or prefab asset; on failure what was open stays. */
    private void open(String asset, boolean frame) {
        if (!"model".equals(context.assets().type(asset))) {
            changedOnDisk = false;
            try {
                if (isMap(context.assets(), asset)) {
                    openMap(asset, context.assets().path(asset), context.assets().get(asset, JsonValue.class), false,
                            frame);
                    return;
                }
                openPrefab(asset, context.assets().path(asset), previews().data(asset), false, frame);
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
        history.clear();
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

    private void openPrefab(String id, String path, JsonValue data, boolean isNew, boolean frame) {
        PrefabDocument next = new PrefabDocument(id, data, schema());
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
        filePath = path;
        fileIsNew = isNew;
        fileOnDisk = isNew ? null : readFile();
        history.clear();
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
        if (tool == Tool.MOVE) {
            tool = Tool.ROTATE;   // a prefab has no position
        }
        previewRevision = prefab.revision() - 1;
        followPrefab();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + id + (isNew ? " (new)" : ""));
    }

    private Schema schema() {
        if (schema == null) {
            schema = new Schema(context.prefabs().registry());
            prefabPanel = new PrefabPanel(context.assets(), schema, new FitWords(context.prefabs().registry()),
                    this::changePrefab);
        }
        return schema;
    }

    /** Closes the open prefab or map. */
    private void closeFile() {
        if (map != null) {
            map.leave();
            map = null;
        }
        changingMap = null;
        prefab = null;
        filePath = null;
        fileIsNew = false;
        fileOnDisk = null;
        invalid.clear();
        changingKey = null;
        changingData = null;
        saved = null;
        saveError = null;
    }

    /** Spawns the preview again when the data has changed; the last good one stays when it is invalid. */
    private void followPrefab() {
        if (prefab == null || previewRevision == prefab.revision()) {
            return;
        }
        previewRevision = prefab.revision();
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
            select.accept(entity);
            return;
        }
        int old = document.entity(0);
        boolean wasSelected = old != World.NONE && old == selected();
        document.replace(0, entity);
        if (old != World.NONE) {
            world.destroy(old);
        }
        if (wasSelected) {
            select.accept(entity);
        }
    }

    private void changePrefab(String key, String label, UnaryOperator<JsonValue> change) {
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            changingLabel = label;
            changingData = prefab.json();
        }
        prefab.show(change.apply(changingData));
    }

    // ---- Maps (F3-058) ----

    private void openMap(String id, String path, JsonValue data, boolean isNew, boolean frame) {
        MapDocument next = new MapDocument(id, data);
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, id);   // the map keeps its objects itself
        map = new MapEditor(context, renderer, previews(), schema(), next, roomCell(),
                shapeProblems, this::changeMap, project);
        map.enter(world);
        filePath = path;
        fileIsNew = isNew;
        fileOnDisk = isNew ? null : readFile();
        history.clear();
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + id + (isNew ? " (new)" : "") + " (" + next.state().items().size() + " objects)");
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
            changingLabel = label;
            changingMap = map.document().state();
        }
        map.document().show(map.snapped(changingMap, change.apply(changingMap)));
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
            saveError = "The game did not take over " + filePath + "; is hot reload on?";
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
        history.run(prefab.edit(after, what + prefab.id()));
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

    /** The open prefab's or map's ID. */
    private String fileId() {
        return map != null ? map.document().id() : prefab.id();
    }

    /** The open file's text now; null when there is none or it cannot be read. */
    private String readFile() {
        Path dir = assetsDir();
        try {
            return dir == null ? null : PrefabFiles.read(dir, filePath);
        } catch (IOException e) {
            return null;
        }
    }

    /** Whether leaving now would lose something. */
    private boolean unsaved() {
        return history.unsaved() || fileIsNew;
    }

    /** Saves the prefab or map, after asking when its file was changed by something else; then runs {@code next}. */
    private void save(Runnable next) {
        finishChange();
        followPrefab();
        if (!isFile() || cannotSave() != null) {
            return;   // the toolbar says why
        }
        if (Objects.equals(readFile(), fileOnDisk)) {
            write(next);
        } else {
            ask(filePath + " was changed on disk since you opened it. Overwrite it?",
                    new Choice("Overwrite", () -> write(next)), new Choice("Cancel", () -> { }));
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
        Path dir = assetsDir();
        saved = null;
        saveError = null;
        try {
            fileOnDisk = PrefabFiles.save(dir, filePath,
                    map != null ? MapFiles.text(map.document().json()) : PrefabFiles.text(prefab.json()));
            if (fileIsNew) {
                PrefabFiles.addToManifest(dir, context.config().assetManifest, fileId(), filePath,
                        map != null ? "json" : "prefab");
                fileIsNew = false;
            }
        } catch (IOException | RuntimeException e) {
            LOG.error("Cannot save " + fileId(), e);
            saveError = "Not saved: " + e;
            return;
        }
        history.markSaved();
        changedOnDisk = false;
        saved = "Saved " + filePath;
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
            Runnable create = () -> openPrefab(id, PrefabFiles.FOLDER + name + ".json", data, true, true);
            ImGui.closeCurrentPopup();
            if (copy) {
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
            unlessChanged(() -> openMap(id, path, data, true, true));
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    private boolean isLight(int e) {
        return world.has(e, PointLight.class) || world.has(e, SpotLight.class) || world.has(e, DirectionalLight.class);
    }

    /** Runs the action now, or after the user has saved or agreed to lose the changes. */
    private void unlessChanged(Runnable action) {
        if (!unsaved()) {
            action.run();
        } else if (isFile()) {
            ask(fileId() + " has changes that are not saved.", new Choice("Save", () -> save(action)),
                    new Choice("Lose them", action), new Choice("Keep editing", () -> { }));
        } else {
            ask("Lose " + history.changesSinceOpen()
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

    private void keys() {
        if (dragging) {
            return;   // changing the tool or undoing in a drag would mix two changes
        }
        if (ctrl()) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.Y) || shift() && Gdx.input.isKeyJustPressed(Input.Keys.Z)) {
                redo();
            } else if (Gdx.input.isKeyJustPressed(Input.Keys.Z)) {
                undo();
            } else if (map != null && Gdx.input.isKeyJustPressed(Input.Keys.D)) {
                once(map::duplicateSelection);
            } else if (map != null && Gdx.input.isKeyJustPressed(Input.Keys.A)) {
                map.selectAll();
            }
            return;
        }
        if (map != null && Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            map.stopPlacing();
        } else if (map != null && (Gdx.input.isKeyJustPressed(Input.Keys.FORWARD_DEL)
                || Gdx.input.isKeyJustPressed(Input.Keys.DEL))) {   // Delete and Backspace
            once(map::deleteSelection);
        }
        if (flying) {
            return;   // W and E fly now
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.W)) {
            tool = prefab == null ? Tool.MOVE : tool;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.E)) {
            tool = Tool.ROTATE;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            tool = Tool.SCALE;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.X)) {
            worldAxes = !worldAxes;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.G)) {
            grid = !grid;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.C)) {
            shapes = !shapes;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.F)) {
            frameSelection();
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.HOME)) {
            frameAll();
        }
    }

    private void undo() {
        finishChange();
        history.undo();
    }

    private void redo() {
        finishChange();
        history.redo();
    }

    private void frameSelection() {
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
        }
        return out;
    }

    private void frame(BoundingBox around) {
        PerspectiveCamera camera = renderer.camera();
        fly.frame(around, camera.fieldOfView, camera.viewportWidth / Math.max(1f, camera.viewportHeight));
    }

    /** The entity's model box in the world, or a small box around its position. */
    private BoundingBox extent(int e, BoundingBox out) {
        if (!renderer.picking().bounds(world, e, out)) {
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
        return e != World.NONE && world.has(e, Transform.class) && !world.has(e, Model.class);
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
            prefabPanel.draw(prefab, shown);
        } else if (map != null) {
            map.draw();
        }
        question();
    }

    /** Draws the selected object's handles and applies a drag. Returns whether the mouse is on them. */
    private boolean handles() {
        int object = document == null ? -1 : document.object(selected());
        Transform t = document == null ? null : document.transform(object);
        MapDocument.Item item = map == null || map.isPlacing() ? null : map.main();
        if (item != null) {
            t = dragging ? handle : item.pose(handle);   // a drag keeps its own exact pose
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
                changing = item != null ? -1 : object;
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
        if (changingMap != null) {
            MapDocument.State after = map.document().state();
            if (after != changingMap) {
                history.record(map.document().edit(changingMap, after, changingLabel));
            }
            changingMap = null;
            changingKey = null;
        } else if (changingKey != null) {
            JsonValue after = prefab.json();
            if (!PrefabDocument.same(changingData, after)) {
                history.record(prefab.edit(changingData, after, changingLabel));
            }
            changingKey = null;
            changingData = null;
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
                history.record(new TransformEdit(document, changing, changingFrom, now));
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
                | ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoDocking)) {
            if (ImGui.button("Back to game (F2)")) {
                requestClose();
            }
            for (Tool each : Tool.values()) {
                ImGui.sameLine();
                ImGui.beginDisabled(prefab != null && each == Tool.MOVE);   // a prefab has no position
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
            step("m", moveStep, 0.05f, 10f, "%.2f");
            step("deg", turnStep, 1f, 90f, "%.0f");
            step("scale", scaleStep, 0.01f, 1f, "%.2f");
            ImGui.sameLine();
            if (ImGui.checkbox("Grid (G)", grid)) {
                grid = !grid;
            }
            ImGui.sameLine();
            if (ImGui.checkbox("Post effects", postEffects)) {
                postEffects = !postEffects;
                usePostEffects(postEffects);
            }
            historyButton("Undo", history.undoLabel(), this::undo);
            ImGui.sameLine();
            historyButton("Redo", history.redoLabel(), this::redo);
            ImGui.sameLine();
            if (!isFile()) {
                ImGui.textDisabled(history.changesSinceOpen() + " change(s); only maps and prefabs can be saved");
            } else {
                saveButton();
            }
            if (changedOnDisk && document != null) {
                ImGui.textColored(1f, 0.8f, 0.3f, 1f, "Changed on disk");
                ImGui.sameLine();
                if (ImGui.button("Reopen")) {
                    String asset = document.asset();
                    unlessChanged(() -> open(asset, false));
                }
            }
        }
        ImGui.end();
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
            if (why != null) {
                ImGui.sameLine();
                ImGui.textDisabled(why);
            }
        }
        if (saveError != null || reason != null) {
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, saveError != null ? saveError : reason);
        } else {
            ImGui.textDisabled(unsaved() ? fileIsNew ? "New, not saved yet" : "Not saved"
                    : saved != null ? saved : "No changes");
        }
    }

    private static void step(String label, float[] value, float least, float most, String format) {
        ImGui.sameLine();
        ImGui.setNextItemWidth(60f);
        if (ImGui.dragFloat(label, value, least, least, most, format)) {
            value[0] = Math.max(least, Math.min(most, value[0]));   // typed values are not limited by ImGui
        }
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
                        finishChange();
                        unlessChanged(() -> open(id, true));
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
