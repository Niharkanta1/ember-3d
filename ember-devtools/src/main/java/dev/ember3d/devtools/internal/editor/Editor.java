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
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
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
 * levels cannot be saved yet. Render thread only; desktop dev builds only, so allocation is fine here.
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

    private EditorScene scene;   // not null from tryOpen() until the scene has exited
    private World world;         // not null while the scene runs
    private EditDocument document;

    // The open prefab (F3-056); null while a level or model is open.
    private PrefabDocument prefab;
    private String prefabPath;      // relative to the assets folder
    private boolean prefabIsNew;    // its file or its manifest entry is not written yet
    private String prefabOnDisk;    // the file's text when opened or saved; null when there was none
    private int previewRevision;
    private PrefabLibrary previews;
    private Schema schema;
    private PrefabPanel prefabPanel;
    private final List<String> invalid = new ArrayList<>();   // why the preview could not follow the last change
    private boolean colliders = true;
    private String saved;           // the toolbar's message about the last save
    private String saveError;
    private final EditHistory history = new EditHistory(UNDO_STEPS);
    private final List<String> problems = new ArrayList<>();
    private String error;
    private boolean changedOnDisk;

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
     */
    public Editor(EngineContext context, Renderer renderer, IntSupplier selection, IntConsumer select) {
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

    /** Whether the dev tools should draw colliders for the open prefab. */
    public boolean showsColliders() {
        return editsPrefab() && colliders;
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
        gameOverlay = context.debug().isVisible();
        context.debug().setVisible(true);   // the grid, the markers and the selection are debug shapes
        usePostEffects(postEffects);
        fly.applyTo(camera);
    }

    void exited() {
        PerspectiveCamera camera = renderer.camera();
        camera.position.set(gamePosition);
        camera.direction.set(gameDirection);
        camera.up.set(gameUp);
        camera.fieldOfView = gameFieldOfView;
        camera.near = gameNear;
        camera.far = gameFar;
        context.debug().setVisible(gameOverlay);
        usePostEffects(true);
        select.accept(World.NONE);
        context.input().releaseAll();   // keys held in the editor must not act in the game
        history.clear();
        problems.clear();
        document = null;
        closePrefab();
        previews = null;
        question = null;
        choices.clear();
        whenSettled = null;
        error = null;
        changing = -1;
        changingFrom = null;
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
        ImGuiIO io = ImGui.getIO();
        moveCamera(io);
        if (question == null) {
            if (prefab != null && ctrl() && Gdx.input.isKeyJustPressed(Input.Keys.S)) {   // also while typing
                settle(() -> save(null));
            } else if (!io.getWantCaptureKeyboard()) {
                keys();
            }
        }
        followPrefab();
        fly.applyTo(renderer.camera());
        shapes();
    }

    void assetReloaded(AssetReloaded event) {
        if (document == null) {
            return;
        }
        if (prefab != null) {
            changedOnDisk |= event.id().equals(prefab.id()) && !Objects.equals(readPrefab(), prefabOnDisk);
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
        closePrefab();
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
        if (schema == null) {
            schema = new Schema(context.prefabs().registry());
            prefabPanel = new PrefabPanel(context.assets(), schema, this::changePrefab);
        }
        PrefabDocument next = new PrefabDocument(id, data, schema);
        if (next.components() == null || !next.components().isObject()) {
            throw new IllegalArgumentException("it has no \"components\" object");
        }
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closePrefab();
        document = new EditDocument(world, id);
        prefab = next;
        prefabPath = path;
        prefabIsNew = isNew;
        prefabOnDisk = isNew ? null : readPrefab();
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

    private void closePrefab() {
        prefab = null;
        prefabPath = null;
        prefabIsNew = false;
        prefabOnDisk = null;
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

    /** The prefab file's text now; null when there is none or it cannot be read. */
    private String readPrefab() {
        Path dir = assetsDir();
        try {
            return dir == null ? null : PrefabFiles.read(dir, prefabPath);
        } catch (IOException e) {
            return null;
        }
    }

    /** Whether leaving now would lose something. */
    private boolean unsaved() {
        return history.unsaved() || prefabIsNew;
    }

    /** Saves the prefab, after asking when its file was changed by something else; then runs {@code next}. */
    private void save(Runnable next) {
        finishChange();
        followPrefab();
        if (prefab == null || cannotSave() != null) {
            return;   // the toolbar says why
        }
        if (Objects.equals(readPrefab(), prefabOnDisk)) {
            write(next);
        } else {
            ask(prefabPath + " was changed on disk since you opened it. Overwrite it?",
                    new Choice("Overwrite", () -> write(next)), new Choice("Cancel", () -> { }));
        }
    }

    /** Why the open prefab cannot be saved now, or null. */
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
            prefabOnDisk = PrefabFiles.save(dir, prefabPath, prefab.json());
            if (prefabIsNew) {
                PrefabFiles.addToManifest(dir, context.config().assetManifest, prefab.id(), prefabPath);
                prefabIsNew = false;
            }
        } catch (IOException | RuntimeException e) {
            LOG.error("Cannot save " + prefab.id(), e);
            saveError = "Not saved: " + e;
            return;
        }
        history.markSaved();
        changedOnDisk = false;
        saved = "Saved " + prefabPath;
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

    private boolean isLight(int e) {
        return world.has(e, PointLight.class) || world.has(e, SpotLight.class) || world.has(e, DirectionalLight.class);
    }

    /** Runs the action now, or after the user has saved or agreed to lose the changes. */
    private void unlessChanged(Runnable action) {
        if (!unsaved()) {
            action.run();
        } else if (prefab != null) {
            ask(prefab.id() + " has changes that are not saved.", new Choice("Save", () -> save(action)),
                    new Choice("Lose them", action), new Choice("Keep editing", () -> { }));
        } else {
            ask("Lose " + history.changesSinceOpen() + " change(s)? Levels cannot be saved yet.",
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

    private void moveCamera(ImGuiIO io) {
        boolean free = !io.getWantCaptureMouse() && question == null;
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
            }
            return;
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
            colliders = !colliders;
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
        for (int i = 0; i < document.size(); i++) {
            int e = document.entity(i);
            if (e != World.NONE) {
                all.ext(extent(e, box));
            }
        }
        if (all.isValid()) {
            frame(all);
        }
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
        for (int i = 0; document != null && i < document.size(); i++) {
            int e = document.entity(i);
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
        if (!io.getWantCaptureMouse() && question == null) {
            if (io.getMouseWheel() != 0f) {
                fly.zoom(io.getMouseWheel());
            }
            if (!onHandle && !flying && Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
                pick();
            }
        }
        toolbar();
        openPanel();
        if (prefab != null) {
            prefabPanel.draw(prefab, invalid);
        }
        question();
    }

    /** Draws the selected object's handles and applies a drag. Returns whether the mouse is on them. */
    private boolean handles() {
        int object = document == null ? -1 : document.object(selected());
        Transform t = document == null ? null : document.transform(object);
        if (t == null) {
            endDrag();
            return false;
        }
        PerspectiveCamera camera = renderer.camera();
        ImGuizmo.setOrthographic(false);
        ImGuizmo.setDrawList(ImGui.getBackgroundDrawList());
        ImGuizmo.setRect(0f, 0f, ImGui.getIO().getDisplaySizeX(), ImGui.getIO().getDisplaySizeY());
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
        boolean using = ImGuizmo.isUsing();
        if (using) {
            if (!dragging) {
                finishChange();
                dragging = true;
                changing = object;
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
        int found = renderer.picking().pick(world, ray, hit) ? hit.entity : World.NONE;
        float nearest = found == World.NONE ? Float.MAX_VALUE : hit.distance;
        for (int i = 0; document != null && i < document.size(); i++) {
            int e = document.entity(i);
            if (!hasMarker(e)) {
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
        select.accept(found);
    }

    private int selected() {
        int e = selection.getAsInt();
        return world != null && world.isAlive(e) ? e : World.NONE;
    }

    private void toolbar() {
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, 30f, ImGuiCond.Always, 0.5f, 0f);
        if (ImGui.begin("Editor", ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoTitleBar)) {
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
            if (prefab == null) {
                ImGui.textDisabled(history.changesSinceOpen() + " change(s); levels cannot be saved yet");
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
        if (ImGui.checkbox("Collider (C)", colliders)) {
            colliders = !colliders;
        }
        if (saveError != null || reason != null) {
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, saveError != null ? saveError : reason);
        } else {
            ImGui.textDisabled(unsaved() ? prefabIsNew ? "New, not saved yet" : "Not saved"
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
            ImGui.text(document == null ? "Choose a room, model or prefab" : "Open: " + document.asset());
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
            ImGui.inputTextWithHint("##openFilter", "filter", filter);
            String wanted = filter.get().trim().toLowerCase(Locale.ROOT);
            if (ImGui.beginChild("openList")) {
                Assets assets = context.assets();
                for (String id : assets.ids()) {
                    if (!"model".equals(assets.type(id)) && !isPrefab(assets, id)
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
