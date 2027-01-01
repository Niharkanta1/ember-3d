package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntSet;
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
import dev.ember3d.devtools.internal.MapExtra;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.land.Land;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.particles.TrailSystem;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.EnvironmentAreaSystem;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Model;
import dev.ember3d.render.PickHit;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.ReflectionProbe;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.SpotLight;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import dev.ember3d.terrain.TerrainPlantSystem;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.extension.imguizmo.ImGuizmo;
import imgui.extension.imguizmo.flag.Mode;
import imgui.extension.imguizmo.flag.Operation;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
        MOVE("Move", Operation.TRANSLATE),
        ROTATE("Rotate", Operation.ROTATE_X | Operation.ROTATE_Y | Operation.ROTATE_Z),
        SCALE("Scale", Operation.SCALE);

        final String word;
        final int operation;

        Tool(String word, int operation) {
            this.word = word;
            this.operation = operation;
        }
    }

    /** Metres round the camera in which a map shows grass. */
    private static final float GRASS = 60f;
    private static final Log LOG = Log.get("editor");
    /** How long a new prefab may take until the game has loaded it. */
    private static final float LOAD_SECONDS = 5f;
    private static final float LOOK_DEGREES_PER_PIXEL = 0.2f;
    private static final float ORBIT_DEGREES_PER_PIXEL = 0.4f;
    /** Clicks this near to each other go to what is behind (F3-107), in pixels. */
    private static final float SAME_PLACE = 4f;
    private static final float FIGURE = 1.8f;   // metres tall
    private static final float FAST = 4f;
    private static final float FIELD_OF_VIEW = 50f;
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
    /** The graphics level before the phone's was chosen, or null (F3-167). */
    private GraphicsLevel levelBefore;
    /** Parts of a dark mood that the user turned off. */
    private final Set<RenderFeature> partsOff = EnumSet.noneOf(RenderFeature.class);
    private final IntSupplier selection;
    private final IntConsumer select;
    private final GameProject project;   // null: the game says nothing about itself
    private final ViewArea whole;       // of the scene, whatever its parts
    private final SceneViews views;
    private final ViewArea view;        // the part that is worked in
    private final OpenFiles files;       // null in a game that is only played, where this never opens

    private EditorScene scene;   // not null from tryOpen() until the scene has exited
    private World world;         // not null while the scene runs
    private EditDocument document;

    // The open prefab (F3-056); null while a level or model is open.
    private PrefabDocument prefab;
    private MaterialEditor material;
    private EnvironmentEditor environment;
    private final Set<String> shownEnvironments = new HashSet<>();   // the same
    private String litMap;         // what an environment that is opened next is shown in
    private JsonValue litMapJson;
    private TileMapEditor tiles;       // F3-110
    private TerrainEditor terrain;     // F3-114
    private TerrainPlantSystem grass;  // of the scene
    private TileSetEditor tileSet;
    private DungeonEditor dungeon;     // F3-112
    private EffectEditor effect;       // F3-122
    private GraphEditor graph;         // F3-119
    private MapExtra extra;            // what the program adds to maps (F3-117)
    private Consumer<Vector3> askedPoint;
    private String askedHint;
    private GraphTypes graphTypes;
    /** Shaders with changes that no file has; materials show them while their tab is open. */
    private final Set<String> shownGraphs = new HashSet<>();
    private EffectSourceSystem effectSources;
    private boolean showEffects = true;
    /** Effects with changes that no file has, and whether they are trails; maps show them while their tab is open. */
    private final Map<String, Boolean> shownEffects = new HashMap<>();
    private String dungeonMap = "";   // the map it is turned into
    /** By tile map, the map it was opened from and its name there. */
    private final Map<String, TileMapEditor.Host> tileHosts = new HashMap<>();
    private final Map<String, String> terrainHosts = new HashMap<>();   // the map each terrain was opened from
    private String createdTiles;       // opens when the game has loaded it
    private String createdTilesIn;     // the map it comes into, or null
    private final Lands lands;
    private Lands.Around around;       // the neighbours of an open piece of a land (F3-184)
    private final IntSet aroundThings = new IntSet();
    private boolean aroundChanged;     // a file of theirs, or of what stands there
    private Lands.Place groundAt;      // where the ground is to be opened
    private String landHost;           // the map its ground is wanted from
    private final LandPanel landPanel;
    private final Set<String> landWritten = new HashSet<>();   // files that are not taken over yet
    private boolean nameTerrain;       // the same for a new terrain
    private TerrainEditor.Size newTerrainSize = new TerrainEditor.Size(256, 1f);
    private final float[] newTerrain = new float[4];
    private final float[] newTerrainValue = new float[1];
    private boolean nameTiles;         // the question for a new tile map's name opens
    private String newTilesSet;
    private EnvironmentAreaSystem areas;
    private boolean showAreas = true;
    private String withoutFog;              // the environment, while a tile set, dungeon or terrain is open
    private boolean effectsOff;             // those of environments, for the game's settings to come back
    private boolean effectsBefore;
    private ShapeHandles shapeHandles;
    private final Set<String> shownMaterials = new HashSet<>();   // with changes that no file has
    private String createdEnvironment;   // the same
    private String createdMaterial;   // opens when the game has loaded it
    // The open map (F3-058); null while something else is open. It stays while the game runs, with its undo steps.
    private MapEditor map;
    private boolean mapAssetsChanged;        // its base or a prefab was changed on disk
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
    private boolean lookOnly;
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
    private final SceneTools.Settings settings;
    private Placer placer;                  // while something is moved among others (F3-169)
    private List<Overlaps.Pair> overlaps = List.of();
    private int overlapsOf = -1;            // the revision of the map they are of
    private MapEditor overlapsIn;
    private boolean handlesShown = true;
    private boolean toolbarShown = true;
    private boolean panelShown = true;     // of the selected object
    private boolean grid = true;
    private boolean triggers = true;       // as part of the shapes
    private boolean lightShapes;
    private Vector3 figure;                // where a person stands to compare sizes with; null for nobody
    private boolean postEffects = true;
    private final ImString filter = new ImString(64);

    // The Open panel's groups (F3-125).
    private final OpenList openList;
    private List<OpenTree.Group> openTree = List.of();
    private String openTreeFilter = "";
    private int openTreeAge;               // frames until the files are looked at again
    private boolean noMaps;

    // Moving, turning and scaling with keys, the selection box, flying and the ruler (F3-107); made with the world.
    private SceneTools tools;
    private Moving moving;
    private SurfacePick surfaces;
    private int surfacesOf;
    private float pickedX = -1f;
    private float pickedY = -1f;
    private float gameView;       // the game's field of view while its camera is looked through, or 0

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

    /** Runs when a text field in use has been left, a few frames from now (Ctrl + S and F5 while typing). */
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
     * @param files keeps other files open (F3-118); null where this is never opened
     */
    public Editor(EngineContext context, Renderer renderer, IntSupplier selection, IntConsumer select,
            GameProject project, ViewArea view, OpenFiles files) {
        this.files = files;
        settings = new SceneTools.Settings(files == null ? new CollideSettings() : files.collide());
        openList = files == null ? new OpenList(() -> { }) : files.openList();
        this.project = project;
        this.whole = Objects.requireNonNull(view, "view");
        this.views = new SceneViews(view, fly);
        this.view = views.area;
        this.context = Objects.requireNonNull(context, "context");
        lands = new Lands(context.assets());
        landPanel = new LandPanel(context.assets());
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
        if (renderer == null || files == null) {
            LOG.warn("The editor needs a renderer and the editor program");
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

    /** Whether a prefab is open, whose components this draws itself (F3-056). */
    public boolean editsPrefab() {
        return isOpen() && prefab != null;
    }

    /** Whether a map is open, whose objects this lists itself (F3-058). */
    public boolean editsMap() {
        return isOpen() && map != null;
    }

    /** Whether triggers show among the shapes, and whether lights show how far they reach (F3-107). */
    public boolean showsTriggers() {
        return triggers;
    }

    public boolean showsLights() {
        return isOpen() && lightShapes;
    }

    /** Whether the pointer and the keys belong to something that is going on in the scene, such as a move with G. */
    public boolean takesKeys() {
        return isOpen() && (tools.isActive() || flying);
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
        stopHeldTiles();
        finishChange();
        KeptFile kept = new KeptFile();
        kept.editing = isOpen();
        kept.fly.set(fly);
        kept.views = views.keep();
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
        views.restoreAll(kept.views);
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
        boolean inside = map != null && kept.document instanceof TileMapDocument && itemOf(kept.id()) != null
                || tiles != null && tiles.host() != null && tiles.host().map().equals(kept.id())
                || terrain != null && terrain.host() != null && terrain.host().map().equals(kept.id())
                || map != null && map.terrain() != null
                && (map.terrain().text(MapDocument.TERRAIN).equals(kept.id())
                || kept.document instanceof LandDocument its && its.ofMap(map.document().id()) != null);
        if (!inside) {   // between a map and its tiles the camera stays
            fly.set(kept.fly);
            views.restore(kept.views);
        }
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
            } else if (kept.document instanceof MaterialDocument itsMaterial) {
                openMaterial(itsMaterial, kept.frame);
            } else if (kept.document instanceof EnvironmentDocument itsEnvironment) {
                openEnvironment(itsEnvironment, kept.frame);
            } else if (kept.document instanceof TileMapDocument itsTiles) {
                openTiles(itsTiles, kept.frame);
            } else if (kept.document instanceof LandDocument itsLand) {
                openTerrain(isElsewhere(itsLand) || itsLand.isOld && !itsLand.unsaved()
                        ? ofLand(kept.id()) : itsLand, kept.frame);
            } else if (kept.document instanceof TerrainDocument itsTerrain) {
                openTerrain(itsTerrain, kept.frame);
            } else if (kept.document instanceof TileSetDocument itsSet) {
                openTileSet(itsSet, kept.frame);
            } else if (kept.document instanceof DungeonDocument itsDungeon) {
                openDungeon(itsDungeon, kept.frame);
            } else if (kept.document instanceof EffectDocument itsEffect) {
                openEffect(itsEffect, kept.frame);
            } else if (kept.document instanceof ShaderGraphDocument itsGraph) {
                openGraph(itsGraph, kept.frame);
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

    // ---- For playing (F3-108) ----

    /** Whether the open file is a map. */
    public boolean showsMap() {
        return restoring != null ? restoring.isMap() : map != null;
    }

    /** Whether the open file is a dungeon (F3-112), which can be played too. */
    public boolean showsDungeon() {
        return restoring != null ? restoring.document instanceof DungeonDocument : dungeon != null;
    }

    /** Whether the open file is an effect or a trail (F3-122), which has a time line. */
    public boolean showsEffect() {
        return effect != null;
    }

    /** Whether the open file is a shader graph (F3-119), which has a ground beside the scene. */
    public boolean showsGraph() {
        return graph != null;
    }

    /** What keeps the open map or dungeon from being played; empty also when it is neither. */
    public List<String> problemsToPlay() {
        if (isOpen() && dungeon != null) {
            return dungeon.stops();
        }
        if (!isOpen() || map == null) {
            return List.of();
        }
        finishChange();
        map.stopPlacing();
        map.follow();
        map.check();
        return map.problems();
    }

    /** The panels in front of the others on their side when they were last drawn. */
    public List<String> inFront() {
        return isOpen() && map != null ? map.inFront() : List.of();
    }

    /** Whether the open map can be played from anywhere: it says where the player starts, or needs not. */
    public boolean hasPlayer() {
        return saysWherePlayerStarts() || pieceShown() != null;
    }

    /** Whether the open map, or the piece whose ground is open, says where the player starts. */
    public boolean saysWherePlayerStarts() {
        String its = map != null ? null : pieceShown();
        return isOpen() && (map != null && PlayedFiles.player(map.document().json()) != null
                || its != null && PlayedFiles.player(context.assets().get(its, JsonValue.class)) != null);
    }

    /** The map that is a piece of a land and is shown, itself or with the land's ground; null else (F3-184). */
    public String pieceShown() {
        String its = !isOpen() ? null : map != null ? map.document().id() : terrain != null
                && terrain.document() instanceof LandDocument ? terrain.host().map() : null;
        return its != null && isPiece(its) ? its : null;
    }

    /** Whether a map is a piece of a land. */
    public boolean isPiece(String map) {
        return lands.of(map) != null;
    }

    /** What the middle of the view looks at: a surface, or else what the camera turns round. */
    public Vector3 lookedAt() {
        SurfacePick.Hit there = surfaces().nearest(new Ray(renderer.camera().position, renderer.camera().direction),
                e -> true);
        return there == null ? fly.focus(new Vector3()) : there.point();
    }

    /** Where the played game's camera is, for "The game's camera". */
    public void gameCamera(PerspectiveCamera camera) {
        gamePosition.set(camera.position);
        gameDirection.set(camera.direction);
        gameUp.set(camera.up);
        gameFieldOfView = camera.fieldOfView;
    }

    /** Takes over a component of the played game, as one step. Returns why it cannot, or null. */
    public String take(GameValue value) {
        if (!isOpen() || map == null || !map.document().id().equals(value.map())) {
            return value.map() + " is not open";
        }
        if (!selectObject(value.object())) {
            return value.map() + " has no object \"" + value.object() + "\" now";
        }
        String[] problem = new String[1];
        once(() -> problem[0] = map.take(value));
        return problem[0];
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
                && ("model".equals(assets.type(id)) || "material".equals(assets.type(id))
                || "environment".equals(assets.type(id)) || isEffect(assets, id) || isPrefab(assets, id)
                || ShaderGraphDocument.isGraph(assets, id, assetsDir())
                || isMap(assets, id) || TileView.isTileMap(assets, id) || TileView.isTileSet(assets, id)
                || isDungeon(assets, id) || MapEditor.isTerrain(assets, id) || LandDocument.isLand(assets, id));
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
        if (map != null && askedPoint != null) {
            return askedHint + "; Escape ends it";
        }
        if (map != null && map.isPlacing()) {
            return map.greybox().isOn() ? map.greybox().hint() : "Click puts one down; Escape ends placing";
        }
        if (tools != null && tools.isActive()) {
            return tools.hint();
        }
        if (map != null && map.shapeEditor().isOpen() && !flying) {
            return map.shapeEditor().hint();
        }
        if (tiles != null && !flying) {
            return tiles.hint();
        }
        if (terrain != null && !flying) {
            return terrain.hint();
        }
        if (tileSet != null && !flying) {
            return "The test area shows every role of the set; Home shows all of it";
        }
        if (dungeon != null && !flying) {
            return dungeon.tool.help;
        }
        if (graph != null && !flying) {
            return "Space on the Graph adds a node; drag from dot to dot joins them";
        }
        if (effect != null && !flying) {
            return "Drag the dots of the shape; click the time line to see the effect at that time";
        }
        return flying ? "W A S D and Q E fly, Shift faster" : dragging ? "Ctrl turns snapping round"
                : "G moves, R turns, S scales; middle mouse turns the view, with Shift it pans, the wheel zooms; "
                + "click selects, B draws a box";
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
                List.of(Key.ctrl(Input.Keys.S)), typing, Editor::isFile, null, e -> e.settle(e::save));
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
                List.of(Key.shift(Input.Keys.D)), panels, e -> e.hasMap() || e.hasChild(), null,
                Editor::duplicateAndMove);
        add(out, editor, "edit.delete", "Edit", "Delete",
                "Deletes the selected objects of the map, or child of the prefab",
                List.of(Key.of(Input.Keys.X), Key.of(Input.Keys.FORWARD_DEL), Key.of(Input.Keys.DEL)), panels,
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
        add(out, editor, "edit.selectAll", "Edit", "Select all",
                "Selects every object of the map that is not hidden or locked",
                List.of(Key.of(Input.Keys.A), Key.ctrl(Input.Keys.A)), panels, Editor::hasMap, null,
                e -> e.map.selectAll());
        add(out, editor, "edit.selectNone", "Edit", "Select nothing", "Nothing is selected any more",
                List.of(Key.alt(Input.Keys.A)), panels, Editor::toolKeys, null, Editor::selectNothing);
        add(out, editor, "edit.selectBox", "Edit", "Select with a box", "Drag a box round objects; Shift adds them",
                List.of(Key.of(Input.Keys.B)), scene, Editor::toolKeys, null, e -> e.tools.box());
        add(out, editor, "edit.add", "Edit", "Add...", "Chooses a prefab or model to put where you click",
                List.of(Key.shift(Input.Keys.A)), panels, Editor::hasMap, null, e -> e.map.askToAdd());
        add(out, editor, "edit.hide", "Edit", "Hide", "Hides the selected objects here; the game still shows them",
                List.of(Key.of(Input.Keys.H)), panels, Editor::hasSelection, null, e -> e.map.hideSelection());
        add(out, editor, "edit.showAll", "Edit", "Show all", "Shows the hidden objects again",
                List.of(Key.alt(Input.Keys.H)), panels, Editor::hasMap, null, e -> e.map.showAll());
        add(out, editor, "edit.hideOthers", "Edit", "Hide others", "Hides everything that is not selected",
                List.of(Key.shift(Input.Keys.H)), panels, Editor::hasSelection, null, e -> e.map.hideOthers());
        add(out, editor, "edit.lock", "Edit", "Lock", "The selected objects cannot be clicked or moved in the scene",
                List.of(), panels, Editor::hasSelection, null, e -> e.map.lockSelection());
        add(out, editor, "edit.unlockAll", "Edit", "Unlock all", "Every object can be clicked again", List.of(),
                panels, Editor::hasMap, null, e -> e.map.unlockAll());
        add(out, editor, "edit.stopPlacing", "Edit", "Stop placing", "Ends putting down objects with each click",
                List.of(Key.of(Input.Keys.ESCAPE)), panels, e -> e.hasMap() && (e.map.isPlacing()
                || e.askedPoint != null), null, e -> {
                    e.askedPoint = null;
                    e.map.stopPlacing();
                });
        for (Tool tool : Tool.values()) {
            TransformTool.Kind kind = TransformTool.Kind.valueOf(tool.name());
            int key = tool == Tool.MOVE ? Input.Keys.G : tool == Tool.ROTATE ? Input.Keys.R : Input.Keys.S;
            add(out, editor, "transform." + tool.word.toLowerCase(Locale.ROOT), "Transform",
                    tool.word + " with the mouse",
                    "The selected objects follow the mouse; X, Y, Z and numbers are exact", List.of(Key.of(key)), scene,
                    e -> e.canTransform(kind), null, e -> e.transform(kind));
            add(out, editor, "transform.reset" + tool.word, "Transform",
                    tool == Tool.MOVE ? "Take back the position" : tool == Tool.ROTATE ? "Take back the rotation"
                    : "Take back the scale", "As it is on a new object, seen from its parent", List.of(Key.alt(key)),
                    scene, e -> e.canTransform(kind), null, e -> e.once(() -> e.reset(kind)));
            add(out, editor, "tool." + tool.word.toLowerCase(Locale.ROOT), "Scene", tool.word,
                    tool.word + " the selected objects by handles in the scene", List.of(), scene,
                    e -> e.toolKeys() && (e.prefab == null || tool != Tool.MOVE || e.hasChild()), e -> e.tool == tool,
                    e -> {
                        e.tool = tool;
                        e.handlesShown = true;
                    });
        }
        add(out, editor, "transform.fall", "Transform", "Fall to the ground",
                "Lets the selected objects down onto what is below them", List.of(Key.of(Input.Keys.END)), panels,
                Editor::hasSelection, null, e -> e.once(e::fall));
        add(out, editor, "transform.each", "Transform", "Each round itself",
                "Several objects turn and scale each round its own place, not round their middle",
                List.of(Key.of(Input.Keys.PERIOD)), scene, Editor::toolKeys, e -> e.settings.each,
                e -> e.settings.each = !e.settings.each);
        add(out, editor, "scene.handles", "Scene", "Handles", "Shows arrows and rings on the selected object",
                List.of(), scene, Editor::toolKeys, e -> e.handlesShown, e -> e.handlesShown = !e.handlesShown);
        add(out, editor, "scene.worldAxes", "Scene", "World axes",
                "Handles along the world's axes, or along the object's own", List.of(), scene,
                Editor::toolKeys, e -> e.worldAxes, e -> e.worldAxes = !e.worldAxes);
        add(out, editor, "scene.snap", "Scene", "Snap",
                "Moves, turns and scales in steps; Ctrl turns it round in a drag",
                List.of(), scene, Editor::toolKeys, e -> e.settings.snapping,
                e -> e.settings.snapping = !e.settings.snapping);
        add(out, editor, "scene.snapSurfaces", "Scene", "Snap to surfaces",
                "Snapping puts a moved object onto what is under the mouse, not on steps", List.of(), scene,
                Editor::toolKeys, e -> e.settings.surfaces, e -> e.settings.surfaces = !e.settings.surfaces);
        add(out, editor, "scene.lean", "Scene", "Lean on slopes", "Objects on surfaces lean as those do", List.of(),
                scene, Editor::toolKeys, e -> e.settings.slopes, e -> e.settings.slopes = !e.settings.slopes);
        add(out, editor, "scene.collide", "Scene", "Collide",
                "What is moved or placed stops at other things and lies against them; Alt goes through",
                List.of(Key.of(Input.Keys.C)), scene, Editor::toolKeys, e -> e.settings.collide.on,
                e -> e.settings.collide.on = !e.settings.collide.on);
        add(out, editor, "scene.turnToWall", "Scene", "Turn to the wall",
                "With Collide, things put against a wall turn their back to it", List.of(), scene, Editor::toolKeys,
                e -> e.settings.collide.turnToWall,
                e -> e.settings.collide.turnToWall = !e.settings.collide.turnToWall);
        add(out, editor, "scene.overlaps", "Scene", "Show overlaps",
                "Shows in red what stands in something else, and lists it in the Map panel", List.of(), scene,
                Editor::toolKeys, e -> e.settings.collide.overlaps,
                e -> e.settings.collide.overlaps = !e.settings.collide.overlaps);
        add(out, editor, "scene.grid", "Scene", "Grid", "Shows the ground grid", List.of(), scene,
                Editor::toolKeys, e -> e.grid, e -> e.grid = !e.grid);
        add(out, editor, "scene.shapes", "Scene", "Shapes", "Shows colliders and other shapes of the open file",
                List.of(), scene, Editor::toolKeys, e -> e.shapes, e -> e.shapes = !e.shapes);
        add(out, editor, "scene.triggers", "Scene", "Triggers", "Shows triggers among the shapes", List.of(), scene,
                Editor::toolKeys, e -> e.triggers, e -> e.triggers = !e.triggers);
        add(out, editor, "scene.lights", "Scene", "Lights", "Shows how far lights reach", List.of(), scene,
                Editor::toolKeys, e -> e.lightShapes, e -> e.lightShapes = !e.lightShapes);
        add(out, editor, "scene.figure", "Scene", "Figure", "A person of 1.8 m under the mouse, to compare sizes with",
                List.of(), scene, Editor::toolKeys, e -> e.figure != null, Editor::toggleFigure);
        add(out, editor, "scene.ruler", "Scene", "Ruler", "Measures between two points", List.of(), scene,
                Editor::toolKeys, e -> e.tools.mode() == SceneTools.Mode.MEASURE, e -> e.tools.measure());
        add(out, editor, "scene.areas", "Scene", "Environments of areas",
                "Shows an area's environment while the camera is in it", List.of(), scene, Editor::toolKeys,
                e -> e.showAreas, e -> e.showAreas = !e.showAreas);
        add(out, editor, "scene.effects", "Scene", "Effects",
                "Plays the effects and trails of the open map or prefab", List.of(), scene, Editor::toolKeys,
                e -> e.showEffects, e -> e.showEffects = !e.showEffects);
        add(out, editor, "environment.sun", "Scene", "Turn the sun",
                "Dragging in the scene turns the sun of the open environment", List.of(), panels,
                e -> e.environment != null, e -> e.environment != null && e.environment.isTurning(),
                e -> e.environment.turning(!e.environment.isTurning()));
        add(out, editor, "scene.postEffects", "Scene", "Post effects",
                "Shows the post effects of the game and its environments",
                List.of(), scene, Editor::toolKeys, e -> e.postEffects, e -> {
                    e.postEffects = !e.postEffects;
                    e.usePostEffects(e.postEffects);
                });
        add(out, editor, "scene.frame", "Scene", "Look at selection", "Moves the camera to the selected objects",
                List.of(Key.of(Input.Keys.NUMPAD_DOT), Key.of(Input.Keys.F)), panels, Editor::toolKeys, null,
                Editor::frameSelection);
        add(out, editor, "scene.frameAll", "Scene", "Look at everything", "Moves the camera so that everything shows",
                List.of(Key.of(Input.Keys.HOME)), panels, Editor::toolKeys, null, Editor::frameAll);
        view(out, editor, "front", "from the front", 0f, 0f, Input.Keys.NUMPAD_1, Input.Keys.NUM_1, false);
        view(out, editor, "back", "from behind", 180f, 0f, Input.Keys.NUMPAD_1, Input.Keys.NUM_1, true);
        view(out, editor, "right", "from the right", -90f, 0f, Input.Keys.NUMPAD_3, Input.Keys.NUM_3, false);
        view(out, editor, "left", "from the left", 90f, 0f, Input.Keys.NUMPAD_3, Input.Keys.NUM_3, true);
        view(out, editor, "top", "from above", 0f, -90f, Input.Keys.NUMPAD_7, Input.Keys.NUM_7, false);
        view(out, editor, "bottom", "from below", 0f, 90f, Input.Keys.NUMPAD_7, Input.Keys.NUM_7, true);
        add(out, editor, "view.perspective", "View", "Perspective", "Far things are smaller, or as large as near ones",
                List.of(Key.of(Input.Keys.NUMPAD_5), Key.of(Input.Keys.NUM_5)), scene, Editor::toolKeys,
                e -> !e.fly.flat, e -> e.fly.setFlat(!e.fly.flat));
        add(out, editor, "view.game", "View", "The game's camera", "Looks from where the game's camera was",
                List.of(Key.of(Input.Keys.NUMPAD_0), Key.of(Input.Keys.NUM_0)), scene, Editor::toolKeys, null,
                Editor::lookAsTheGame);
        add(out, editor, "view.fly", "View", "Fly", "The mouse looks, W A S D and Q E fly; click stays, Esc goes back",
                List.of(Key.shift(Input.Keys.GRAVE)), scene, Editor::toolKeys, null, e -> e.tools.fly());
        for (int parts : new int[] {1, 2, SceneViews.MOST}) {
            add(out, editor, "view.parts" + parts, "View", parts == 1 ? "One view" : parts == 2 ? "Two views"
                    : "Four views", "The scene in " + parts
                    + (parts == 1 ? " part" : " parts, each with its own camera"),
                    parts == SceneViews.MOST ? List.of(new Key(true, false, true, Input.Keys.Q)) : List.of(), scene,
                    Editor::toolKeys, e -> e.views.count() == parts,
                    e -> e.views.show(parts == SceneViews.MOST && e.views.count() == parts ? 1 : parts));
        }
        for (RenderLook look : RenderLook.values()) {
            String name = SceneViews.name(look);
            add(out, editor, "view.look" + name, "View", name, switch (look) {
                case LIT -> "With light and shadow, as in the game";
                case UNLIT -> "The colours of the materials, without light";
                case WIRE -> "The edges of the triangles";
                case CASCADES -> "Each map of the sun's shadow in a colour (SEMIREALISTIC)";
                case OCCLUSION -> "Only how dark corners and gaps are (SEMIREALISTIC)";
            }, List.of(), scene, Editor::toolKeys, e -> e.views.look() == look, e -> e.views.setLook(look));
        }
        add(out, editor, "view.nextLook", "View", "Next look",
                "Lit, unlit, wire, maps of the sun's shadow, dark corners, in the view under the mouse",
                List.of(Key.of(Input.Keys.Z)), scene, Editor::toolKeys, null, e -> e.views.setLook(
                        RenderLook.values()[(e.views.look().ordinal() + 1) % RenderLook.values().length]));
        add(out, editor, "view.camera", "View", "Selected camera's picture",
                "Shows what the camera of the selected object sees", List.of(), scene, Editor::toolKeys,
                e -> e.views.cameraShown, e -> e.views.cameraShown = !e.views.cameraShown);
        add(out, editor, "view.panel", "View", "Object's panel", "Shows or hides the panel of the selected object",
                List.of(Key.of(Input.Keys.N)), scene, Editor::toolKeys, e -> e.panelShown,
                e -> e.panelShown = !e.panelShown);
        add(out, editor, "view.toolbar", "View", "Steps and state", "Shows or hides the bar at the top of the scene",
                List.of(Key.of(Input.Keys.T)), scene, Editor::toolKeys, e -> e.toolbarShown,
                e -> e.toolbarShown = !e.toolbarShown);
        tileCommands(out, editor);
        shapeCommands(out, editor);
        terrainCommands(out, editor);
        phoneCommands(out, editor);
        return out;
    }

    /** What a phone draws of a dark mood, and each part of it by itself (F3-167). */
    private static void phoneCommands(List<Command> out, Supplier<Editor> editor) {
        add(out, editor, "phone.level", "Phone", "As a phone draws it", "The scene at the graphics level that phones "
                + "start with, Medium; for games of the tier LOW_POLY", List.of(), Command.Context.SCENE,
                Editor::lowPoly, e -> e.levelBefore != null, e -> e.asOnPhones(e.levelBefore == null));
        for (RenderFeature part : RenderFeature.values()) {
            String[] text = partText(part);
            add(out, editor, "phone." + part.name().toLowerCase(Locale.ROOT), "Phone", text[0], text[1]
                    + "\nGrey: the game does not ask for it, with config.features.add(RenderFeature." + part.name()
                    + ")", List.of(), Command.Context.SCENE,
                    e -> e.lowPoly() && (e.renderer.has(part) || !e.renderer.graphics().features.contains(part)),
                    e -> e.renderer != null && e.renderer.has(part), e -> e.usePart(part, !e.renderer.has(part)));
        }
    }

    private static String[] partText(RenderFeature part) {
        return switch (part) {
            case TONE_MAPPING -> new String[] {"Tone map", "The curve for bright colours of the environment"};
            case COLOR_TABLE -> new String[] {"Table of colours", "The environment's table"};
            case BRIGHT_TARGET -> new String[] {"Brighter than white", "Lamps, sky and glow above white, and exposure "
                    + "that follows the light"};
            case LIT_FOG -> new String[] {"Lit fog", "Fog that catches the light of lamps and the sun"};
            case MANY_LIGHTS -> new String[] {"32 lamps", "All lamps on every object, not only the four nearest"};
            case LAMP_SHADOWS -> new String[] {"A lamp's shadow", "One spot light with castsShadows"};
            case SKY_LIGHT -> new String[] {"Light from the sky", "Soft light and reflections of the sky"};
            case DARK_CORNERS -> new String[] {"Baked dark corners", "Those that the import made"};
        };
    }

    private boolean lowPoly() {
        return toolKeys() && renderer != null && renderer.qualityTier() == QualityTier.LOW_POLY;
    }

    /** At the level that phones start with, or back at the one before. */
    private void asOnPhones(boolean on) {
        if (on == (levelBefore != null)) {
            return;
        }
        usePostEffects(true);   // they belong to a level's settings
        GraphicsLevel to = on ? GraphicsLevel.MEDIUM : levelBefore;
        levelBefore = on ? renderer.graphicsLevel() : null;
        renderer.setGraphicsLevel(to);
        usePostEffects(postEffects);
    }

    /** Turns a part off for the editor, or on again; the game's own settings come back when the editor closes. */
    private void usePart(RenderFeature part, boolean on) {
        Set<RenderFeature> drawn = renderer.graphics().features;
        if (on) {
            drawn.add(part);
            partsOff.remove(part);
        } else {
            drawn.remove(part);
            partsOff.add(part);
        }
        renderer.setGraphicsLevel(renderer.graphicsLevel());
    }

    private void usePartsAgain() {
        for (RenderFeature part : List.copyOf(partsOff)) {
            usePart(part, true);
        }
    }

    private static void tileCommands(List<Command> out, Supplier<Editor> editor) {
        add(out, editor, "tiles.edit", "Tiles", "Edit tiles, terrain or shape",
                "Opens the selected tile map, terrain or greybox shape for editing, and closes it",
                List.of(Key.of(Input.Keys.TAB)), Command.Context.SCENE,
                e -> e.toolKeys() && (e.map != null && (e.map.tiles() != null || e.map.terrain() != null
                || e.map.shapeEditor().isOpen() || e.map.shapeEditor().canOpen())
                || e.tiles != null && e.tiles.host() != null || e.terrain != null && e.terrain.host() != null),
                e -> e.tiles != null || e.terrain != null || e.map != null && e.map.shapeEditor().isOpen(),
                Editor::switchTiles);
        tile(out, editor, "brush", "Brush", "Paints under the mouse; with Ctrl it erases", Key.of(Input.Keys.B),
                TileStroke.Tool.BRUSH);
        tile(out, editor, "line", "Line", "Paints from one place to another", Key.of(Input.Keys.L),
                TileStroke.Tool.LINE);
        tile(out, editor, "rectangle", "Rectangle", "Paints an area, or the walls round it", Key.of(Input.Keys.R),
                TileStroke.Tool.RECTANGLE);
        tile(out, editor, "room", "Room", "Paints a floor with walls round it", Key.shift(Input.Keys.R),
                TileStroke.Tool.ROOM);
        tile(out, editor, "fill", "Fill", "Paints everything alike as far as the walls", Key.of(Input.Keys.F),
                TileStroke.Tool.FILL);
        tile(out, editor, "pick", "Pick", "Goes on with the tile that is clicked", Key.of(Input.Keys.I),
                TileStroke.Tool.PICK);
        tile(out, editor, "select", "Select cells", "A box over cells, to move, copy and turn",
                Key.of(Input.Keys.C), TileStroke.Tool.SELECT);
        Predicate<Editor> open = Editor::hasTiles;
        Predicate<Editor> box = e -> e.hasTiles() && e.tiles.hasBox();
        tile(out, editor, "turnLeft", "Turn left", "Turns the piece or the copied part by a quarter",
                List.of(Key.of(Input.Keys.Q)), open, e -> e.tiles.turn(1));
        tile(out, editor, "turnRight", "Turn right", "Turns the piece or the copied part the other way",
                List.of(Key.of(Input.Keys.E)), open, e -> e.tiles.turn(3));
        tile(out, editor, "mirror", "Mirror", "Mirrors the copied part", List.of(Key.of(Input.Keys.M)),
                e -> e.hasTiles() && e.tiles.isFloating(), e -> e.tiles.mirror());
        tile(out, editor, "storeyUp", "Storey above", "Paints one storey higher; those above are hidden",
                List.of(Key.of(Input.Keys.PAGE_UP)), open, e -> e.tiles.storey(1));
        tile(out, editor, "storeyDown", "Storey below", "Paints one storey lower",
                List.of(Key.of(Input.Keys.PAGE_DOWN)), open, e -> e.tiles.storey(-1));
        tile(out, editor, "move", "Move cells", "The part in the box follows the mouse until a click",
                List.of(Key.of(Input.Keys.G)), box, e -> e.tiles.move(false));
        tile(out, editor, "duplicate", "Copy cells", "A copy of the part in the box follows the mouse",
                List.of(Key.shift(Input.Keys.D)), box, e -> e.tiles.move(true));
        tile(out, editor, "copy", "Copy cells to the clipboard", "For this or another tile map",
                List.of(Key.ctrl(Input.Keys.C)), box, e -> e.tiles.copy());
        tile(out, editor, "cut", "Cut cells", "Copies the part in the box and deletes it",
                List.of(Key.ctrl(Input.Keys.X)), box, e -> {
                    e.tiles.copy();
                    e.once(e.tiles::delete);
                });
        tile(out, editor, "paste", "Paste cells", "The copied part follows the mouse until a click",
                List.of(Key.ctrl(Input.Keys.V)), open, e -> e.tiles.paste());
        tile(out, editor, "delete", "Delete cells", "Clears what is in the box",
                List.of(Key.of(Input.Keys.X), Key.of(Input.Keys.FORWARD_DEL), Key.of(Input.Keys.DEL)), box,
                e -> e.once(e.tiles::delete));
        tile(out, editor, "stop", "Stop", "Ends a move, copy or box", List.of(Key.of(Input.Keys.ESCAPE)),
                e -> e.hasTiles() && (e.tiles.isFloating() || e.tiles.hasBox()), Editor::stopTiles);
    }

    /** The greybox builder (F3-170): what can be drawn, and what is done to the shape that is open for editing. */
    private static void shapeCommands(List<Command> out, Supplier<Editor> editor) {
        for (ShapeTool.What what : ShapeTool.What.values()) {
            add(out, editor, "greybox." + what.name().toLowerCase(Locale.ROOT).replace('_', '-'), "Greybox",
                    what.word, what.isOpening() ? "Click on a wall" : "Draws it in the scene, in metres", List.of(),
                    Command.Context.PANELS, Editor::hasMap,
                    e -> e.map != null && e.map.greybox().draws(what), e -> {
                        e.finishChange();
                        e.map.greybox().start(what);
                    });
        }
        shape(out, editor, "corners", "Corners", "Chooses corners", Input.Keys.NUM_1,
                e -> e.map.shapeEditor().mode(ShapeEditor.Mode.CORNERS));
        shape(out, editor, "edges", "Edges", "Chooses edges", Input.Keys.NUM_2,
                e -> e.map.shapeEditor().mode(ShapeEditor.Mode.EDGES));
        shape(out, editor, "faces", "Faces", "Chooses faces", Input.Keys.NUM_3,
                e -> e.map.shapeEditor().mode(ShapeEditor.Mode.FACES));
        shape(out, editor, "extrude", "Pull out", "Pulls the chosen faces out", Input.Keys.E, Editor::extrude);
        shape(out, editor, "inset", "Inset", "Makes a smaller face within each chosen one", Input.Keys.I,
                e -> e.map.shapeEditor().startInset());
        shape(out, editor, "cut", "Cut all round", "Cuts through the faces of four corners in a row", Input.Keys.K,
                e -> e.map.shapeEditor().startCut());
        shape(out, editor, "delete", "Delete faces", "The shape stays solid by the faces that are left", Input.Keys.X,
                e -> e.once(() -> e.map.shapeEditor().delete()));
        shape(out, editor, "fill", "Fill", "A face over a hole whose corners or edges are chosen", Input.Keys.F,
                e -> e.once(() -> e.map.shapeEditor().fill()));
        shape(out, editor, "merge", "Merge corners", "Puts the chosen corners together", Input.Keys.M,
                e -> e.once(() -> e.map.shapeEditor().merge()));
        shape(out, editor, "all", "Choose all", "Every corner, edge or face", Input.Keys.A,
                e -> e.map.shapeEditor().all(true));
    }

    private static void shape(List<Command> out, Supplier<Editor> editor, String id, String name, String tooltip,
            int key, Consumer<Editor> run) {
        add(out, editor, "shape." + id, "Greybox", name, tooltip, id.equals("delete")
                ? List.of(Key.of(key), Key.of(Input.Keys.FORWARD_DEL), Key.of(Input.Keys.DEL)) : List.of(Key.of(key)),
                Command.Context.SHAPE, e -> e.hasMap() && e.toolKeys() && e.map.shapeEditor().isOpen(), null, run);
    }

    private void extrude() {
        finishChange();
        SceneTools.Start start = map.shapeEditor().start(true);
        if (start != null) {
            moving = new Moving(TransformTool.Kind.MOVE, List.of(), Set.of(), null, World.NONE, null, null);
            tools.transform(TransformTool.Kind.MOVE, start);
            tools.along(1);
        }
    }

    private static void terrainCommands(List<Command> out, Supplier<Editor> editor) {
        int[] keys = {Input.Keys.R, Input.Keys.S, Input.Keys.L, Input.Keys.U, Input.Keys.E, Input.Keys.P, Input.Keys.M,
            Input.Keys.W, Input.Keys.O, Input.Keys.B, Input.Keys.T, Input.Keys.K, Input.Keys.G, Input.Keys.Y,
            Input.Keys.J};
        for (TerrainEditor.Tool tool : TerrainEditor.Tool.values()) {
            add(out, editor, "terrain." + tool.name().toLowerCase(Locale.ROOT), "Terrain", tool.title,
                    tool.help.substring(tool.help.indexOf(": ") + 2), List.of(Key.of(keys[tool.ordinal()])),
                    Command.Context.TERRAIN, Editor::hasTerrain, e -> e.terrain != null && e.terrain.tool() == tool,
                    e -> e.terrain.tool(tool));
        }
        Predicate<Editor> stamp = e -> e.hasTerrain() && e.terrain.tool() == TerrainEditor.Tool.STAMP;
        ground(out, editor, "size", "Size of the brush", "Move the mouse sideways, then click",
                Key.of(Input.Keys.F), Editor::hasTerrain, e -> e.terrain.adjust(false));
        ground(out, editor, "strength", "Strength of the brush", "Move the mouse sideways, then click",
                Key.shift(Input.Keys.F), Editor::hasTerrain, e -> e.terrain.adjust(true));
        ground(out, editor, "turnLeft", "Turn the stamp left", "By 15 degrees", Key.of(Input.Keys.Q), stamp,
                e -> e.terrain.turnStamp(15f));
        ground(out, editor, "turnRight", "Turn the stamp right", "By 15 degrees", Key.shift(Input.Keys.Q), stamp,
                e -> e.terrain.turnStamp(-15f));
        add(out, editor, "terrain.delete", "Terrain", "Remove the point or water",
                "Of the chosen path, or the chosen water",
                List.of(Key.of(Input.Keys.X), Key.of(Input.Keys.FORWARD_DEL), Key.of(Input.Keys.DEL)),
                Command.Context.TERRAIN, e -> e.hasTerrain() && e.terrain.paths().isChosen(), null,
                e -> e.once(e.terrain.paths()::delete));
        ground(out, editor, "stop", "Take the stroke back",
                "While the mouse is still down, or a size is chosen; else lets go of a path or water",
                Key.of(Input.Keys.ESCAPE), e -> e.hasTerrain() && e.terrain.canEscape(), e -> {
                    e.terrain.escape();
                    e.finishChange();
                });
    }

    private static void ground(List<Command> out, Supplier<Editor> editor, String id, String name, String tooltip,
            Key key, Predicate<Editor> allowed, Consumer<Editor> run) {
        add(out, editor, "terrain." + id, "Terrain", name, tooltip, List.of(key), Command.Context.TERRAIN, allowed,
                null, run);
    }

    private boolean hasTerrain() {
        return terrain != null && toolKeys();
    }

    private static void tile(List<Command> out, Supplier<Editor> editor, String id, String name, String tooltip,
            Key key, TileStroke.Tool tool) {
        add(out, editor, "tiles." + id, "Tiles", name, tooltip, List.of(key), Command.Context.TILES,
                Editor::hasTiles, e -> e.tiles != null && e.tiles.tool() == tool, e -> e.tiles.tool(tool));
    }

    private static void tile(List<Command> out, Supplier<Editor> editor, String id, String name, String tooltip,
            List<Key> keys, Predicate<Editor> allowed, Consumer<Editor> run) {
        add(out, editor, "tiles." + id, "Tiles", name, tooltip, keys, Command.Context.TILES, allowed, null, run);
    }

    private boolean hasTiles() {
        return tiles != null && toolKeys();
    }

    private static void view(List<Command> out, Supplier<Editor> editor, String id, String from, float yaw, float pitch,
            int key, int second, boolean ctrl) {
        add(out, editor, "view." + id, "View", "Look " + from, "Without perspective, at what is in the middle now",
                List.of(new Key(ctrl, false, false, key), new Key(ctrl, false, false, second)), Command.Context.SCENE,
                Editor::toolKeys, null, e -> {
                    e.gameView = 0f;
                    e.fly.along(yaw, pitch);
                });
    }

    private static void add(List<Command> out, Supplier<Editor> editor, String id, String menu, String name,
            String tooltip, List<Key> keys, Command.Context context, Predicate<Editor> allowed,
            Predicate<Editor> checked, Consumer<Editor> run) {
        BooleanSupplier on = checked == null ? null : () -> {   // asked by menus also while no file is open
            Editor e = editor.get();
            return e != null && e.isOpen() && checked.test(e);
        };
        out.add(new Command(id, menu, name, tooltip, keys, context, () -> {
            Editor e = editor.get();
            return e != null && e.isOpen() && e.question == null && !e.tools.isActive() && !e.draws()
                    && allowed.test(e);
        }, on, () -> run.accept(editor.get())));
    }

    /** Whether the keys go to a greybox shape that is being drawn. */
    private boolean draws() {
        return map != null && (map.greybox().hasKeys() || map.shapeEditor().hasKeys());
    }

    private static String named(String name, Editor editor, Function<Editor, String> label) {
        String what = editor == null || !editor.isOpen() ? null : label.apply(editor);
        return what == null ? name : name + " " + what;
    }

    private boolean hasMap() {
        return map != null && !dragging && !flying;   // undoing or deleting in a drag would mix two changes
    }

    /** From now on for looking at maps and copying from them only (F3-123). */
    public void lookOnly() {
        lookOnly = true;
    }

    public void copySelected() {
        if (isOpen() && hasSelection()) {
            copy();
        }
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
        return !dragging && !flying;   // the keys fly then
    }

    /** For the scripted checks: types into the Open panel's filter. */
    public void openFilterForCheck(String text) {
        filter.set(text);
    }

    /** For the scripted checks: opens a map and duplicates its first object, one undo step. */
    public void openForCheck(String id) {
        open(id, true);
        map.select(map.document().state().items().get(0).number(), false);
        once(map::duplicateSelection);
    }

    /**
     * For the scripted checks: what the scene's keys change. The numbers are of the object selected last, as the map
     * has them.
     */
    public record SceneState(List<String> selected, float[] position, float[] rotation, float[] scale, String parent,
            String mode, int hidden, boolean flat, float yaw, float pitch, float distance, Vector3 focus) {
    }

    /** For the scripted checks: many crates in one step, as a large map. */
    public void fillForCheck(String prefab, int count) {
        List<MapDocument.Item> made = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            made.add(map.document().make("many-" + i, new JsonReader().parse("{ \"prefab\": \"" + prefab
                    + "\", \"position\": [" + (i % 100 - 50) * 1.5f + ", 0.3, " + (i / 100 - 25) * 1.5f + "] }")));
        }
        once(() -> changeMap("fill", "Fill", state -> state.withAll(made)));
    }

    /** For the scripted checks: how long a click and a box over the whole view take, in milliseconds. */
    public double[] timesForCheck() {
        long start = System.nanoTime();
        pick();
        long picked = System.nanoTime();
        new Things().take(new BoxSelect(renderer.camera().combined, 0f, 0f, view.width(), view.height(), view.width(),
                view.height()), false, false);
        return new double[] {(picked - start) / 1e6, (System.nanoTime() - picked) / 1e6};
    }

    /** For the scripted checks: sets a field of all selected objects, or a value of the open material. */
    public void setForCheck(String component, String field, float value) {
        JsonValue json = new JsonValue((double) value);
        once(() -> {
            if (environment != null) {
                changeEnvironment(component + "." + field, "Change " + component + " " + field,
                        root -> EnvironmentDocument.with(root, component, field, json));
            } else if (material != null) {
                changeMaterial("param " + field, "Change " + field,
                        root -> MaterialDocument.withParam(root, field, json));
            } else {
                map.setValue(component, field, json);
            }
        });
    }

    /** For the scripted checks: adds a post effect to the open environment and moves it by so many places. */
    public void addEffectForCheck(String shader, int by) {
        once(() -> environment.addEffect(shader));
        int last = EnvironmentDocument.list(environment.document().content(), EnvironmentDocument.POST).size() - 1;
        for (int i = 0; i < Math.abs(by); i++) {
            int at = last + i * Integer.signum(by);
            once(() -> environment.moveEffect(at, Integer.signum(by)));
        }
    }

    /** For the scripted checks: sets the open environment's tone map. */
    public void toneMapForCheck(String name) {
        once(() -> environment.setToneMap(name));
    }

    /** For the scripted checks: opens the room and place sections; whether the open map is one of them. */
    public boolean sectionsForCheck() {
        return map.sectionsForCheck();
    }

    /** For the scripted checks: what the check of the open place says. */
    public List<String> checkPlaceForCheck() {
        return map.placeForCheck();
    }

    /** For the scripted checks: begins to place a light or an area, as the Add list does. */
    public void placeForCheck(String what) {
        if (map.canPlace(what)) {
            map.startPlacing(what);
        } else {
            map.placeMade(what);
        }
    }

    /** For the scripted checks: begins to draw a greybox shape. */
    public void greyboxForCheck(String what) {
        map.greybox().start(ShapeTool.What.valueOf(what));
    }

    /** For the scripted checks: the names of the open map's objects. */
    public List<String> namesForCheck() {
        return map.document().state().items().stream().map(MapDocument.Item::name).toList();
    }

    /** For the scripted checks: writes a greybox shape as a model. */
    public void writeModelForCheck(String object, String name) {
        writeModel(List.of(numberOf(object)), name, true);
    }

    /** For the scripted checks: puts an asset in place of a greybox shape, fitted to its size. */
    public void replaceForCheck(String object, String asset) {
        map.greybox().replace(List.of(numberOf(object)), asset);
        finishChange();
    }

    private int numberOf(String object) {
        return map.document().state().items().stream().filter(item -> item.name().equals(object)).findFirst()
                .orElseThrow().number();
    }

    /** For the scripted checks: the shape of an object as it is in the file, or null. */
    public String shapeForCheck(String name) {
        return map.document().state().items().stream().filter(item -> item.name().equals(name)).findFirst()
                .map(item -> MapDocument.value(item.json(), MapDocument.SHAPE)).map(PrefabFiles::inline).orElse(null);
    }

    /** For the scripted checks: where a dot of the selected object is in the scene view, or null. */
    public float[] dotForCheck(int index) {
        List<ShapeHandles.Dot> dots = ShapeHandles.of(world, map.mainEntity());
        if (index >= dots.size()) {
            return null;
        }
        Vector2 at = tools.onScreen(dots.get(index).at());
        return new float[] {view.x() + at.x, view.y() + at.y, dots.get(index).distance()};
    }

    /** For the scripted checks: what picture the selected reflection probe names, or null. */
    public String probeForCheck() {
        ReflectionProbe probe = map == null || map.mainEntity() == World.NONE ? null
                : world.get(map.mainEntity(), ReflectionProbe.class);
        return probe == null ? null : probe.picture;
    }

    /** For the scripted checks: the chrome ball in a reflection probe comes or goes. */
    public void chromeForCheck(boolean on) {
        map.showChrome(on);
    }

    /** For the scripted checks: where the selected object is on the window. */
    public float[] onScreenForCheck() {
        Vector2 at = tools.onScreen(world.transforms().getWorldPosition(map.mainEntity(), new Vector3()));
        return new float[] {view.x() + at.x, view.y() + at.y};
    }

    /** For the scripted checks: moves the selected object. */
    public void moveForCheck(float x, float y, float z) {
        once(() -> map.moveTo(x, y, z));
    }

    /** For the scripted checks: how many point lights there are and reach the object lit by most. */
    public int[] lightsForCheck() {
        LightCount lights = map.lightCount();
        return new int[] {lights.allPoints(), lights.points()};
    }

    /** For the scripted checks: what the open environment is shown in, and its text. */
    public String environmentForCheck() {
        return environment == null ? null : environment.map() + "\n"
                + EnvironmentDocument.text(environment.document().content());
    }

    /** For the scripted checks: a value of a material as the game has it. */
    public float materialForCheck(String id, String param) {
        return renderer.materials().get(id).getFloat(param);
    }

    /** For the scripted checks: what paints the open tile map. */
    public void paintForCheck(String tool, String group, String piece, int storey) {
        tiles.paintWith(group, piece);
        tiles.tool(TileStroke.Tool.valueOf(tool));
        tiles.storey(storey - tiles.storey());
    }

    /** For the scripted checks: where a place of the open tile map is in the window, counted in cells. */
    public float[] cellForCheck(float x, float z) {
        Vector2 at = tools.onScreen(tiles.at(x, z));
        return new float[] {view.x() + at.x, view.y() + at.y};
    }

    /** For the scripted checks: the open tile map or tile set as it would be saved. */
    public String tilesForCheck() {
        return tiles != null ? tiles.document().text().get() : tileSet != null ? tileSet.document().text().get() : null;
    }

    /** For the scripted checks: what is wrong with the open tile map or set. */
    public List<String> tileProblemsForCheck() {
        return tiles != null ? tiles.problems() : tileSet.problems();
    }

    /** For the scripted checks: a tile map or set as the buttons make it. */
    public void createTilesForCheck(String name, String set) {
        createTiles(name, set);
    }

    /**
     * For the scripted checks: milliseconds until a stroke on 10,000 cells shows, until it is undone, and what showing
     * all took. The tile map is as before then.
     */
    public double[] largeTilesForCheck() {
        TileMapDocument open = tiles.document();
        int storey = tiles.storey();
        TileState before = open.content();
        TileState.Painter all = before.paint();
        TileShapes.rectangle(100, 100, 199, 199, storey).forEach(p -> all.set(p, "floor"));
        long start = System.nanoTime();
        open.show(all.done());
        tiles.follow();
        double first = (System.nanoTime() - start) / 1e6;
        double[] worst = new double[2];
        for (int i = 0; i < 20; i++) {
            int x = 105 + i * 4;
            start = System.nanoTime();
            once(() -> changeTiles("large", "Paint", state -> state.paint()
                    .set(new TileState.Place(TileState.CELLS, x, x, storey), "grass").done()));
            tiles.follow();
            long shown = System.nanoTime();
            open.history.undo();
            tiles.follow();
            worst[0] = Math.max(worst[0], (shown - start) / 1e6);
            worst[1] = Math.max(worst[1], (System.nanoTime() - shown) / 1e6);
        }
        open.show(before);
        tiles.follow();
        return new double[] {worst[0], worst[1], first};
    }

    /** For the scripted checks: a new terrain as the button makes it. */
    public void createTerrainForCheck(String name, int cells, float spacing) {
        createTerrain(name, new TerrainEditor.Size(cells, spacing), -40f, 160f, 0f, 4f);
    }

    /** For the scripted checks: what the Land panel does; the names of its problems for {@code CHECK} (F3-184). */
    public List<String> landForCheck(String what, int x, int z) {
        Lands.Place shown = lands.of(pieceShown());
        Lands.Place at = new Lands.Place(shown.land(), x, z);
        switch (what) {
            case "GROUND" -> openGround(at);
            case "OLD" -> {
                List<String> out = new ArrayList<>();
                for (int i = 0; i < shown.land().across() * shown.land().down(); i++) {
                    landPanel.follow(shown.land());
                }
                for (int i = 0; i < shown.land().across() * shown.land().down(); i++) {
                    int px = i % shown.land().across();
                    int pz = i / shown.land().across();
                    if (landPanel.isOld(shown.land(), px, pz)) {
                        out.add(px + "-" + pz);
                    }
                }
                return out;
            }
            case "CHECK" -> {
                return LandFiles.problems(context.assets(), shown.land());
            }
            default -> landWork(LandPanel.Work.valueOf(what), at);
        }
        return List.of();
    }

    public void createLandForCheck(String name, int side, int metres) {
        createLand(new LandFiles.New(name, side, side, metres, 1f, -40f, 60f, 0f, 3f, null, "env.day"));
    }

    /** For the scripted checks: sets the brush, or asks for a height or whether it rains. */
    public float terrainForCheck(String what, float... values) {
        return terrain.check(what, values);
    }

    /** For the scripted checks: a kind of grass, a tree of a model or a prefab for the brushes of the open terrain. */
    public void plantForCheck(String what, String asset) {
        terrain.planting().add(TerrainPlanting.What.valueOf(what), asset, what.equals("GRASS") ? null : asset);
        finishChange();
    }

    /** For the scripted checks: where a place of the world is in the window. */
    public float[] pointForCheck(float x, float y, float z) {
        Vector2 at = tools.onScreen(new Vector3(x, y, z));
        return new float[] {view.x() + at.x, view.y() + at.y};
    }

    /** For the scripted checks: where a place of the open terrain is in the window, in metres from its middle. */
    public float[] groundForCheck(float x, float z) {
        Vector2 at = tools.onScreen(terrain.at(x, z));
        return new float[] {view.x() + at.x, view.y() + at.y};
    }

    /**
     * For the scripted checks: the most milliseconds until a dab of 20 m shows, one of 100 m, and until a stroke is
     * undone. The terrain is as before then.
     */
    public double[] terrainTimesForCheck() {
        TerrainDocument open = terrain.document();
        double[] worst = new double[3];
        for (int i = 0; i < 20; i++) {
            for (int k = 0; k < 2; k++) {
                float at = open.content().sizeX() / 2f + i * 3f - 30f;
                HeightBrush brush = new HeightBrush(k == 0 ? 10f : 50f, 0.2f, false);
                long start = System.nanoTime();
                HeightField field = new HeightField(open.content());
                brush.raise(field, at, at, 0.5f);
                TerrainState now = field.done();
                once(() -> changeTerrain("times", "Raise", state -> now));
                terrain.follow();
                long shown = System.nanoTime();
                open.history.undo();
                terrain.follow();
                worst[k] = Math.max(worst[k], (shown - start) / 1e6);
                worst[2] = Math.max(worst[2], (System.nanoTime() - shown) / 1e6);
            }
        }
        return worst;
    }

    /** For the scripted checks: looks at everything from there. */
    public void lookForCheck(float yaw, float pitch) {
        fly.setFlat(false);
        fly.yaw = yaw;
        fly.pitch = pitch;
        frameAll();
    }

    /** The same, at a place of the scene and from this far away. */
    public void lookForCheck(float yaw, float pitch, float x, float y, float z, float away) {
        fly.setFlat(false);
        fly.yaw = yaw;
        fly.pitch = pitch;
        all.set(new Vector3(x - away / 4f, y - away / 4f, z - away / 4f), new Vector3(x + away / 4f, y + away / 4f,
                z + away / 4f));
        frame(all);
    }

    public void createTileSetForCheck(String name) {
        createTileSet(name);
    }

    public void guessForCheck(String text) {
        once(() -> tileSet.guess(text));
    }

    public void stampForCheck(String name, boolean save) {
        if (save) {
            tiles.saveStamp(name);
        } else {
            tiles.useStamp(name);
        }
    }

    /** For the scripted checks: how many parts the scene has, which is worked in, and their looks and directions. */
    public String viewsForCheck() {
        SceneViews.Kept now = views.keep();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < now.count(); i++) {
            out.add(SceneViews.name(now.flies().get(i)) + " " + SceneViews.name(now.looks().get(i)));
        }
        return now.active() + " of " + out + (views.showsCamera() ? " with a camera" : "");
    }

    public SceneState stateForCheck() {
        MapDocument.Item main = map.main();
        return new SceneState(map.selection().stream().map(n -> map.tree().item(n).name()).toList(),
                main == null ? null : main.numbers("position"), main == null ? null : main.numbers("rotation"),
                main == null ? null : main.numbers("scale"), main == null ? null : main.parent(),
                tools.mode().name(), (int) map.document().state().items().stream()
                .filter(item -> map.isHidden(item.number())).count(), fly.flat, fly.yaw, fly.pitch, fly.distance,
                fly.focus(new Vector3()));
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

    /** The warnings of the open map. */
    public List<String> warningsForCheck() {
        return map.warnings();
    }

    /** The "Go to the target" button. */
    public void goToTargetForCheck() {
        map.goToTarget();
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
        renderer.setJoinFixed(false);   // here everything moves (F3-159)
        grass = new TerrainPlantSystem(world, renderer);
        select.accept(World.NONE);
        PerspectiveCamera camera = renderer.camera();
        gamePosition.set(camera.position);
        gameDirection.set(camera.direction);
        gameUp.set(camera.up);
        gameFieldOfView = camera.fieldOfView;
        gameNear = camera.near;
        gameFar = camera.far;
        camera.fieldOfView = FIELD_OF_VIEW;
        camera.near = 0.1f;
        camera.far = 1000f;
        gameEnvironment = renderer.environment().current();
        gameOverlay = context.debug().isVisible();
        context.debug().setVisible(true);   // the grid, the markers and the selection are debug shapes
        usePostEffects(postEffects);
        fly.applyTo(camera);
        views.open(renderer);
        shapeHandles = new ShapeHandles();
        tools = new SceneTools(camera, view, fly, settings, new Things());
        if (map != null) {   // it was open when the editor closed
            document = new EditDocument(world, map.document().id());
            map.enter(world);
            changedOnDisk = !Objects.equals(readFile(), file().onDisk);
        }
        areas = new EnvironmentAreaSystem(world, renderer.environment(), camera);
        world.addSystem(areas);
        effectSources = new EffectSourceSystem(world, context.particles());
        world.addSystem(effectSources);
        world.addSystem(new TrailSystem(world, context.particles()));
        world.addSystem(new EffectStage.Mover(world, () -> effect == null ? null : effect.stage));
        restoreInWorld();
    }

    void exited() {
        tools.end(false);
        finishChange();
        renderer.setFlatView(0f);
        renderer.setJoinFixed(true);
        restoring = keep();   // the file stays open, with its undo steps
        restoring.editing = false;
        views.close();
        surfaces = null;
        figure = null;
        gameView = 0f;
        PerspectiveCamera camera = renderer.camera();
        camera.position.set(gamePosition);
        camera.direction.set(gameDirection);
        camera.up.set(gameUp);
        camera.fieldOfView = gameFieldOfView;
        camera.near = gameNear;
        camera.far = gameFar;
        closeFile();   // an environment's preview goes before the game's own is shown
        renderer.environment().show(gameEnvironment);
        renderer.environment().clearOver();
        context.debug().setVisible(gameOverlay);
        usePostEffects(true);
        usePartsAgain();
        asOnPhones(false);
        select.accept(World.NONE);
        context.input().releaseAll();   // keys held in the editor must not act in the game
        problems.clear();
        document = null;
        previews = null;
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
        if (!flying && !panning && !dragging && !tools.isActive() && question == null && !ImGui.isAnyMouseDown()) {
            gameView = views.follow(gameView);
        }
        moveCamera();
        lands.follow();
        if (aroundChanged) {
            aroundChanged = false;
            showAround();
        }
        followMaterials();
        followEnvironments();
        followEffects();
        followGraphs();
        followTiles();
        followPrefab();
        followMap();
        growGrass();
        PerspectiveCamera camera = renderer.camera();
        camera.fieldOfView = gameView > 0f ? gameView : FIELD_OF_VIEW;
        fly.applyTo(camera);
        renderer.setFlatView(fly.flatHeight(camera.fieldOfView));
        views.place(camera, world.entityCount());
        views.placeCamera(world, selected(), surfaces(), gameDirection, gameFieldOfView);
        shapes();
        waitForPrefab();
        waitForProbe();
        waitForModel();
    }

    void assetReloaded(AssetReloaded event) {
        if (!landWritten.isEmpty() && landWritten.remove(context.assets().path(event.id())) && landWritten.isEmpty()
                && terrain != null && terrain.document() instanceof LandDocument) {
            changedOnDisk = true;   // the ground anew, with what the Land panel wrote
        }
        if (document == null) {
            return;
        }
        if (looksOnly()) {
            if (event.id().equals(file().id())) {
                fileChanged();
            }
        } else if (prefab != null) {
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
                aroundChanged = around != null;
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
        if (terrain != null && terrain.document() instanceof LandDocument its) {
            groundAt = lands.of(terrain.host().map());
            openTerrain(ofLand(its.id()), false);
            return;
        }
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
                if ("material".equals(context.assets().type(asset))) {
                    openMaterial(at(new MaterialDocument(asset, context.assets().get(asset, JsonValue.class)),
                            context.assets().path(asset), false), frame);
                    return;
                }
                if ("environment".equals(context.assets().type(asset))) {
                    openEnvironment(at(new EnvironmentDocument(asset, context.assets().get(asset, JsonValue.class)),
                            context.assets().path(asset), false), frame);
                    return;
                }
                if (isEffect(context.assets(), asset)) {
                    openEffect(at(new EffectDocument(asset, "trail".equals(context.assets().type(asset)),
                            context.assets().get(asset, JsonValue.class)), context.assets().path(asset), false),
                            frame);
                    return;
                }
                if (ShaderGraphDocument.isGraph(context.assets(), asset, assetsDir())) {
                    ShaderGraphDocument its = ShaderGraphDocument.open(context.assets(), asset, assetsDir(),
                            graphTypes());
                    openGraph(at(its, its.path, false), frame);
                    return;
                }
                if (TileView.isTileMap(context.assets(), asset)) {
                    openTiles(at(new TileMapDocument(asset, context.assets().get(asset, JsonValue.class)),
                            context.assets().path(asset), false), frame);
                    return;
                }
                if (TileView.isTileSet(context.assets(), asset)) {
                    openTileSet(at(new TileSetDocument(asset, context.assets().get(asset, JsonValue.class)),
                            context.assets().path(asset), false), frame);
                    return;
                }
                if (LandDocument.isLand(context.assets(), asset)) {
                    openTerrain(ofLand(asset), frame);
                    return;
                }
                if (MapEditor.isTerrain(context.assets(), asset)) {
                    openTerrain(at(TerrainDocument.of(context.assets(), asset), context.assets().path(asset), false),
                            frame);
                    return;
                }
                if (isDungeon(context.assets(), asset)) {
                    openDungeon(at(new DungeonDocument(asset, context.assets().get(asset, JsonValue.class)),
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
        next.share(files.undoMemory());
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

    // ---- Materials (F3-107) ----

    private void openMaterial(MaterialDocument next, boolean frame) {
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, next.id());
        schema();   // makes the panel whose text fields and lists it uses
        material = new MaterialEditor(next, context.assets(), renderer.materials(), prefabPanel, this::changeMaterial);
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
        material.follow();
        document.add(material.show(world));
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    private void showMaterialAgain() {
        int old = document.entity(0);
        document.replace(0, material.show(world));
        world.destroy(old);
        select.accept(World.NONE);
    }

    /** Shows the open material on this model (scripted checks). */
    public void showMaterialOn(String asset) {
        material.showOn(asset);
        showMaterialAgain();
    }

    private void changeMaterial(String key, String label, UnaryOperator<JsonValue> change) {
        MaterialDocument open = material.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    // ---- Shader graphs (F3-119) ----

    private GraphTypes graphTypes() {
        if (graphTypes == null) {
            graphTypes = GraphTypes.read();
        }
        return graphTypes;
    }

    private void openGraph(ShaderGraphDocument next, boolean frame) {
        startOther(next.id());
        graph = new GraphEditor(next, graphTypes(), context.assets(), renderer, prefabPanel,
                new GraphCanvas.Changes() {
                    @Override
                    public void change(String key, String label, UnaryOperator<ShaderGraph> change) {
                        changeGraph(key, label, change);
                    }

                    @Override
                    public void done() {
                        finishChange();
                    }
                });
        showGraph();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    private void showGraph() {
        select.accept(World.NONE);
        document.close();
        graph.follow(0f);   // the shader first: its things name it
        IntArray made = graph.show(world);
        for (int i = 0; i < made.size; i++) {
            document.add(made.get(i));
        }
    }

    private void changeGraph(String key, String label, UnaryOperator<ShaderGraph> change) {
        ShaderGraphDocument open = graph.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    private void followGraphs() {
        if (graph != null) {
            graph.follow(context.time().delta());
            if (graph.isAgain()) {
                showGraph();
            }
        }
        shownGraphs.removeIf(id -> {
            if (graph != null && graph.document().id().equals(id)) {
                return true;
            }
            if (files.hasUnsaved(id)) {
                return false;
            }
            if (context.assets().contains(id)) {
                renderer.materials().previewShader(id, null, Map.of());
            }
            return true;
        });
    }

    private void newGraph() {
        if (ImGui.button("New shader")) {
            newName.set("");
            beginsAs = 0;
            ImGui.openPopup("newGraph");
        }
        ImGui.setItemTooltip("a shader or a post effect made of nodes");
        if (!ImGui.beginPopup("newGraph")) {
            return;
        }
        List<String> begins = new ArrayList<>(List.of("an empty surface", "an empty post effect"));
        ReadyGraphs.ALL.forEach(r -> begins.add(r.title()));
        if (graph != null) {
            begins.add("a copy of " + graph.document().id());
        }
        ImGui.setNextItemWidth(200f);
        if (ImGui.beginCombo("begins as", begins.get(Math.min(beginsAs, begins.size() - 1)))) {
            for (int i = 0; i < begins.size(); i++) {
                if (ImGui.selectable(begins.get(i), i == beginsAs)) {
                    beginsAs = i;
                }
            }
            ImGui.endCombo();
        }
        ImGui.setNextItemWidth(200f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        String wrong = newFileProblem(name, "shader." + name, ShaderGraphDocument.FOLDER,
                ShaderGraphDocument.ENDING);
        ImGui.textDisabled(wrong != null ? wrong : "shader." + name);
        ImGui.beginDisabled(wrong != null);
        if (ImGui.button("Create")) {
            createGraph(name, beginsAs);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    /** @param as 0 and 1 are empty, then the ready ones, then the open one */
    private void createGraph(String name, int as) {
        boolean ready = as >= 2 && as < 2 + ReadyGraphs.ALL.size();
        ShaderGraph its = ready ? ReadyGraphs.ALL.get(as - 2).graph() : as < 2 ? ShaderGraph.empty(as == 1)
                : graph.document().content();
        ShaderGraphDocument made = at(new ShaderGraphDocument("shader." + name, graphTypes(), its),
                ShaderGraphDocument.FOLDER + name + ShaderGraphDocument.ENDING, true);
        try {
            if (ready) {
                ReadyEffects.bring(ReadyGraphs.ALL.get(as - 2).json(), context.assets(), assetsDir(), made.manifest);
            }
        } catch (IOException e) {
            error = "Cannot write the pictures of " + made.id() + ": " + e.getMessage();
            return;
        }
        createdTilesIn = null;
        create(made);
    }

    /** A material with the open graph's shader; opens when the game has loaded it. */
    private void createMaterialOfGraph(String name) {
        MaterialDocument made = at(new MaterialDocument("material." + name,
                graph.materialJson(graph.document().id())), "materials/" + name + ".material.json", true);
        try {
            made.save(assetsDir());
            createdMaterial = made.id();
        } catch (IOException e) {
            error = "Cannot write " + made.path + ": " + e.getMessage();
        }
    }

    /** For the scripted checks: what the mouse and the buttons do. */
    public void graphForCheck(String what, String name, String value) {
        ShaderGraph now = graph == null ? null : graph.document().content();
        switch (what) {
            case "new" -> createGraph(name, Integer.parseInt(value));
            case "add" -> graph.canvas.add(now, name, 0, null, false);
            case "choose" -> graph.canvas.choose(Integer.parseInt(value));
            case "word" -> {
                graph.change(graph.canvas.node(), name, "Change " + name, n -> n.with(name, value));
                finishChange();
            }
            case "value" -> {
                List<Float> numbers = new ArrayList<>();
                for (String each : value.split(" ")) {
                    numbers.add(Float.parseFloat(each));
                }
                graph.change(graph.canvas.node(), name, "Change " + name, n -> n.with(name, numbers));
                finishChange();
            }
            case "light" -> {
                changeGraph("light", "Change the light", g -> g.lit(value));
                finishChange();
            }
            case "on" -> graph.on(value);
            case "copy" -> graph.canvas.copy(now);
            case "remove" -> graph.canvas.remove(now);
            case "all" -> graph.canvas.showAll();
            case "material" -> createMaterialOfGraph(name);
            default -> throw new IllegalArgumentException(what);
        }
    }

    /** For the scripted checks: puts a node at a place, one step. */
    public void graphMoveForCheck(int node, float x, float y) {
        changeGraph("move", "Move nodes", g -> g.with(g.node(node).at(x, y)));
        finishChange();
    }

    /** For the scripted checks: where a dot of a node, or its title without a name, is in the window. */
    public float[] graphPlaceForCheck(int node, String dot, boolean output) {
        return node == 0 ? graph.canvas.empty() : graph.canvas.screen(graph.document().content(), node, dot, output);
    }

    /** For the scripted checks: the mistakes, each as {@code <node>: <text>}. */
    public List<String> graphProblemsForCheck() {
        return graph.problems().stream().map(p -> p.node() + ": " + p.text()).toList();
    }

    /** For the scripted checks: the graph's file as it would be saved. */
    public String graphTextForCheck() {
        return graph.document().text().get();
    }

    /** For the scripted checks: how long the last change took to be compiled, in milliseconds. */
    public float graphMillisForCheck() {
        return graph.compileMillis();
    }

    /**
     * For the scripted checks: compiles a graph of each kind of node, and each choice, as the game would. Returns
     * what went wrong; one more line says how many there were.
     */
    public List<String> everyNodeForCheck() {
        List<String> out = new ArrayList<>();
        int count = 0;
        for (GraphTypes.Type type : graphTypes().all()) {
            List<String> choices = type.choices().isEmpty() ? List.of("") : List.copyOf(type.choices().keySet());
            for (String choice : choices) {
                for (boolean post : new boolean[] {false, true}) {
                    ShaderGraph one = GraphSample.of(graphTypes(), type, post, choice);
                    String phone = one == null ? "" : NodePictures.onPhones(new GraphCompiler(graphTypes())
                            .pictures(one));
                    if (!phone.isBlank()) {
                        out.add(type.id() + " " + choice + " on a phone: " + phone);
                    }
                    for (String light : one == null ? List.<String>of() : post ? List.of("pbr") : ShaderGraph.LIGHTS) {
                        GraphCompiler.Generated made = new GraphCompiler(graphTypes()).compile(one.lit(light),
                                "check");
                        Map<String, String> glsl = new HashMap<>();
                        glsl.put(GraphCompiler.fragmentId("check"), made.fragment().text());
                        if (made.vertex() != null) {
                            glsl.put(GraphCompiler.vertexId("check"), made.vertex().text());
                        }
                        made.problems().forEach(p -> out.add(type.id() + ": " + p.text()));
                        renderer.materials().previewShader("editor.check", new JsonReader().parse(made.file()), glsl)
                                .forEach(p -> out.add(type.id() + " " + choice + ": " + p));
                        count++;
                    }
                }
            }
        }
        renderer.materials().previewShader("editor.check", null, Map.of());
        out.add(count + " shaders");
        return out;
    }

    // ---- Effects and trails (F3-122) ----

    static boolean isEffect(Assets assets, String id) {
        return ("effect".equals(assets.type(id)) || "trail".equals(assets.type(id))) && assets.isLoaded(id);
    }

    private void openEffect(EffectDocument next, boolean frame) {
        if (map != null) {   // it can be played in it
            litMap = map.document().id();
            litMapJson = map.document().unsaved() ? PrefabDocument.copy(map.document().json()) : null;
        }
        startOther(next.id());
        effect = new EffectEditor(next, context.assets(), context.particles(), renderer, prefabPanel, litMap,
                litMapJson, this::changeEffect);
        aroundEffect();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    private void aroundEffect() {
        select.accept(World.NONE);
        document.close();
        IntArray made = effect.show(world, previews(), fly.focus(point));
        for (int i = 0; i < made.size; i++) {
            document.add(made.get(i));
        }
    }

    private void changeEffect(String key, String label, UnaryOperator<JsonValue> change) {
        EffectDocument open = effect.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    private void followEffects() {
        effectSources.enabled = showEffects;
        if (effect != null) {
            if (effect.isAgain()) {
                aroundEffect();
            }
            effect.follow(context.time().delta(), context.time().alpha());
        }
        shownEffects.entrySet().removeIf(each -> {
            if (effect != null && effect.document().id().equals(each.getKey())) {
                return true;
            }
            if (files.hasUnsaved(each.getKey())) {
                return false;
            }
            context.particles().preview().show(each.getKey(), each.getValue(), null);
            return true;
        });
    }

    private int beginsAs;

    private void newEffect() {
        if (ImGui.button("New effect")) {
            newName.set("");
            beginsAs = 0;
            ImGui.openPopup("newEffect");
        }
        ImGui.setItemTooltip("particles, trails and beams");
        if (!ImGui.beginPopup("newEffect")) {
            return;
        }
        List<String> begins = new ArrayList<>(List.of("an empty effect", "an empty trail or beam"));
        ReadyEffects.ALL.forEach(r -> begins.add(r.title() + (r.trail() ? " (trail)" : "")
                + (r.desktop() ? ", for desktop" : "")));
        if (effect != null) {
            begins.add("a copy of " + effect.document().id());
        }
        ImGui.setNextItemWidth(200f);
        if (ImGui.beginCombo("begins as", begins.get(Math.min(beginsAs, begins.size() - 1)))) {
            for (int i = 0; i < begins.size(); i++) {
                if (ImGui.selectable(begins.get(i), i == beginsAs)) {
                    beginsAs = i;
                }
            }
            ImGui.endCombo();
        }
        ImGui.setNextItemWidth(200f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        EffectDocument its = beginning(beginsAs, "new");
        String kind = its.type();
        String wrong = newFileProblem(name, kind + "." + name, kind + "s/", "." + kind + ".json");
        ImGui.textDisabled(wrong != null ? wrong : kind + "." + name);
        ImGui.beginDisabled(wrong != null);
        if (ImGui.button("Create")) {
            createEffect(name, beginsAs);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    /** @param as 0 and 1 are empty, then the ready ones, then the open one */
    private EffectDocument beginning(int as, String name) {
        boolean ready = as >= 2 && as < 2 + ReadyEffects.ALL.size();
        boolean copy = !ready && as >= 2;
        boolean trail = ready ? ReadyEffects.ALL.get(as - 2).trail() : copy ? effect.document().isTrail() : as == 1;
        JsonValue content = ready ? ReadyEffects.ALL.get(as - 2).content()
                : copy ? PrefabDocument.copy(effect.document().content()) : EffectDocument.empty(trail);
        return new EffectDocument((trail ? "trail." : "effect.") + name, trail, content);
    }

    private void createEffect(String name, int as) {
        EffectDocument made = beginning(as, name);
        at(made, made.type() + "s/" + name + "." + made.type() + ".json", true);
        try {
            ReadyEffects.bring(made.content(), context.assets(), assetsDir(), made.manifest);
        } catch (IOException e) {
            error = "Cannot write the pictures of " + made.id() + ": " + e.getMessage();
            return;
        }
        createdTilesIn = null;
        create(made);
    }

    /** For the scripted checks: what the buttons do. */
    public void effectForCheck(String what, String name, String value) {
        finishChange();
        switch (what) {
            case "new" -> createEffect(name, Integer.parseInt(value));
            case "set" -> effect.set(name, new JsonReader().parse("[" + value + "]").child);
            case "on" -> effect.module(name, true);
            case "off" -> effect.module(name, false);
            case "add" -> effect.once("Add an emitter", EffectDocument::add);
            case "rename" -> effect.once("Rename", root -> EffectDocument.rename(root, Integer.parseInt(value), name));
            case "choose" -> effect.choose(Integer.parseInt(value));
            case "at" -> effect.stage.show(Float.parseFloat(value));
            case "place" -> effect.around(value);
            case "motion" -> effect.motion(EffectStage.Motion.valueOf(value));
            case "as" -> effect.as(EffectStage.As.valueOf(value));
            case "speed" -> effect.stage.speed = Float.parseFloat(value);
            case "play" -> effect.stage.playing = true;
            default -> throw new IllegalArgumentException(what);
        }
        finishChange();
    }

    /** For the scripted checks: what is wrong with the open effect; null when nothing is. */
    public String effectProblemForCheck() {
        return effect.problem();
    }

    /** For the scripted checks: the effect as it would be saved. */
    public String effectTextForCheck() {
        return effect.document().text().get();
    }

    // ---- Environments (F3-124) ----

    private void openEnvironment(EnvironmentDocument next, boolean frame) {
        if (map != null) {   // it stays in sight
            litMap = map.document().id();
            litMapJson = map.document().unsaved() ? PrefabDocument.copy(map.document().json()) : null;
            frame = false;
        }
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, next.id());
        schema();   // makes the panel whose text fields and lists it uses
        environment = new EnvironmentEditor(next, context.assets(), renderer, prefabPanel, litMap, litMapJson,
                this::changeEnvironment);
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
        environment.enter();
        lightAgain();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    /** Makes what the open environment lights. */
    private void lightAgain() {
        select.accept(World.NONE);
        document.close();
        IntArray made = environment.show(world, previews());
        for (int i = 0; i < made.size; i++) {
            document.add(made.get(i));
        }
    }

    private void changeEnvironment(String key, String label, UnaryOperator<JsonValue> change) {
        EnvironmentDocument open = environment.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    private void followEnvironments() {
        if (environment != null) {
            environment.follow();
        }
        areas.enabled = map != null && showAreas;
        if (!areas.enabled) {
            renderer.environment().clearOver();
        }
        shownEnvironments.removeIf(id -> {
            if (environment != null && environment.document().id().equals(id)) {
                return true;
            }
            if (files.hasUnsaved(id)) {
                return false;
            }
            if (context.assets().contains(id)) {
                renderer.environment().preview(id, null);
            }
            return true;
        });
        if (createdEnvironment != null && canOpen(createdEnvironment)) {
            String id = createdEnvironment;
            createdEnvironment = null;
            files.open(id);
        }
    }

    /** Writes a new environment, like the open one if there is one; it opens once the game has taken it over. */
    private void newEnvironment() {
        if (ImGui.button("New environment")) {
            newName.set("");
            ImGui.openPopup("newEnvironment");
        }
        if (!ImGui.beginPopup("newEnvironment")) {
            return;
        }
        ImGui.text(environment == null ? "environments/" : "A copy of " + environment.document().id()
                + ": environments/");
        ImGui.setNextItemWidth(200f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        String id = "env." + name;
        boolean right = name.matches("[a-z][a-z0-9-]*");
        ImGui.textDisabled(!right ? "small letters, digits and -" : context.assets().contains(id)
                ? id + " exists" : id);
        ImGui.beginDisabled(!right || context.assets().contains(id));
        if (ImGui.button("Create")) {
            createEnvironment(name);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    /** What the button does; public for the scripted checks. */
    public void createEnvironment(String name) {
        String id = "env." + name;
        EnvironmentDocument made = at(new EnvironmentDocument(id, environment == null ? EnvironmentDocument.empty()
                : PrefabDocument.copy(environment.document().content())), "environments/" + name + ".env.json", true);
        try {
            made.save(assetsDir());
            createdEnvironment = id;
        } catch (IOException e) {
            error = "Cannot write " + made.path + ": " + e.getMessage();
        }
    }

    // ---- Tile maps and tile sets (F3-110) ----

    /** The tile map of this asset in the open map: the selected one, or the first; null for none. */
    private MapDocument.Item itemOf(String id) {
        MapDocument.Item main = map.tiles();
        if (main != null && main.text(MapDocument.TILES).equals(id)) {
            return main;
        }
        return map.document().state().items().stream().filter(i -> i.kind().equals(MapDocument.TILES)
                && i.text(MapDocument.TILES).equals(id)).findFirst().orElse(null);
    }

    private void openTiles(TileMapDocument next, boolean frame) {
        TileMapEditor.Host host = tileHosts.get(next.id());
        MapDocument.Item item = map == null ? null : itemOf(next.id());
        if (item != null) {
            host = new TileMapEditor.Host(map.document().id(),
                    map.document().unsaved() ? PrefabDocument.copy(map.document().json()) : null, item.name());
            frame = false;
        } else if (host != null) {
            host = context.assets().contains(host.map()) && isMap(context.assets(), host.map())
                    ? new TileMapEditor.Host(host.map(), files.changed(host.map()), host.item()) : null;
        }
        startOther(next.id());
        tiles = new TileMapEditor(next, context.assets(), previews(), prefabPanel, host, files::changed, assetsDir(),
                this::changeTiles);
        IntArray made = tiles.show(world);
        for (int i = 0; i < made.size; i++) {
            document.add(made.get(i));
        }
        if (tiles.host() != null) {
            tileHosts.put(next.id(), new TileMapEditor.Host(tiles.host().map(), null, tiles.item()));
            try {
                renderer.environment().show(tiles.environment());
            } catch (RuntimeException e) {
                LOG.warn("The environment of " + tiles.host().map() + " cannot be shown: " + e.getMessage());
            }
        }
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    private void openTerrain(TerrainDocument next, boolean frame) {
        TerrainEditor.Host host = null;
        MapDocument.Item item = map == null ? null : map.terrain();
        String before = terrainHosts.get(next.id());
        Lands.Place place = null;
        if (next instanceof LandDocument its) {
            String from = landHost != null ? landHost : map != null ? map.document().id() : before;
            landHost = null;
            LandDocument.Piece piece = from == null ? null : its.ofMap(from);
            boolean there = map != null && piece != null && piece.map().equals(map.document().id());
            piece = piece != null ? piece : its.middle();
            place = lands.of(piece.map());
            if (place == null) {
                throw new IllegalArgumentException("its file has problems; the log names them");
            }
            host = new TerrainEditor.Host(piece.map(), there ? map.document().unsaved()
                    ? PrefabDocument.copy(map.document().json()) : null : files.changed(piece.map()));
            frame = !there;
        } else if (item != null && item.text(MapDocument.TERRAIN).equals(next.id())) {
            host = new TerrainEditor.Host(map.document().id(),
                    map.document().unsaved() ? PrefabDocument.copy(map.document().json()) : null);
            frame = false;
        } else if (before != null && context.assets().contains(before) && isMap(context.assets(), before)) {
            host = new TerrainEditor.Host(before, files.changed(before));
        }
        startOther(next.id());
        terrain = new TerrainEditor(next, context.assets(), previews(), host, files, assetsDir(),
                prefabPanel, (entity, box) -> renderer.picking().bounds(world, entity, box), this::changeTerrain);
        terrain.of(place);
        document.add(terrain.show(world));
        if (terrain.host() != null) {
            terrainHosts.put(next.id(), terrain.host().map());
            try {
                renderer.environment().show(terrain.environment());
            } catch (RuntimeException e) {
                LOG.warn("The environment of " + terrain.host().map() + " cannot be shown: " + e.getMessage());
            }
        }
        clearFog();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    // ---- Lands (F3-184) ----

    /** What an open file says with its changes; a piece's terrain also when the ground of its land is open. */
    private JsonValue changed(String id) {
        JsonValue its = files.changed(id);
        if (its != null) {
            return its;
        }
        for (String land : lands.ids()) {
            if (files.document(land) instanceof LandDocument open && open.unsaved() && open.ofTerrain(id) != null) {
                return open.whole(id);
            }
        }
        return null;
    }

    /** The pieces round the one that is wanted, or round the land's middle. */
    private LandDocument ofLand(String id) {
        landHost = groundAt == null ? null : groundAt.map();
        Land its = lands.read(id);
        if (its == null) {
            throw new IllegalArgumentException("it is no land that can be used; the log says why");
        }
        Lands.Place at = groundAt != null && groundAt.land().asset().equals(id) ? groundAt
                : new Lands.Place(its, its.across() / 2, its.down() / 2);
        groundAt = null;
        return at(LandDocument.of(context.assets(), id, at.x(), at.z()), context.assets().path(id), false);
    }

    /** Whether the ground is wanted of another place than what is open; not when that has changes. */
    private boolean isElsewhere(LandDocument open) {
        boolean out = groundAt != null && open.ofMap(groundAt.map()) == null;
        if (out && open.unsaved()) {
            error = "The ground is open at another place of " + open.id() + " and has changes there: save it first";
            out = false;
        }
        landHost = groundAt == null || out ? null : groundAt.map();   // seen from there
        groundAt = out ? groundAt : null;
        return out;
    }

    /** Opens the ground round a piece. */
    private void openGround(Lands.Place place) {
        groundAt = place;
        if (terrain != null && terrain.document() instanceof LandDocument open && open.id().equals(place.land()
                .asset())) {
            if (terrain.host().map().equals(place.map())) {
                groundAt = null;
            } else if (isElsewhere(open)) {
                openTerrain(ofLand(open.id()), true);
            } else if (error == null) {
                openTerrain(open, true);
            }
            return;
        }
        files.open(place.land().asset());
    }

    /** The neighbours of the open map, when it is a piece of a land; again when a file of theirs changed. */
    private void showAround() {
        lands.follow();
        Lands.Place place = map == null ? null : lands.of(map.document().id());
        if (around != null) {
            around.clear();
            around = null;
            aroundThings.clear();
        }
        if (place != null && landPanel.showsNeighbours()) {
            around = new Lands.Around(world, context.assets(), previews(), this::changed);
            IntArray all = new IntArray();
            world.entities(all);
            aroundThings.addAll(all);
            around.show(place, true, Lands.eight(place));
            IntSet before = new IntSet(aroundThings);
            aroundThings.clear();
            all.clear();
            world.entities(all);
            for (int i = 0; i < all.size; i++) {
                if (!before.contains(all.get(i))) {
                    aroundThings.add(all.get(i));
                }
            }
        }
    }

    private void landPanel(boolean shown) {
        LandDocument open = terrain != null && terrain.document() instanceof LandDocument its ? its : null;
        Lands.Place place = map != null ? lands.of(map.document().id()) : open == null ? null
                : lands.of(terrain.host().map());
        landPanel.draw(shown ? place : null, open, new LandPanel.Host() {
            @Override
            public void openMap(String id) {
                files.open(id);
            }

            @Override
            public void openGround(Lands.Place at) {
                settle(() -> Editor.this.openGround(at));
            }

            @Override
            public boolean isUnsaved(Land land) {
                return Editor.this.isUnsaved(land);
            }

            @Override
            public boolean isUnsaved(String its) {
                return isFile() && file().id().equals(its) && file().unsaved() || files.hasUnsaved(its);
            }

            @Override
            public String cannotSave() {
                return assetsDir() == null ? "The game's files are not known here" : null;
            }

            @Override
            public void run(LandPanel.Work work, Lands.Place at) {
                settle(() -> landWork(work, at));
            }

            @Override
            public void neighbours() {
                showAround();
            }

            @Override
            public String nameProblem(String name) {
                String wrong = newFileProblem(name, "land." + name, LandDocument.FOLDER + name + "/",
                        LandDocument.ENDING);
                return wrong != null ? wrong : context.assets().contains("terrain." + name)
                        ? "There is a terrain." + name + " already" : null;
            }

            @Override
            public List<String> environments() {
                return context.assets().ids().stream().filter(id -> "environment".equals(context.assets().type(id)))
                        .sorted().toList();
            }

            @Override
            public void create(LandFiles.New made) {
                createLand(made);
            }

            @Override
            public void choosePicture(java.util.function.Consumer<Path> then) {
                files.chooseFile("Greyscale picture of the land's heights", null, List.of("png", "raw", "r16"), then);
            }
        });
    }

    /** Whether a map or the ground of a land has changes that only the editor knows. */
    private boolean isUnsaved(Land land) {
        if (isFile() && file().unsaved() && (file().id().equals(land.asset()) || lands.of(file().id()) != null
                && lands.of(file().id()).land().asset().equals(land.asset())) || files.hasUnsaved(land.asset())) {
            return true;
        }
        for (int i = 0; i < land.across() * land.down(); i++) {
            String its = land.map(i % land.across(), i / land.across());
            if (its != null && files.hasUnsaved(its)) {
                return true;
            }
        }
        return false;
    }

    private void createLand(LandFiles.New made) {
        try {
            LandFiles.create(assetsDir(), context.config().assetManifest, made);
            createdTilesIn = null;
            createdTiles = "map." + made.name() + "-" + made.across() / 2 + "-" + made.down() / 2;
            LOG.info("Made " + made.id() + " with " + made.across() * made.down() + " pieces");
        } catch (IOException | RuntimeException e) {
            LOG.error("Cannot make " + made.id(), e);
            landPanel.say("The land was not made: " + e.getMessage());
        }
    }

    /** What the Land panel's buttons do with files. */
    private void landWork(LandPanel.Work work, Lands.Place at) {
        Land land = at.land();
        String manifest = context.config().assetManifest;
        try {
            List<String> written = switch (work) {
                case BAKE -> LandFiles.bake(assetsDir(), manifest, context.assets(), land);
                case MEND -> LandFiles.mend(assetsDir(), context.assets(), land);
                case CHECK -> {
                    landPanel.found(LandFiles.problems(context.assets(), land));
                    yield List.of();
                }
                case MAKE -> {
                    LandFiles.piece(assetsDir(), manifest, context.assets(), land, at.x(), at.z());
                    createdTilesIn = null;
                    createdTiles = "map." + MapDocument.stem(land.asset()) + "-" + at.x() + "-" + at.z();
                    yield List.of(createdTiles);
                }
                case GIVE -> give(at);
            };
            written.forEach(file -> LOG.info("Wrote " + file));
            if (!written.isEmpty() && work != LandPanel.Work.GIVE) {
                if (files.document(land.asset()) instanceof LandDocument its) {
                    its.isOld = true;
                }
                landWritten.addAll(written);
            }
            if (work != LandPanel.Work.CHECK) {
                landPanel.found(null);
                landPanel.say(work == LandPanel.Work.BAKE && written.isEmpty() ? "The far view was up to date"
                        : written.isEmpty() ? "Nothing had to change" : "Wrote " + written.size() + " file"
                        + (written.size() == 1 ? "" : "s"));
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Land: " + e.getMessage());
            landPanel.say(e.getMessage());
        }
    }

    /** Moves things of the open map that stand in a neighbour into that; both are saved. */
    private List<String> give(Lands.Place at) throws IOException {
        MapDocument from = map.document();
        Land land = at.land();
        float size = land.pieceSize();
        List<MapDocument.Item> roots = LandFiles.outside(from.state(), size / 2f);
        Map<Lands.Place, List<MapDocument.Item>> there = new LinkedHashMap<>();
        for (MapDocument.Item item : roots) {
            float[] p = item.numbers("position");
            Lands.Place to = new Lands.Place(land, at.x() + Math.round(p[0] / size), at.z() + Math.round(p[2] / size));
            if (to.map() != null) {
                there.computeIfAbsent(to, k -> new ArrayList<>()).add(item);
            }
        }
        List<String> out = new ArrayList<>();
        MapDocument.State left = from.state();
        for (Map.Entry<Lands.Place, List<MapDocument.Item>> each : there.entrySet()) {
            Lands.Place to = each.getKey();
            if (files.hasUnsaved(to.map())) {
                throw new IOException("Save " + to.map() + " first: it has changes of its own");
            }
            String path = context.assets().path(to.map());
            MapDocument its = new MapDocument(to.map(), new JsonReader().parse(PrefabFiles.read(assetsDir(), path)));
            its.show(LandFiles.given(its, from.state(), each.getValue(), (at.x() - to.x()) * size, (at.z() - to.z())
                    * size));
            PrefabFiles.save(assetsDir(), path, its.text().get());
            out.add(path);
            left = left.without(LandFiles.withChildren(from.state(), each.getValue()).stream()
                    .map(MapDocument.Item::number).toList());
        }
        if (!out.isEmpty()) {
            MapDocument.State now = left;
            once(() -> changeMap("give", "Give to the neighbours", state -> now));
            save();
            out.add(from.path);
        }
        return out;
    }

    private void changeTerrain(String key, String label, UnaryOperator<TerrainState> change) {
        TerrainDocument open = terrain.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    /** A stroke has ended: the map's objects follow the ground, and both are one step. */
    private void endTerrainStep() {
        TerrainDocument open = terrain.document();
        TerrainState before = open.stepStart();
        Edit edit = open.takeStep();
        if (edit == null) {
            return;
        }
        MapDocument around = terrain.host() != null
                && files.document(terrain.host().map()) instanceof MapDocument its ? its : null;
        MapDocument.State moved = around == null ? null : terrain.moved(around.state(), before);
        if (moved == null) {
            open.history.record(edit);
            return;
        }
        Map<EditHistory, Edit> parts = new LinkedHashMap<>();
        parts.put(open.history, edit);
        parts.put(around.history, around.edit(around.state(), moved, "Keep on the ground"));
        EditHistory.runTogether(parts);
        terrain.changedAround();
    }

    private void newTerrain() {
        if (nameTerrain) {
            nameTerrain = false;
            newName.set("");
            newTerrainSize = new TerrainEditor.Size(256, 1f);
            newTerrain[0] = -40f;
            newTerrain[1] = 160f;
            newTerrain[2] = 0f;
            newTerrain[3] = 0f;
            ImGui.openPopup("New terrain###newTerrain");
        }
        if (!ImGui.beginPopupModal("New terrain###newTerrain", ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.setNextItemWidth(240f);
        ImGui.inputTextWithHint("##name", "name", newName);
        newTerrainSize = TerrainEditor.Size.choose(newTerrainSize);
        String[] names = {"lowest height, m", "highest height, m", "begins at, m", "hills of, m"};
        String[] tips = {"How deep it can be dug", "How high it can grow; a smaller range is finer",
            "The height of the flat ground, where Erase goes back to", "Some hills to begin with; 0 for flat ground"};
        for (int i = 0; i < names.length; i++) {
            newTerrainValue[0] = newTerrain[i];
            ImGui.setNextItemWidth(160f);
            if (ImGui.dragFloat(names[i], newTerrainValue, 0.5f, i < 3 ? -2000f : 0f, 2000f, "%.1f")) {
                newTerrain[i] = newTerrainValue[0];
            }
            ImGui.setItemTooltip(tips[i]);
        }
        String name = newName.get().trim();
        String wrong = newFileProblem(name, "terrain." + name, TerrainDocument.FOLDER, TerrainDocument.ENDING);
        if (wrong == null && (newTerrain[1] - newTerrain[0] < 1f || newTerrain[1] - newTerrain[0] > 4000f
                || newTerrain[2] < newTerrain[0] || newTerrain[2] > newTerrain[1])) {
            wrong = "the lowest height must be below the first one, and that below the highest";
        }
        ImGui.textDisabled(wrong != null ? wrong : "terrain." + name + (map == null ? ""
                : map.terrain() != null ? "; " + map.document().id() + " has a terrain already"
                : ", put into " + map.document().id()));
        ImGui.beginDisabled(wrong != null || !newTerrainSize.isGood());
        if (ImGui.button("Create")) {
            createTerrain(name, newTerrainSize, newTerrain[0], newTerrain[1], newTerrain[2], newTerrain[3]);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** It opens once the game has taken it over, and comes into the open map then. */
    private void createTerrain(String name, TerrainEditor.Size size, float low, float high, float first, float hills) {
        createdTilesIn = map == null || map.terrain() != null ? null : map.document().id();
        create(at(new TerrainDocument("terrain." + name, TerrainDocument.empty(name, first),
                TerrainDocument.ground(size.cells(), size.spacing(), low, high, first, hills),
                TerrainDocument.FOLDER + name + TerrainDocument.NUMBERS), TerrainDocument.FOLDER + name
                + TerrainDocument.ENDING, true));
    }

    private void openTileSet(TileSetDocument next, boolean frame) {
        startOther(next.id());
        tileSet = new TileSetEditor(next, context.assets(), previews(), prefabPanel, this::changeTileSet);
        document.add(tileSet.show(world));
        clearFog();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    // ---- Dungeons (F3-112) ----

    static boolean isDungeon(Assets assets, String id) {
        return "json".equals(assets.type(id)) && assets.isLoaded(id)
                && DungeonDocument.isDungeon(assets.get(id, JsonValue.class));
    }

    private void openDungeon(DungeonDocument next, boolean frame) {
        startOther(next.id());
        dungeon = new DungeonEditor(next, context.assets(), previews(), prefabPanel, this::changeDungeon);
        document.add(dungeon.show(world));
        dungeon.build(true);
        clearFog();
        if (frame) {
            frameAll();
        }
        LOG.info("Opened " + next.id());
    }

    private void changeDungeon(String key, String label, UnaryOperator<JsonValue> change) {
        DungeonDocument open = dungeon.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    private void newDungeon() {
        if (ImGui.button("New dungeon")) {
            newName.set("");
            ImGui.openPopup("newDungeon");
        }
        if (!ImGui.beginPopup("newDungeon")) {
            return;
        }
        List<String> sets = context.assets().ids().stream().filter(id -> TileView.isTileSet(context.assets(), id))
                .sorted().toList();
        ImGui.text(dungeon != null ? "A copy of the rules of " + dungeon.document().id() : sets.isEmpty()
                ? "Make a tile set first" : DungeonDocument.FOLDER);
        ImGui.setNextItemWidth(200f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        String wrong = newFileProblem(name, "dungeon." + name, DungeonDocument.FOLDER, DungeonDocument.ENDING);
        ImGui.textDisabled(wrong != null ? wrong : "dungeon." + name);
        ImGui.beginDisabled(wrong != null || sets.isEmpty());
        if (ImGui.button("Create")) {
            createDungeon(name, sets.get(0));
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    private void createDungeon(String name, String set) {
        createdTilesIn = null;
        JsonValue rules = DungeonDocument.empty(set);
        if (dungeon != null) {
            rules = DungeonDocument.with(DungeonDocument.with(dungeon.document().content(), null,
                    DungeonDocument.LAYOUT), null, DungeonDocument.EDITOR);
        }
        create(at(new DungeonDocument("dungeon." + name, rules), DungeonDocument.FOLDER + name
                + DungeonDocument.ENDING, true));
    }

    /** Asks for the name of the map a dungeon is turned into, and before it writes over one. */
    private void dungeonToMap(boolean ask) {
        if (ask) {
            JsonValue its = dungeon.document().content().get(DungeonDocument.EDITOR);
            dungeonMap = its == null ? MapDocument.stem(dungeon.document().id())
                    : its.getString("map", MapDocument.stem(dungeon.document().id()));
            newName.set(dungeonMap);
            ImGui.openPopup("Turn into a map###dungeonMap");
        }
        if (dungeon == null || !ImGui.beginPopupModal("Turn into a map###dungeonMap",
                ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.text("Writes " + MapFiles.FOLDER + " and " + TileMapDocument.FOLDER + ", and opens the map.");
        ImGui.setNextItemWidth(240f);
        ImGui.inputTextWithHint("##name", "name", newName);
        dungeonMap = newName.get().trim();
        String wrong = !dungeonMap.matches("[a-z][a-z0-9-]*") ? "small letters, digits and -"
                : dungeonMapProblem(dungeonMap);
        String over = wrong == null ? overwrites(dungeonMap) : null;
        ImGui.textDisabled(wrong != null ? wrong : "map." + dungeonMap);
        if (over != null) {
            Tones.WARNING.text(over);
        }
        ImGui.beginDisabled(wrong != null);
        if (ImGui.button(over != null ? "Write over it" : "Create")) {
            writeDungeonMap(dungeonMap);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** Why the dungeon cannot be written as this map at all, or null. */
    private String dungeonMapProblem(String name) {
        for (String id : List.of("map." + name, "tilemap." + name)) {
            if (files.hasUnsaved(id)) {
                return id + " has changes that are not saved; save or close it first";
            }
        }
        return dungeon.layout() == null ? "The rules must be right first" : null;
    }

    /** What is lost when the dungeon is written as this map, or null when neither file is there. */
    private String overwrites(String name) {
        String map = textOf(MapFiles.FOLDER + name + MapFiles.ENDING);
        String tileMap = textOf(TileMapDocument.FOLDER + name + TileMapDocument.ENDING);
        if (map == null && tileMap == null) {
            return null;
        }
        JsonValue its = dungeon.document().content().get(DungeonDocument.EDITOR);
        boolean same = its != null && name.equals(its.getString("map", null))
                && mark(map, tileMap).equals(its.getString("mapText", null));
        return same ? "The map was made from this dungeon and not changed since."
                : "map." + name + " is there and has work that is not from this dungeon.\nIt is lost when you go on.";
    }

    private String textOf(String path) {
        try {
            return PrefabFiles.read(assetsDir(), path);
        } catch (IOException e) {
            return "";   // it is there, whatever it is
        }
    }

    private static String mark(String map, String tileMap) {
        return Integer.toHexString(31 * String.valueOf(map).hashCode() + String.valueOf(tileMap).hashCode());
    }

    private void writeDungeonMap(String name) {
        DungeonLayout layout = dungeon.layout();
        String tileMap = "tilemap." + name;
        try {
            Document<?> its = at(new TileMapDocument(tileMap, new JsonReader().parse(TileMapDocument.text(tileMap,
                    DungeonToMap.tiles(layout)))), TileMapDocument.FOLDER + name + TileMapDocument.ENDING, true);
            String environment = withoutFog != null ? withoutFog : renderer.environment().current();
            Document<?> map = at(new MapDocument("map." + name, new DungeonToMap(layout, context.assets(),
                    dungeon.cell(), dungeon.storeyHeight()).map(tileMap, environment)),
                    MapFiles.FOLDER + name + MapFiles.ENDING, true);
            for (Document<?> each : List.of(its, map)) {
                each.isNew = !context.assets().contains(each.id());
                each.keepMine(PrefabFiles.read(assetsDir(), each.path));
                each.save(assetsDir());
            }
            JsonValue mark = new JsonValue(mark(map.onDisk, its.onDisk));
            once(() -> changeDungeon("map", "Turn into " + map.id(), root -> DungeonDocument.with(
                    DungeonDocument.with(root, new JsonValue(name), DungeonDocument.EDITOR, "map"), mark,
                    DungeonDocument.EDITOR, "mapText")));
            createdTilesIn = null;
            createdTiles = map.id();
        } catch (IOException | RuntimeException e) {
            LOG.error("Cannot turn " + dungeon.document().id() + " into a map", e);
            dungeon.said = "The map cannot be written: " + e.getMessage();
        }
    }

    /** For the scripted checks: a new dungeon with the rules of the open one, or what a button of its panel does. */
    public void dungeonForCheck(String what, String name, long number) {
        switch (what) {
            case "create" -> createDungeon(name, "tileset.stone");
            case "clear" -> dungeon.clear();
            case "generate" -> dungeon.generate(number);
            case "tried" -> dungeon.tried((int) number);
            case "pin" -> dungeon.pin((int) number);
            case "look" -> dungeon.look((int) number);
            case "role" -> dungeon.edit("Role", e -> e.setRole((int) number, name));
            case "keys" -> dungeon.edit("Keys", e -> e.throwKeys(number));
            case "contents" -> dungeon.edit("Contents", e -> e.throwContents(-1, number));
            case "map" -> writeDungeonMap(name);
            default -> throw new IllegalArgumentException(what);
        }
        finishChange();
    }

    /** For the scripted checks: what is wrong with the open dungeon, and what could not be done. */
    public List<String> dungeonProblemsForCheck() {
        List<String> out = new ArrayList<>(dungeon.problems());
        if (dungeon.said != null) {
            out.add(dungeon.said);
        }
        return out;
    }

    /** For the scripted checks: the dungeon as it would be saved. */
    public String dungeonTextForCheck() {
        return dungeon.document().text().get();
    }

    /** For the scripted checks: the storeys, one after another, as characters. */
    public String dungeonPlanForCheck(int storey) {
        return dungeon.layout().plan(storey);
    }

    public void toolForCheck(String tool) {
        dungeon.tool = DungeonPlanView.Tool.valueOf(tool);
    }

    /** For the scripted checks: where a place of the plan is in the window, counted in cells. */
    public float[] planForCheck(float x, float z) {
        return dungeon.plan.at(x, z);
    }

    /** For the scripted checks: milliseconds until the next seed is in the plan, and until it is built. */
    public double[] dungeonTimesForCheck(long seed) {
        long start = System.nanoTime();
        dungeon.generate(seed);
        finishChange();
        long thrown = System.nanoTime();
        dungeon.build(true);
        return new double[] {(thrown - start) / 1e6, (System.nanoTime() - thrown) / 1e6,
            dungeon.layout().rooms().size()};
    }

    /** For the scripted checks: what the mouse does with a tool in the plan, counted in cells. */
    public void drawForCheck(String tool, int storey, float x0, float z0, float x1, float z1, boolean ctrl) {
        dungeon.storey = storey;
        dungeon.act(DungeonPlanView.Tool.valueOf(tool), x0, z0, x1, z1, ctrl);
        finishChange();
    }

    /** The test area of a tile set and a terrain are seen without the fog of the game's environment. */
    private void clearFog() {
        String id = renderer.environment().current();
        if (id == null || files.hasUnsaved(id) || !"environment".equals(context.assets().type(id))) {
            return;
        }
        JsonValue clear = PrefabDocument.copy(context.assets().get(id, JsonValue.class));
        clear.remove("fog");
        renderer.environment().preview(id, clear);
        withoutFog = id;
    }

    /** Lets go of what is open, for a file of another kind. */
    private void startOther(String id) {
        select.accept(World.NONE);
        if (document != null) {
            document.close();
        }
        closeFile();
        document = new EditDocument(world, id);
        schema();   // makes the panel whose text fields and lists it uses
        changing = -1;
        changingFrom = null;
        error = null;
        problems.clear();
        changedOnDisk = false;
    }

    private void changeTiles(String key, String label, UnaryOperator<TileState> change) {
        TileMapDocument open = tiles.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    private void changeTileSet(String key, String label, UnaryOperator<JsonValue> change) {
        TileSetDocument open = tileSet.document();
        if (!key.equals(changingKey)) {
            finishChange();
            changingKey = key;
            open.beginStep(label);
        }
        open.change(change.apply(open.stepStart()));
    }

    /** From a map into its tiles, and back. */
    private void switchTiles() {
        if (map != null && (map.shapeEditor().isOpen() || map.shapeEditor().canOpen())) {
            finishChange();
            map.shapeEditor().toggle();
        } else if (tiles != null) {
            files.open(tiles.host().map());
        } else if (terrain != null) {
            files.open(terrain.host().map());
        } else if (map.tiles() == null && lands.of(map.document().id()) != null) {
            openGround(lands.of(map.document().id()));
        } else if (map.tiles() == null) {
            files.open(map.terrain().text(MapDocument.TERRAIN));
        } else {
            files.open(map.tiles().text(MapDocument.TILES));
        }
    }

    private void stopTiles() {
        if (tiles.isFloating()) {
            tiles.stop();
            finishChange();
        } else {
            tiles.select(null);
        }
    }

    /** Round the camera, on the terrain that is open or in the open map (F3-116). */
    private void growGrass() {
        grass.reach(terrain != null ? terrain.grassMetres() : GRASS).grow(System.nanoTime() + 3_000_000L);
    }

    private void followTiles() {
        if (terrain != null) {
            terrain.follow();
        } else if (tiles != null) {
            tiles.follow();
        } else if (tileSet != null) {
            tileSet.follow();
            if (tileSet.hasBegun()) {
                frameAll();
            }
        } else if (dungeon != null) {
            dungeon.follow();
            dungeon.build(false);
            if (dungeon.hasBegun()) {
                frameAll();
            }
        }
        if (createdTiles == null || !canOpen(createdTiles)) {
            return;
        }
        String id = createdTiles;
        createdTiles = null;
        if (createdTilesIn != null && map != null && map.document().id().equals(createdTilesIn)
                && MapEditor.isTerrain(context.assets(), id)) {
            once(() -> map.addTerrain(id));
        } else if (createdTilesIn != null && map != null && map.document().id().equals(createdTilesIn)) {
            fly.focus(point);
            MapDocument.Item made = map.document().make(MapDocument.freeName(map.document().state(), map.baseNames(),
                    MapDocument.stem(id)), new JsonReader().parse("{ \"tiles\": \"" + id + "\", \"position\": ["
                    + Math.round(point.x) + ", 0, " + Math.round(point.z) + "] }"));
            once(() -> changeMap("tiles", "Add " + made.name(), state -> state.with(made)));
            map.select(made.number(), false);
        }
        files.open(id);
    }

    /** Asks for the name and the set of a new tile map. */
    private void newTiles() {
        if (nameTiles) {
            nameTiles = false;
            newName.set("");
            ImGui.openPopup("New tile map###newTiles");
        }
        if (!ImGui.beginPopupModal("New tile map###newTiles", ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        List<String> sets = context.assets().ids().stream().filter(id -> TileView.isTileSet(context.assets(), id))
                .sorted().toList();
        if (!sets.contains(newTilesSet)) {
            newTilesSet = sets.isEmpty() ? null : sets.get(0);
        }
        if (sets.isEmpty()) {
            ImGui.text("Make a tile set first: \"New tile set\" in the Open panel.");
        }
        ImGui.setNextItemWidth(240f);
        ImGui.inputTextWithHint("##name", "name", newName);
        ImGui.setNextItemWidth(240f);
        if (ImGui.beginCombo("set", newTilesSet == null ? "(none)" : newTilesSet)) {
            for (String id : sets) {
                if (ImGui.selectable(id, id.equals(newTilesSet))) {
                    newTilesSet = id;
                }
            }
            ImGui.endCombo();
        }
        String name = newName.get().trim();
        String wrong = newFileProblem(name, "tilemap." + name, TileMapDocument.FOLDER, TileMapDocument.ENDING);
        ImGui.textDisabled(wrong != null ? wrong : "tilemap." + name
                + (map == null ? "" : ", put into " + map.document().id()));
        ImGui.beginDisabled(wrong != null || newTilesSet == null);
        if (ImGui.button("Create")) {
            createTiles(name, newTilesSet);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private String newFileProblem(String name, String id, String folder, String ending) {
        return !name.matches("[a-z][a-z0-9-]*") ? "small letters, digits and -"
                : context.assets().contains(id) ? id + " exists"
                : PrefabFiles.problem(assetsDir(), name, folder, ending);
    }

    /** It opens once the game has taken it over, and comes into the open map then. */
    private void createTiles(String name, String set) {
        TileMapDocument made = at(new TileMapDocument("tilemap." + name, TileMapDocument.empty(set)),
                TileMapDocument.FOLDER + name + TileMapDocument.ENDING, true);
        createdTilesIn = map == null ? null : map.document().id();
        create(made);
    }

    private void createTileSet(String name) {
        createdTilesIn = null;
        create(at(new TileSetDocument("tileset." + name, tileSet == null ? TileSetDocument.empty()
                : PrefabDocument.copy(tileSet.document().content())),
                TileSetDocument.FOLDER + name + TileSetDocument.ENDING, true));
    }

    private void create(Document<?> made) {
        try {
            made.save(assetsDir());
            createdTiles = made.id();
        } catch (IOException e) {
            error = "Cannot write " + made.path + ": " + e.getMessage();
        }
    }

    private void newTileSet() {
        if (ImGui.button("New tile set")) {
            newName.set("");
            ImGui.openPopup("newTileSet");
        }
        if (!ImGui.beginPopup("newTileSet")) {
            return;
        }
        ImGui.text(tileSet == null ? TileSetDocument.FOLDER : "A copy of " + tileSet.document().id() + ": "
                + TileSetDocument.FOLDER);
        ImGui.setNextItemWidth(200f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        String wrong = newFileProblem(name, "tileset." + name, TileSetDocument.FOLDER, TileSetDocument.ENDING);
        ImGui.textDisabled(wrong != null ? wrong : "tileset." + name);
        ImGui.beginDisabled(wrong != null);
        if (ImGui.button("Create")) {
            createTileSet(name);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    /** Shows the open material as it is now, and lets go of changes to others that were given up. */
    private void followMaterials() {
        if (material != null) {
            material.follow();
        }
        shownMaterials.removeIf(id -> {
            if (material != null && material.document().id().equals(id)) {
                return true;
            }
            if (files.hasUnsaved(id)) {
                return false;
            }
            if (context.assets().contains(id)) {
                renderer.materials().preview(id, null);
            }
            return true;
        });
        if (createdMaterial != null && canOpen(createdMaterial)) {
            String id = createdMaterial;
            createdMaterial = null;
            files.open(id);
        }
    }

    /** Writes a new material, like the open one if there is one; it opens once the game has taken it over. */
    private void newMaterial() {
        if (ImGui.button("New material")) {
            newName.set("");
            ImGui.openPopup("newMaterial");
        }
        if (!ImGui.beginPopup("newMaterial")) {
            return;
        }
        ImGui.text(material == null ? "materials/" : "A copy of " + material.document().id() + ": materials/");
        ImGui.setNextItemWidth(200f);
        ImGui.inputTextWithHint("##name", "name", newName);
        String name = newName.get().trim();
        String id = "material." + name;
        boolean right = name.matches("[a-z][a-z0-9-]*");
        ImGui.textDisabled(!right ? "small letters, digits and -" : context.assets().contains(id)
                ? id + " exists" : id);
        ImGui.beginDisabled(!right || context.assets().contains(id));
        if (ImGui.button("Create")) {
            createMaterial(name);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.endPopup();
    }

    /** What the button does; public for the scripted checks. */
    public void createMaterial(String name) {
        String id = "material." + name;
        MaterialDocument made = at(new MaterialDocument(id, material == null ? MaterialDocument.empty()
                : PrefabDocument.copy(material.document().content())), "materials/" + name + ".material.json", true);
        try {
            made.save(assetsDir());
            createdMaterial = id;
        } catch (IOException e) {
            error = "Cannot write " + made.path + ": " + e.getMessage();
        }
    }

    private Schema schema() {
        if (schema == null) {
            schema = new Schema(context.prefabs().registry());
            prefabPanel = new PrefabPanel(context.assets(), schema, new FitWords(context.prefabs().registry()),
                    this::changeComponents);
            prefabPanel.pictures = pictures();
            prefabPanel.files = files;
            prefabPanel.lookFrom = this::lookAsHolder;
            People people = new People(context.assets());
            DayPlans dayPlans = new DayPlans(context.assets(), null);
            prefabPanel.names = (document, component, field) -> component.equals(People.COMPONENT)
                    ? people.offers(field, document)
                    : component.equals(DayPlans.COMPONENT) && field.equals("id") ? dayPlans.ids() : null;
        }
        return schema;
    }

    /** Closes the open prefab or map. */
    private void closeFile() {
        if (around != null) {
            around.clear();
            around = null;
            aroundThings.clear();
        }
        aroundChanged = false;
        if (tiles != null) {
            tiles.leave();
            tiles = null;
        }
        if (terrain != null) {
            terrain.leave();
            terrain = null;
            if (withoutFog != null) {
                renderer.environment().preview(withoutFog, null);
                withoutFog = null;
            }
        }
        if (tileSet != null) {
            tileSet.leave();
            tileSet = null;
            if (withoutFog != null) {
                renderer.environment().preview(withoutFog, null);
                withoutFog = null;
            }
        }
        if (dungeon != null) {
            dungeon.leave();
            dungeon = null;
            if (withoutFog != null) {
                renderer.environment().preview(withoutFog, null);
                withoutFog = null;
            }
        }
        if (effect != null) {
            boolean keep = effect.document().unsaved();   // maps show it while its tab is open
            effect.leave(keep);
            if (keep) {
                shownEffects.put(effect.document().id(), effect.document().isTrail());
            }
            effect = null;
        }
        if (graph != null) {
            boolean keep = graph.document().unsaved();   // materials show it while its tab is open
            graph.leave(keep);
            if (keep) {
                shownGraphs.add(graph.document().id());
            }
            graph = null;
        }
        if (environment != null) {
            boolean keep = environment.document().unsaved();   // maps show it while its tab is open
            environment.leave(keep);
            if (keep) {
                shownEnvironments.add(environment.document().id());
            }
            litMap = environment.map();
            environment = null;
        }
        if (material != null) {
            boolean keep = material.document().unsaved();   // maps show it while its tab is open
            material.leave(keep);
            if (keep) {
                shownMaterials.add(material.document().id());
            }
            material = null;
        }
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

    /** Copies the selection, which follows the mouse then if that is in the scene; both are one step. */
    private void duplicateAndMove() {
        finishChange();
        UnaryOperator<MapDocument.State> copies = null;
        UnaryOperator<JsonValue> copy = null;
        if (map != null) {
            List<MapDocument.Item> made = map.duplicateSelection();
            copies = state -> state.withAll(made);
        } else {
            copy = duplicate();
        }
        if (view.pointerTaken()) {
            finishChange();
            return;
        }
        tools.transform(TransformTool.Kind.MOVE, start(TransformTool.Kind.MOVE, copies, copy));
        if (!tools.isActive()) {
            finishChange();
        }
    }

    private void duplicateChild() {
        if (map != null) {
            map.duplicateSelection();
        } else {
            duplicate();
        }
    }

    private UnaryOperator<JsonValue> duplicate() {
        PrefabTree tree = prefabTree();
        PrefabTree.Node node = tree.node(part);
        String name = tree.freeName(node.parent, node.name().replaceAll("-\\d+$", ""));
        JsonValue copy = new MapDocument.Item(0, node.json).with("name", new JsonValue(name)).json();
        UnaryOperator<JsonValue> with = root -> tree.changed(root).withChild(node.parent, copy);
        changePrefab("duplicate", "Duplicate " + part, with);
        part = PrefabTree.join(node.parent, name);
        return with;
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

    private PrefabPanel.Pictures pictures() {
        return files::picture;
    }

    private void changeComponents(String key, String label, PrefabDocument shown, PrefabPanel.Change change) {
        PrefabTree tree = prefabTree();
        String path = part;
        changePrefab(path + " " + key, path.isEmpty() ? label : label + " of " + path, root -> {
            PrefabTree now = tree.changed(root);
            return now.withView(path, change.apply(shown, now.view(path)));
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
            settle(() -> once(Editor.this::duplicateChild));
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
            Tones.PROBLEM.text(nameProblem);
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
                new float[] {LOAD_SECONDS});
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

    /** A probe whose picture was written and is not known to the game yet. */
    private record Taken(String id, int object, float[] left) {
    }

    private Taken taken;
    private String heldMaterial;   // dragged from the asset browser over the scene

    /** Takes the picture of the selected reflection probe into a file and has the probe name it (F3-154). */
    public void takeProbe() {
        if (map == null || map.main() == null || assetsDir() == null) {
            saveError = assetsDir() == null ? cannotSave() : saveError;
            return;
        }
        map.follow();
        byte[] picture = map.probePicture();
        if (picture == null) {
            saveError = "No picture could be taken of " + map.main().name();
            return;
        }
        ReflectionProbe probe = world.get(map.mainEntity(), ReflectionProbe.class);
        String name = ProbeTools.name(MapDocument.stem(map.document().id()), map.main().name());
        boolean again = ProbeTools.isPicture(context.assets(), probe.picture);
        String id = again ? probe.picture : "probe." + name;
        String path = again ? context.assets().path(id) : ProbeTools.FOLDER + name + ProbeTools.END;
        try {
            SafeWrite.write(PrefabFiles.inside(assetsDir(), path), picture);
            PrefabFiles.addToManifest(assetsDir(), context.config().assetManifest, id, path, "binary");
        } catch (IOException e) {
            LOG.error("Cannot write " + path, e);
            saveError = "Not written: " + e.getMessage();
            return;
        }
        LOG.info("Took the picture of " + map.main().name() + ": " + path);
        taken = new Taken(id, map.main().number(), new float[] {LOAD_SECONDS});
    }

    private void waitForProbe() {
        if (taken == null || map == null) {
            return;
        }
        Taken now = taken;
        if (context.assets().contains(now.id()) && context.assets().isLoaded(now.id())) {
            taken = null;
            finishChange();
            map.select(now.object(), false);
            if (map.main() != null && map.mainEntity() != World.NONE
                    && !now.id().equals(world.get(map.mainEntity(), ReflectionProbe.class).picture)) {
                once(() -> map.setValue("ReflectionProbe", "picture", new JsonValue(now.id())));
            }
            return;
        }
        now.left()[0] -= context.time().unscaledDelta();
        if (now.left()[0] < 0f) {
            taken = null;
            saveError = "The game did not load " + now.id() + "; is hot reload on?";
        }
    }

    /** Greybox shapes that were written as a model which the game does not know yet (F3-170). */
    private record Written(String id, List<Integer> shapes, boolean keep, float[] left) {
    }

    private Written written;

    private void writeModel(List<Integer> shapes, String name, boolean keep) {
        String id = "model." + name;
        String path = "models/" + name + ".gltf";
        try {
            Files.createDirectories(PrefabFiles.inside(assetsDir(), path).getParent());
            PrefabFiles.saveBytes(assetsDir(), path, ShapeFinish.gltf(map.document().state(), shapes, name)
                    .getBytes(StandardCharsets.UTF_8));
            PrefabFiles.addToManifest(assetsDir(), context.config().assetManifest, id, path, "model");
        } catch (IOException e) {
            LOG.error("Cannot write " + path, e);
            saveError = "Not written: " + e.getMessage();
            return;
        }
        LOG.info("Wrote " + shapes.size() + " greybox shape(s) to " + path);
        written = new Written(id, shapes, keep, new float[] {LOAD_SECONDS});
    }

    private void waitForModel() {
        if (written == null || map == null) {
            return;
        }
        Written now = written;
        if (context.assets().contains(now.id()) && context.assets().isLoaded(now.id())) {
            written = null;
            finishChange();
            if (now.shapes().stream().anyMatch(n -> map.tree().item(n) == null)) {
                saveError = now.id() + " is written, but its shapes are gone from the map meanwhile";
                return;
            }
            MapDocument.Item model = map.madeModel(now.id());
            once(() -> changeMap("model", "Write " + now.id(),
                    state -> ShapeFinish.written(state, now.shapes(), model, now.keep())));
            map.select(model.number(), false);
            return;
        }
        now.left()[0] -= context.time().unscaledDelta();
        if (now.left()[0] < 0f) {
            written = null;
            saveError = "The game did not load " + now.id() + "; is hot reload on?";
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
        if (assetsDir() == null || files.hasUnsaved(id)) {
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
        litMapJson = null;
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
                    public void newTileMap() {
                        nameTiles = true;
                    }

                    @Override
                    public void makePrefab() {
                        Editor.this.settle(Editor.this::askForPrefabName);
                    }

                    @Override
                    public void takeProbe() {
                        Editor.this.settle(Editor.this::takeProbe);
                    }

                    @Override
                    public void applyToPrefab(Predicate<String> keys) {
                        Editor.this.settle(() -> Editor.this.applyToPrefab(keys));
                    }

                    @Override
                    public void open(String map, String object) {
                        files.open(map, object);
                    }

                    @Override
                    public void openAsset(String id) {
                        files.open(id);
                    }
                }, project, marks -> files.keepMarks(id, marks), this::changed, files.greybox(),
                new MapEditor.ModelWriter() {
                    @Override
                    public String problem(String name) {
                        return assetsDir() == null ? cannotSave() : context.assets().contains("model." + name)
                                ? "There is a model." + name + " already"
                                : PrefabFiles.problem(assetsDir(), name, "models/", ".gltf");
                    }

                    @Override
                    public void write(List<Integer> shapes, String name, boolean keep) {
                        Editor.this.settle(() -> writeModel(shapes, name, keep));
                    }
                });
        map.mark(files.marks(id));
        map.pictures(pictures());
        map.files(files);
        map.enter(world);
        showAround();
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
        return prefab != null || map != null || looksOnly();
    }

    /** The open prefab or map; null for none. */
    private Document<?> file() {
        return map != null ? map.document() : material != null ? material.document()
                : effect != null ? effect.document() : graph != null ? graph.document()
                : environment != null ? environment.document() : tiles != null ? tiles.document()
                : terrain != null ? terrain.document()
                : tileSet != null ? tileSet.document() : dungeon != null ? dungeon.document() : prefab;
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
    private void save() {
        stopHeldTiles();
        finishChange();
        followPrefab();
        if (!isFile() || cannotSave() != null) {
            return;   // the toolbar says why
        }
        String now = readFile();
        if (Objects.equals(now, file().onDisk)) {
            write();
        } else {
            ask(file().path + " was changed on disk since you opened it.", new Choice("Keep mine", () -> {
                file().keepMine(now);
                write();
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

    private void write() {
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
            unlessChanged(create);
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
        if (isFile()) {
            files.leaving(keep());
            action.run();
        } else if (!unsaved()) {
            action.run();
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
    public void settle(Runnable action) {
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
        boolean mayFly = tools.freeToFly();
        flying = mayFly && Gdx.input.isButtonPressed(Input.Buttons.RIGHT) && (flying || free);
        panning = tools.mode() != SceneTools.Mode.TRANSFORM && tools.mode() != SceneTools.Mode.FLY
                && Gdx.input.isButtonPressed(Input.Buttons.MIDDLE) && (panning || free);
        if (flying || panning || tools.mode() == SceneTools.Mode.FLY) {
            gameView = 0f;
        }
        tools.updateFlying(context.time().unscaledDelta(), Math.max(4f, fly.distance * 0.75f) * (shift() ? FAST : 1f));
        if (flying) {
            fly.setFlat(false);
            fly.look(Gdx.input.getDeltaX() * LOOK_DEGREES_PER_PIXEL, -Gdx.input.getDeltaY() * LOOK_DEGREES_PER_PIXEL);
            float metres = Math.max(4f, fly.distance * 0.75f) * context.time().unscaledDelta();
            if (shift()) {
                metres *= FAST;
            }
            fly.fly(held(Input.Keys.D, Input.Keys.A) * metres, held(Input.Keys.E, Input.Keys.Q) * metres,
                    held(Input.Keys.W, Input.Keys.S) * metres);
        } else if (panning) {
            float height = Math.max(1f, view.height());
            float dx = Gdx.input.getDeltaX();
            float dy = Gdx.input.getDeltaY();
            if (shift()) {
                fly.pan(-dx / height, dy / height, renderer.camera().fieldOfView);
            } else if (ctrl()) {
                fly.zoom(-dy * 0.03f);
            } else if (dx != 0f || dy != 0f) {
                fly.orbit(dx * ORBIT_DEGREES_PER_PIXEL, -dy * ORBIT_DEGREES_PER_PIXEL);
            }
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
        if (tiles != null && tiles.isHeld()) {   // that is what is taken back
            tiles.stop();
            finishChange();
            return;
        }
        if (terrain != null && terrain.isHeld()) {
            terrain.stop();
            finishChange();
            return;
        }
        finishChange();
        String other = history().undoBlockedBy();
        saveError = other == null ? null : "Undo the later changes in " + other + " first";
        history().undo();
        followAround();
    }

    /** The map round an open terrain may have changed with it. */
    private void followAround() {
        if (terrain != null) {
            terrain.changedAround();
        }
    }

    private void redo() {
        stopHeldTiles();
        finishChange();
        String other = history().redoBlockedBy();
        saveError = other == null ? null : "Redo the earlier changes in " + other + " first";
        history().redo();
        followAround();
    }

    /** A part that still follows the mouse is no change yet. */
    private void stopHeldTiles() {
        if (tiles != null && tiles.isHeld()) {
            tiles.stop();
        }
        if (terrain != null) {
            terrain.stop();
        }
    }

    private void frameSelection() {
        if (map != null) {
            if (map.shapeEditor().isOpen() && map.shapeEditor().bounds(all)) {
                frame(all);
                return;
            }
            all.inf();
            IntArray chosen = map.selectedEntities();
            for (int i = 0; i < chosen.size; i++) {
                all.ext(extent(chosen.get(i), box));
                for (ShapeHandles.Dot dot : ShapeHandles.of(world, chosen.get(i))) {   // all a light reaches
                    all.ext(dot.at());
                }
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
        if (tiles != null) {
            tiles.extent(all);
            frame(all);
            return;
        }
        if (terrain != null) {
            terrain.extent(all);
            frame(all);
            return;
        }
        if (effect != null) {
            effect.extent(all);
            frame(all);
            return;
        }
        if (dungeon != null) {
            dungeon.extent(all);
            frame(all);
            return;
        }
        if (tileSet != null) {
            tileSet.extent(all);
            frame(all);
            return;
        }
        all.inf();
        IntArray shown = shown();
        for (int i = 0; i < shown.size; i++) {
            if (world.has(shown.get(i), Transform.class)
                    && !EnvironmentEditor.FLOOR.equals(world.name(shown.get(i)))) {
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
            for (int i = out.size - 1; i >= 0; i--) {
                if (aroundThings.contains(out.get(i))) {
                    out.removeIndex(i);
                }
            }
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
        gameView = 0f;
        PerspectiveCamera camera = renderer.camera();
        fly.frame(around, camera.fieldOfView, camera.viewportWidth / Math.max(1f, camera.viewportHeight));
        views.frame(around);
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

    // ---- With the keys (F3-107) ----

    /**
     * What G, R and S change.
     *
     * @param from the pose of a child or a level's object at first; null for a map's objects
     * @param copies what the open step has done already, or null
     * @param copy the same for a prefab
     */
    private record Moving(TransformTool.Kind kind, List<Integer> numbers, Set<Integer> all, Pose from, int entity,
            UnaryOperator<MapDocument.State> copies, UnaryOperator<JsonValue> copy) {
    }

    /**
     * Whether what is seen only shows the open file: a material, an environment, a tile map, a tile set, a dungeon,
     * a terrain, an effect or a shader graph.
     */
    public boolean looksOnly() {
        return material != null || environment != null || tiles != null || tileSet != null || dungeon != null
                || terrain != null || effect != null || graph != null;
    }

    private boolean canTransform(TransformTool.Kind kind) {
        if (!toolKeys() || document == null || looksOnly() || map != null && map.isPlacing()) {
            return false;
        }
        return map != null ? map.main() != null : prefab != null ? hasChild() || part.isEmpty()
                && kind != TransformTool.Kind.MOVE : document.object(selected()) >= 0;
    }

    private void transform(TransformTool.Kind kind) {
        finishChange();
        tools.transform(kind, start(kind, null, null));
    }

    private SceneTools.Start start(TransformTool.Kind kind, UnaryOperator<MapDocument.State> copies,
            UnaryOperator<JsonValue> copy) {
        if (map != null && map.shapeEditor().isOpen()) {
            moving = new Moving(kind, List.of(), Set.of(), null, World.NONE, null, null);
            return map.shapeEditor().start(false);
        }
        if (map != null) {
            SceneTools.Start all = map.start();
            if (all != null) {
                List<Integer> numbers = map.movable();
                moving = new Moving(kind, numbers, map.tree().withBelow(numbers), null, World.NONE, copies, null);
            }
            return all;
        }
        Transform t = new Transform();
        if (hasChild()) {
            HandleMath.decompose(prefabTree().matrix(part), t.position, t.rotation, t.scale);
        } else {
            changing = document.object(selected());
            if (changing < 0) {
                return null;
            }
            t = document.transform(changing);
            changingFrom = Pose.of(t);
        }
        moving = new Moving(kind, null, null, Pose.of(t), selected(), null, copy);
        return new SceneTools.Start(new Vector3(t.position), new Quaternion(t.rotation), new Vector3(t.position));
    }

    /** What the tools in the scene ask of the editor. */
    private final class Things implements SceneTools.Things {
        @Override
        public void change(TransformTool.Kind kind, PoseChange change) {
            if (map != null && map.shapeEditor().isOpen()) {
                changeMap("transform", kind.word + " in " + map.what(),
                        state -> map.shapeEditor().moved(state, change));
                return;
            }
            if (map != null) {
                UnaryOperator<MapDocument.State> copies = moving.copies();
                List<Integer> numbers = moving.numbers();
                changeMap(copies == null ? "transform" : "duplicate", kind.word + " " + map.what(), state ->
                        map.moved(copies == null ? state : copies.apply(state), numbers, change,
                                kind == TransformTool.Kind.MOVE && copies == null));
                return;
            }
            Transform t = changing >= 0 ? document.transform(changing) : new Transform();
            if (t == null) {
                return;
            }
            moving.from().applyTo(t);
            change.applyTo(t);
            t.skipInterpolation();
            if (changing >= 0) {
                return;
            }
            Set<String> keys = new HashSet<>();
            if (change.places(new Vector3(moving.from().x(), moving.from().y(), moving.from().z()))) {
                keys.add("position");
            }
            if (change.turns()) {
                keys.add("rotation");
            }
            if (change.scales()) {
                keys.add("scale");
            }
            Matrix4 to = new Matrix4(t.position, t.rotation, t.scale);
            String path = part;
            UnaryOperator<JsonValue> copy = moving.copy();
            changePrefab(copy == null ? "transform" : "duplicate", kind.word + " " + path, root -> {
                JsonValue with = copy == null ? root : copy.apply(root);
                return keys.isEmpty() ? with : new PrefabTree(with, previews()::data).placed(path, to, keys);
            });
        }

        @Override
        public void end(boolean keep) {
            if (!keep) {
                if (changing >= 0 && document.transform(changing) != null) {
                    changingFrom.applyTo(document.transform(changing));
                } else if (changingKey != null && map != null) {
                    MapDocument.State first = map.document().stepStart();
                    map.document().change(moving.copies() == null ? first : moving.copies().apply(first));
                } else if (changingKey != null) {
                    JsonValue first = prefab.stepStart();
                    prefab.change(moving.copy() == null ? first : moving.copy().apply(first));
                }
            }
            moving = null;
            placer = null;
            finishChange();
            if (map != null && map.shapeEditor().isOpen()) {
                map.shapeEditor().moved(keep);
            }
        }

        @Override
        public void take(BoxSelect area, boolean add, boolean remove) {
            if (map != null && map.shapeEditor().isOpen()) {
                map.shapeEditor().take(area, add, remove);
                return;
            }
            Set<Integer> found = new LinkedHashSet<>();
            IntArray shown = shown();
            for (int i = 0; i < shown.size; i++) {
                int e = shown.get(i);
                boolean model = world.has(e, Model.class) && world.get(e, Model.class).visible;
                if (canPick(e) && (model ? renderer.picking().localBounds(world, e, box, matrix)
                        && area.touches(box, matrix)
                        : hasMarker(e) && area.contains(world.transforms().getWorldPosition(e, position)))) {
                    found.add(map == null ? e : map.number(e));
                }
            }
            if (map == null) {
                select.accept(found.isEmpty() ? World.NONE : found.iterator().next());
                return;
            }
            Set<Integer> now = new LinkedHashSet<>(add || remove ? map.selection() : List.of());
            if (remove) {
                now.removeAll(found);
            } else {
                now.addAll(found);
            }
            map.choose(List.copyOf(now));
        }

        @Override
        public SurfacePick surfaces() {
            return Editor.this.surfaces();
        }

        @Override
        public boolean isMoved(int entity) {
            if (map != null) {
                return moving != null && moving.all().contains(map.number(entity));
            }
            int moved = changing >= 0 ? document.entity(changing) : selected();
            for (int e = entity; e != World.NONE; e = world.transforms().getParent(e)) {
                if (e == moved) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public Placer placer(Vector3 at, Quaternion own) {
            placer = map == null || map.shapeEditor().isOpen() ? null : Editor.this.placer(moving.all(), at, own, moving.copies() != null);
            return placer;
        }

        @Override
        public boolean isShown(int entity) {
            return world.has(entity, Model.class) && world.get(entity, Model.class).visible;
        }
    }

    /** Alt + G, R or S: as on a new object. */
    private void reset(TransformTool.Kind kind) {
        String key = kind == TransformTool.Kind.MOVE ? "position" : kind == TransformTool.Kind.ROTATE ? "rotation"
                : "scale";
        float to = kind == TransformTool.Kind.SCALE ? 1f : 0f;
        if (map != null) {
            List<Integer> numbers = map.movable();
            changeMap("reset " + key, "Take back the " + key + " of " + map.what(), state -> state.withAll(
                    numbers.stream().map(n -> state.item(n).withNumbers(key, to, to, to)).toList()));
        } else if (hasChild()) {
            PrefabTree tree = prefabTree();
            String path = part;
            changePrefab("reset " + key, "Take back the " + key + " of " + path,
                    root -> tree.changed(root).with(path, item -> item.withNumbers(key, to, to, to)));
        } else {
            changing = document.object(selected());
            Transform t = document.transform(changing);
            changingFrom = Pose.of(t);
            switch (kind) {
                case MOVE -> t.position.setZero();
                case ROTATE -> t.rotation.idt();
                case SCALE -> t.scale.set(1f, 1f, 1f);
            }
            t.skipInterpolation();
        }
    }

    /** Lets each selected object down until it touches something with any part of it (F3-169). */
    private void fall() {
        Map<Integer, Vector3> moves = new LinkedHashMap<>();
        Set<Integer> all = map.tree().withBelow(map.movable());
        Contacts contacts = surfaces().contacts(e -> map.isSolid(e) && !all.contains(map.number(e)));
        for (int number : map.movable()) {
            SolidShape shape = map.shapeOf(entities(map.tree().withBelow(List.of(number))), Vector3.Zero);
            if (shape.isEmpty()) {   // a marker or a light: the small box it is shown as
                shape = new SolidShape(List.of(SolidShape.Box.of(extent(map.entity(number), box), new Matrix4(),
                        Vector3.Zero)));
            }
            Placer.Result down = new Placer(shape, contacts, new Vector3(), new Quaternion(), false).fall();
            if (down != null) {
                moves.put(number, down.at());
            }
        }
        if (moves.isEmpty()) {
            LOG.info("Nothing is below " + map.what());
            return;
        }
        changeMap("fall", "Let " + map.what() + " fall", state -> {
            MapDocument.State out = state;
            for (Map.Entry<Integer, Vector3> each : moves.entrySet()) {
                out = MapDocument.transformed(out, List.of(each.getKey()), new PoseChange(each.getValue(),
                        new Quaternion(), new Vector3(1f, 1f, 1f), new Quaternion(), new Vector3(), true));
            }
            return out;
        });
    }

    /** A dot of a weapon or tool was dragged (F3-163). */
    private void moveEye(String component, String field, JsonValue value) {
        changeComponents(component + "." + field, "Change " + component + "." + field, prefab,
                (d, root) -> d.withValue(root, component, field, value));
    }

    /** What its holder sees of the open prefab (F3-163), until the camera is moved. */
    private void lookAsHolder(boolean aimed) {
        if (HeldShapes.has(world, document.entity(0))) {
            fly.standAt(HeldShapes.eye(world, document.entity(0), aimed), Vector3.Z);
            gameView = HeldShapes.FIELD_OF_VIEW;
        }
    }

    /** For the scripted checks: looks at the open prefab as its holder does. */
    public void holdForCheck(boolean aimed) {
        lookAsHolder(aimed);
    }

    /** For the scripted checks: where a dot of the open prefab is in the scene view, or null. */
    public float[] heldDotForCheck(int index) {
        List<ShapeHandles.Dot> dots = HeldShapes.dots(world, document.entity(0));
        if (index >= dots.size()) {
            return null;
        }
        Vector2 at = tools.onScreen(dots.get(index).at());
        return new float[] {view.x() + at.x, view.y() + at.y, dots.get(index).distance()};
    }

    private void lookAsTheGame() {
        fly.standAt(gamePosition, gameDirection);
        gameView = gameFieldOfView;
    }

    private void toggleFigure() {
        if (figure != null) {
            figure = null;
            return;
        }
        SurfacePick.Hit hit = view.pointerTaken() ? null : surfaces().nearest(tools.ray(
                ImGui.getMousePosX() - view.x(), ImGui.getMousePosY() - view.y()), e -> true);
        figure = hit != null ? hit.point() : fly.focus(new Vector3());
        if (hit == null) {
            figure.y = 0f;
        }
    }

    private void figureShape(DebugOverlay debug) {
        float x = figure.x;
        float y = figure.y;
        float z = figure.z;
        float hip = y + 0.52f * FIGURE;
        float neck = y + 0.83f * FIGURE;
        debug.sphere(x, y + 0.92f * FIGURE, z, 0.08f * FIGURE, Color.WHITE);
        debug.line(x, neck, z, x, hip, z, Color.WHITE);
        for (int side = -1; side <= 1; side += 2) {
            debug.line(x, hip, z, x + side * 0.15f, y, z, Color.WHITE);
            debug.line(x, neck, z, x + side * 0.22f, neck - 0.05f, z, Color.WHITE);
            debug.line(x + side * 0.22f, neck - 0.05f, z, x + side * 0.3f, hip - 0.05f, z, Color.WHITE);
        }
    }

    // ---- Placing by what is touched (F3-169) ----

    /** How things are placed now, or null when they go through each other. */
    private Placer.Options placing() {
        return settings.collide.on ? settings.placing(settings.step(TransformTool.Kind.MOVE, ctrl())) : null;
    }

    /** @param moved all objects that go together */
    private Placer placer(Set<Integer> moved, Vector3 at, Quaternion own, boolean copy) {
        map.follow();   // copies come into the world with it
        return new Placer(map.shapeOf(entities(moved), at),
                surfaces().contacts(e -> map.isSolid(e) && !moved.contains(map.number(e))), at, own, copy);
    }

    private List<Integer> entities(Collection<Integer> numbers) {
        return numbers.stream().map(map::entity).filter(e -> e != World.NONE).toList();
    }

    /** The lines of a move, what is in its way, and all that stands in something else. */
    private void contactShapes(DebugOverlay debug) {
        if (placer != null) {
            placer.draw(debug);
            Set<Integer> moved = moving != null ? moving.all() : map.tree().withBelow(map.movable());
            SolidShape now = map.shapeOf(entities(moved), Vector3.Zero);
            if (placer.contacts().overlaps(now, Vector3.Zero, Contacts.SKIN)) {
                now.draw(debug, Vector3.Zero, Placer.IN_THE_WAY);
            }
        }
        if (!settings.collide.overlaps) {
            overlapsOf = -1;
            overlaps = List.of();
        } else if (changingKey == null && (overlapsOf != map.document().revision() || overlapsIn != map)) {
            overlapsOf = map.document().revision();
            overlapsIn = map;
            overlaps = Overlaps.of(map, surfaces().contacts(map::isSolid));
        }
        map.overlaps(overlaps);
        for (int i = 0; i < Math.min(overlaps.size(), 100); i++) {
            overlaps.get(i).shape().draw(debug, Vector3.Zero, Placer.IN_THE_WAY);
        }
    }

    /** For the scripted checks: how far the selected object is above the next thing. */
    public double belowForCheck() {
        Placer.Result down = placer(map.tree().withBelow(map.movable()), new Vector3(), new Quaternion(), false).fall();
        return down == null ? Double.NaN : -down.at().y;
    }

    /** For the scripted checks: which objects, or this one, stand more than a millimetre in others. */
    public List<String> deepForCheck(String only) {
        map.follow();
        List<String> out = new ArrayList<>();
        for (MapDocument.Item item : map.document().state().items()) {
            if (only != null && !only.equals(item.name())) {
                continue;
            }
            Placer each = placer(Set.of(item.number()), new Vector3(), new Quaternion(), false);
            if (each.contacts().overlaps(each.shape(), Vector3.Zero, Contacts.SKIN)) {
                out.add(item.name());
            }
        }
        return out;
    }

    /** For the scripted checks: what the Map panel lists. */
    public List<String> overlapsForCheck() {
        return overlaps.stream().map(Overlaps.Pair::text).toList();
    }

    /**
     * For the scripted checks: milliseconds of the start of a move, of the worst of 200 frames of it (after some to
     * warm up), of the same with 50 objects, and of looking for all overlaps.
     */
    public double[] collideTimesForCheck() {
        double[] out = new double[4];
        List<Integer> numbers = map.document().state().items().stream().map(MapDocument.Item::number).toList();
        Placer.Options options = new Placer.Options(0f, 0.25f, false, false, false);
        for (int round = 0; round < 3; round++) {   // the first ones are slower: Java has not translated them yet
            for (int many : new int[] {1, 50}) {
                long from = System.nanoTime();
                Set<Integer> moved = new HashSet<>(numbers.subList(200, 200 + many));
                Vector3 at = world.transforms().getWorldPosition(map.entity(numbers.get(200)), new Vector3());
                Placer each = placer(moved, at, new Quaternion(), false);
                if (many == 1) {
                    out[0] = (System.nanoTime() - from) / 1e6;
                }
                double worst = 0;
                for (int i = 0; i < 200; i++) {
                    from = System.nanoTime();
                    Vector3 to = new Vector3(at).add((float) Math.sin(i * 0.1) * 4f, 0f, i * 0.05f);
                    if (i % 2 == 0) {
                        each.move(to, new Placer.Track(new Vector3(0f, 1f, 0f), true), options);
                    } else {
                        each.rest(to, new Vector3(0f, 1f, 0f), options);
                    }
                    worst = Math.max(worst, (System.nanoTime() - from) / 1e6);
                }
                out[many == 1 ? 1 : 2] = worst;
            }
            long from = System.nanoTime();
            Overlaps.of(map, surfaces().contacts(map::isSolid));
            out[3] = (System.nanoTime() - from) / 1e6;
        }
        return out;
    }

    // ---- What the program adds (F3-117) ----

    public void extra(MapExtra shown) {
        extra = shown;
    }

    public void askPoint(String hint, Consumer<Vector3> then) {
        askedHint = hint;
        askedPoint = then;
    }

    public boolean asksPoint() {
        return askedPoint != null;
    }

    /** The surface under the pointer, or the grid's plane; null for neither. */
    private Vector3 pointed() {
        ray.set(tools.ray(ImGui.getMousePosX() - view.x(), ImGui.getMousePosY() - view.y()));
        SurfacePick.Hit hit = surfaces().nearest(ray, e -> true);
        return hit != null ? new Vector3(hit.point()) : ray.direction.y < -0.001f && ray.origin.y > 0f
                ? ray.getEndPoint(new Vector3(), -ray.origin.y / ray.direction.y) : null;
    }

    public List<MapExtra.Marked> marked(String property) {
        List<MapExtra.Marked> out = new ArrayList<>();
        for (MapDocument.Item item : map == null ? List.<MapDocument.Item>of() : map.document().state().items()) {
            JsonValue its = MapDocument.value(item.json(), "properties");
            int entity = map.entity(item.number());
            if (its != null && its.isObject() && MapDocument.value(its, property) != null && entity != World.NONE) {
                Transform t = world.get(entity, Transform.class);
                if (t != null) {
                    out.add(new MapExtra.Marked(item.number(), item.name(), world.transforms().getWorldMatrix(entity,
                            new Matrix4()), its));
                }
            }
        }
        return out;
    }

    public void addMarker(String name, Vector3 at, JsonValue properties) {
        if (map != null) {
            once(() -> map.addMarker(name, at, properties));
        }
    }

    public void setProperties(int number, String label, JsonValue properties) {
        if (map != null) {
            once(() -> map.setProperties(number, label, properties));
        }
    }

    public Object mapState() {
        return map == null ? null : map.document().state();
    }

    public String mapText() {
        return map == null ? null : map.document().text().get();
    }

    // ---- Shapes in the world ----

    private void shapes() {
        DebugOverlay debug = context.debug();
        if (tiles != null) {
            tiles.shapes(debug, grid);
        } else if (terrain != null) {
            terrain.shapes(debug);
        } else if (grid) {
            fly.focus(point);
            int cx = Math.round(point.x);
            int cz = Math.round(point.z);
            for (int i = -GRID_LINES; i <= GRID_LINES; i++) {
                debug.line(cx + i, cz - GRID_LINES, cx + i, cz + GRID_LINES, gridColor(cx + i));
                debug.line(cx - GRID_LINES, cz + i, cx + GRID_LINES, cz + i, gridColor(cz + i));
            }
        }
        if (map != null && extra != null) {
            extra.shapes(debug);
        }
        if (map != null) {
            map.shapes();
            if (map.isPlacing() && !view.pointerTaken()) {
                ray.set(tools.ray(ImGui.getMousePosX() - view.x(), ImGui.getMousePosY() - view.y()));
                map.movePlacing(ray, settings.step(TransformTool.Kind.MOVE, ctrl()), placing());
            }
        }
        tools.shapes(debug);
        if (map != null) {
            contactShapes(debug);
        }
        if (effect != null) {
            effect.shapes(debug, renderer.camera());
        } else if (environment != null) {
            environment.shapes(debug, renderer.camera(), fly.focus(point));
        } else if (map != null && !map.isPlacing() && handlesShown) {
            shapeHandles.shapes(world, map.mainEntity(), renderer.camera(), debug);
            if (!map.shapeEditor().isOpen()) {
                shapeHandles.dots(map.greybox().dots(false), renderer.camera(), debug);
            }
        } else if (prefab != null && handlesShown && part.isEmpty() && gameView == 0f) {
            HeldShapes.draw(world, document.entity(0), debug);
            shapeHandles.dots(HeldShapes.dots(world, document.entity(0)), renderer.camera(), debug);
        }
        if (figure != null) {
            figureShape(debug);
        }
        IntArray shown = shown();
        for (int i = 0; i < shown.size; i++) {
            int e = shown.get(i);
            if (tiles == null && tileSet == null && dungeon == null && terrain == null && effect == null
                    && hasMarker(e)) {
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
                && (map == null || !map.isHidden(map.number(e))
                && (isLight(e) || world.transforms().getParent(e) == World.NONE));
    }

    // ---- Panels and handles ----

    /** The handles, the toolbar, the Open panel and the question. Between {@code ImGui.newFrame} and its render. */
    /** @param panels false: only what belongs to the scene and the list of files, while the game has the panels */
    public void draw(boolean panels) {
        if (!isOpen()) {
            return;
        }
        if (lookOnly) {
            views.draw(false);
            if (!view.pointerTaken()) {
                if (ImGui.getIO().getMouseWheel() != 0f) {
                    fly.zoom(ImGui.getIO().getMouseWheel());
                }
                if (!flying && ImGui.isMouseClicked(0)) {
                    pick();
                }
            }
            return;
        }
        settled();
        ImGuizmo.beginFrame();
        views.draw(toolbarShown);
        boolean onHandle = handles();
        boolean taken = tools.frame();
        boolean free = !view.pointerTaken() && question == null && !onHandle && !flying && !taken;
        if (environment != null) {
            onHandle |= environment.pointer(free);
        } else if (effect != null) {
            onHandle |= effect.pointer(tools, view, free, settings.step(TransformTool.Kind.MOVE, ctrl()));
        } else if (tiles != null) {
            onHandle |= tiles.pointer(view.pointerTaken() || question != null || flying || taken || panning ? null
                    : tools.ray(ImGui.getMousePosX() - view.x(), ImGui.getMousePosY() - view.y()), free, ctrl());
        } else if (terrain != null) {
            onHandle |= terrain.pointer(view.pointerTaken() || question != null || flying || taken || panning ? null
                    : tools.ray(ImGui.getMousePosX() - view.x(), ImGui.getMousePosY() - view.y()), free, ctrl(),
                    shift());
        } else if (map != null && map.greybox().isOn()) {
            map.greybox().frame(!view.pointerTaken() && question == null && !flying && !taken, tools, view,
                    settings.step(TransformTool.Kind.MOVE, false));
            onHandle = true;   // the click was for it
        } else if (map != null && map.shapeEditor().isOpen()) {
            onHandle |= map.shapeEditor().frame(!view.pointerTaken() && question == null && !flying && !taken, tools,
                    ImGui.getMousePosX() - view.x(), ImGui.getMousePosY() - view.y(), map.greybox().dotStep(0f));
        } else if (map != null && !map.isPlacing() && handlesShown) {
            List<ShapeHandles.Dot> sides = map.greybox().dots(settings.collide.on && !SceneTools.alt());
            float step = settings.step(TransformTool.Kind.MOVE, ctrl());
            onHandle |= sides.isEmpty() ? shapeHandles.pointer(ShapeHandles.of(world, map.mainEntity()), map::setValue,
                    tools, view, free, step)
                    : shapeHandles.pointer(sides, map.greybox()::drag, tools, view, free, map.greybox().dotStep(step));
        } else if (prefab != null && handlesShown && part.isEmpty()) {
            onHandle |= shapeHandles.pointer(HeldShapes.dots(world, document.entity(0)), this::moveEye, tools, view, free,
                    0f);
        }
        boolean held = environment != null && environment.isHeld() || tiles != null && tiles.isHeld()
                || terrain != null && terrain.isHeld() || effect != null && effect.isHeld() || shapeHandles.isHeld()
                || graph != null && graph.canvas.isHeld();
        if (!dragging && !taken && !held && (changing >= 0 || changingKey != null) && !ImGui.isAnyItemActive()) {
            finishChange();   // an inspector or component field was let go
        }
        ImGuiIO io = ImGui.getIO();
        if (!view.pointerTaken() && question == null && tools.mode() != SceneTools.Mode.TRANSFORM) {
            if (io.getMouseWheel() != 0f) {
                fly.zoom(io.getMouseWheel());
            }
            if (!onHandle && !flying && !taken && ImGui.isMouseClicked(0)) {
                if (map != null && askedPoint != null) {
                    Vector3 at = pointed();
                    if (at != null) {
                        Consumer<Vector3> then = askedPoint;
                        askedPoint = null;
                        then.accept(at);   // it may ask for the next one
                    }
                } else if (map != null && map.isPlacing()) {
                    once(map::place);
                } else {
                    pick();
                }
            }
        }
        if (toolbarShown) {
            toolbar();
        }
        openPanel();
        if (prefab != null) {
            List<String> shown = new ArrayList<>(invalid);
            String shape = document.size() == 0 ? null : shapeProblems.get(document.entity(0));
            if (shape != null) {
                shown.add(shape);   // does not keep the prefab from being saved
            }
            if (panels && panelShown) {
                prefabPanel.draw(prefab, prefabTree(), prefabTree().node(part) == null ? "" : part, shown,
                        new PartChanges());
            }
        } else if (material != null) {
            if (panels && panelShown && material.draw() != null) {
                showMaterialAgain();
            }
        } else if (environment != null) {
            if (panels && panelShown && environment.draw()) {
                lightAgain();
            }
        } else if (effect != null) {
            if (panels && panelShown) {
                effect.draw();
            }
        } else if (graph != null) {
            String material = panels ? graph.draw(panelShown) : null;
            if (material != null) {
                createMaterialOfGraph(material);
            }
        } else if (tiles != null) {
            String on = panels && panelShown ? tiles.draw() : null;
            if (on != null) {
                files.open(on);
            }
        } else if (terrain != null) {
            String on = panels && panelShown ? terrain.draw() : null;
            if (on != null) {
                files.open(on);
            }
        } else if (tileSet != null) {
            if (panels && panelShown) {
                tileSet.draw();
            }
        } else if (dungeon != null) {
            dungeonToMap(panels && dungeon.draw(panelShown));
        } else if (map != null && panels) {
            map.draw(panelShown);
        }
        question();
        prefabName();
        newTiles();
        newTerrain();
        landPanel(panels && panelShown);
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
        if (map.isMaterial(id)) {
            ray.set(tools.ray(whole.x() + x - view.x(), whole.y() + y - view.y()));
            heldMaterial = id;
            return map.greybox().dragMaterial(ray);
        }
        if (!map.canPlace(id)) {
            return "Only prefabs, models and effects that are loaded can be put into a map";
        }
        gameView = views.followHeld(x, y, gameView);
        ray.set(tools.ray(whole.x() + x - view.x(), whole.y() + y - view.y()));
        map.drag(id, ray, settings.step(TransformTool.Kind.MOVE, ctrl()), placing());
        return null;
    }

    /** The asset held over the view was let go there ({@code down}), or has left it. */
    public void endDragOver(boolean down) {
        if (map != null) {
            finishChange();
            if (heldMaterial != null) {
                map.greybox().endMaterial(heldMaterial, down);
                heldMaterial = null;
            }
            map.endDrag(down);
            finishChange();
        }
    }

    /** Draws the selected object's handles and applies a drag. Returns whether the mouse is on them. */
    private boolean handles() {
        if (tools.mode() == SceneTools.Mode.TRANSFORM) {
            return false;   // it changes the same things
        }
        if (!handlesShown || looksOnly()) {
            endDrag();
            return false;
        }
        int object = document == null ? -1 : document.object(selected());
        Transform t = document == null ? null : document.transform(object);
        MapDocument.Item item = map == null || map.isPlacing() || map.shapeEditor().isOpen() ? null : map.main();
        if (item != null && !dragging) {   // a drag keeps its own exact pose
            SceneTools.Start all = map.start();
            t = all == null ? null : map.tree().pose(item, handle);
            if (t != null && !settings.each && map.selection().size() > 1) {
                t.position.set(all.pivot());
            }
        } else if (item != null) {
            t = handle;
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
        ImGuizmo.setOrthographic(fly.flat);
        view.beginHandles();
        ImGuizmo.setRect(view.x(), view.y(), view.width(), view.height());
        ImGuizmo.enable(!flying && question == null);
        // Only what the tool changes is read back from the matrix, so the other parts keep their exact values.
        matrix.set(t.position, t.rotation, tool == Tool.SCALE ? t.scale : scale.set(1f, 1f, 1f));
        int mode = worldAxes && tool != Tool.SCALE ? Mode.WORLD : Mode.LOCAL;
        float step = settings.step(TransformTool.Kind.valueOf(tool.name()), ctrl());
        if (step > 0f) {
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
                placer = settings.collide.on && item != null && tool == Tool.MOVE ? placer(map.tree().withBelow(
                        map.movable()), new Vector3(t.position), new Quaternion(t.rotation), false) : null;
            }
            HandleMath.decompose(matrix, position, rotation, scale);
            switch (tool) {
                case MOVE -> t.position.set(placer == null || !placer.hasShape() ? position
                        : placer.move(position, handleTrack(), settings.placing(0f)).at());
                case ROTATE -> {
                    if (step > 0f) {
                        HandleMath.snapTurn(changingFrom.rotation(), rotation, step);
                    }
                    t.rotation.set(rotation);
                }
                case SCALE -> t.scale.set(Math.copySign(scale.x, t.scale.x), Math.copySign(scale.y, t.scale.y),
                        Math.copySign(scale.z, t.scale.z));
            }
            t.skipInterpolation();
            if (item != null) {
                List<Integer> numbers = map.movable();
                PoseChange change = PoseChange.between(changingFrom, handle, settings.each);
                changeMap("drag",
                        (tool == Tool.MOVE ? "Move " : tool == Tool.ROTATE ? "Rotate " : "Scale ") + map.what(),
                        state -> map.moved(state, numbers, change, tool == Tool.MOVE));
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

    /** Which arrow or square is held, by where it has taken the thing: along one axis, or two. */
    private Placer.Track handleTrack() {
        Vector3 gone = new Vector3(position).sub(changingFrom.x(), changingFrom.y(), changingFrom.z());
        Quaternion axes = worldAxes ? new Quaternion() : changingFrom.rotation();
        List<Vector3> with = new ArrayList<>();
        List<Vector3> without = new ArrayList<>();
        for (Vector3 axis : List.of(new Vector3(1f, 0f, 0f), new Vector3(0f, 1f, 0f), new Vector3(0f, 0f, 1f))) {
            axes.transform(axis);
            (Math.abs(gone.dot(axis)) > 1e-3f ? with : without).add(axis);
        }
        return with.size() == 1 ? new Placer.Track(with.get(0), false)
                : with.size() == 2 ? new Placer.Track(without.get(0), true) : Placer.Track.FREE;
    }

    private void endDrag() {
        if (dragging) {
            dragging = false;
            placer = null;
            finishChange();
        }
    }

    /** Records the change being made as one edit, if it changed anything. */
    private void finishChange() {
        if (changingKey != null) {
            if (terrain != null) {
                endTerrainStep();
            } else {
                file().endStep();
            }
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

    /** Selects what is under the pointer; a click at the same place again takes what is behind it (F3-107). */
    private void pick() {
        float x = ImGui.getMousePosX() - view.x();
        float y = ImGui.getMousePosY() - view.y();
        if (map != null && map.shapeEditor().isOpen()) {
            map.shapeEditor().pick(tools, x, y, shift());
            return;
        }
        ray.set(tools.ray(x, y));
        List<SurfacePick.Hit> hits = surfaces().all(ray, this::canPick);
        IntArray shown = shown();
        for (int i = 0; i < shown.size; i++) {
            int e = shown.get(i);
            if (hasMarker(e) && canPick(e) && Intersector.intersectRaySphere(ray,
                    world.transforms().getWorldPosition(e, position), MARKER, point)) {
                hits.add(new SurfacePick.Hit(e, point.dst(ray.origin), new Vector3(point), null));
            }
        }
        hits.sort(Comparator.comparingDouble(SurfacePick.Hit::distance));
        List<Integer> found = hits.stream().map(hit -> map == null ? hit.entity() : map.number(hit.entity()))
                .distinct().toList();
        boolean again = Vector2.dst(x, y, pickedX, pickedY) < SAME_PLACE;
        pickedX = x;
        pickedY = y;
        int now = map == null ? selected() : map.main() == null ? -1 : map.main().number();
        int next = behind(found, now, again);
        if (map == null) {
            select.accept(next < 0 ? World.NONE : next);
            return;
        }
        boolean also = shift();
        if (also && next < 0) {
            return;
        }
        if (ImGui.getIO().getWantTextInput()) {
            settle(() -> map.select(next, also));   // the text being typed still belongs to the old selection
        } else {
            map.select(next, also);
        }
    }

    /** The first of what was hit, or with {@code again} the one behind the selected one; -1 for nothing. */
    static int behind(List<Integer> hits, int now, boolean again) {
        int at = again ? hits.indexOf(now) : -1;
        return hits.isEmpty() ? -1 : hits.get((at + 1) % hits.size());
    }

    private boolean canPick(int entity) {
        return map == null || map.canPick(map.number(entity));   // not the base
    }

    private SurfacePick surfaces() {
        int generation = context.assets().generation();
        if (surfaces == null || surfacesOf != generation) {
            surfaces = new SurfacePick(world, context.assets(), renderer.picking());
            surfacesOf = generation;
        }
        return surfaces;
    }

    private void selectNothing() {
        if (map != null) {
            map.choose(List.of());
        } else {
            select.accept(World.NONE);
        }
    }

    private int selected() {
        int e = selection.getAsInt();
        return world != null && world.isAlive(e) ? e : World.NONE;
    }

    private void toolbar() {
        ImGui.setNextWindowPos(whole.x() + whole.width() / 2f, whole.y() + whole.toolbarOffset(),
                ImGuiCond.Always, 0.5f, 0f);
        if (ImGui.begin("Editor", ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings)) {
            boolean narrow = whole.width() < 38f * ImGui.getFontSize();   // beside a running game: in lines, to stay in the view
            float field = narrow ? 3f : 4.6f;
            step("m", settings.moveStep, 0.05f, 10f, "%.2f", field);
            step("deg", settings.turnStep, 1f, 90f, "%.0f", field);
            step("scale", settings.scaleStep, 0.01f, 1f, "%.2f", field);
            if (narrow) {
                ImGui.newLine();
            }
            if (ImGui.checkbox("Collide", settings.collide.on)) {
                settings.collide.on = !settings.collide.on;
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip("What is moved or placed stops at other things (C); near: snaps to them from there");
            }
            ImGui.sameLine();
            if (settings.collide.on) {
                step("near", settings.collide.distance, CollideSettings.LEAST, CollideSettings.MOST, "%.2f", field);
                if (narrow) {
                    ImGui.newLine();
                }
            }
            if (!isFile()) {
                ImGui.textDisabled(levelHistory.changesSinceOpen() + " change(s)");
                if (ImGui.isItemHovered()) {
                    ImGui.setTooltip("Only maps and prefabs can be saved");
                }
            } else {
                saveState();
            }
            if (changedOnDisk && document != null) {
                Tones.WARNING.text("Changed on disk");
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

    /** Whether the file is saved, or why it cannot be saved or played. */
    private void saveState() {
        String reason = cannotSave();
        if (map != null && !map.problems().isEmpty()) {
            ImGui.textDisabled(map.problems().size() + " problem(s)");
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip("Repair them to play the map; the Map panel lists them");
            }
            ImGui.sameLine();
        }
        if (saveError != null || reason != null) {
            Tones.PROBLEM.text(saveError != null ? saveError : reason);
        } else {
            ImGui.textDisabled(unsaved() ? isFile() && file().isNew ? "New, not saved yet" : "Not saved"
                    : saved != null ? saved : "No changes");
        }
    }

    private static void step(String label, float[] value, float least, float most, String format, float width) {
        ImGui.setNextItemWidth(width * ImGui.getFontSize());
        if (ImGui.dragFloat(label, value, least, least, most, format)) {
            value[0] = Math.max(least, Math.min(most, value[0]));   // typed values are not limited by ImGui
        }
        ImGui.sameLine();
    }

    private void openPanel() {
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() - 290f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(280f, 420f, ImGuiCond.FirstUseEver);
        if (document != null && context.assets().contains(document.asset())) {
            openList.used(document.asset());
        }
        if (ImGui.begin("Open")) {
            ImGui.text(document == null ? "Choose a map, prefab, model, material, environment, effect, shader,"
                    + " tile set or dungeon"
                    : "Open: " + document.asset());
            if (error != null) {
                Tones.PROBLEM.text("Error:");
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
            newMaterial();
            ImGui.sameLine();
            newEnvironment();
            if (ImGui.button("New tile map")) {
                nameTiles = true;
            }
            ImGui.sameLine();
            newTileSet();
            newDungeon();
            ImGui.sameLine();
            if (ImGui.button("New terrain")) {
                nameTerrain = true;
            }
            if (ImGui.button("New land")) {
                landPanel.askForNew();
            }
            newEffect();
            ImGui.sameLine();
            newGraph();
            ImGui.setNextItemWidth(-ImGui.getFrameHeight() - 6f);
            ImGui.inputTextWithHint("##openFilter", "filter", filter);
            ImGui.sameLine();
            if (ImGui.checkbox("##byName", openList.byName())) {
                openList.byName(!openList.byName());
                openTreeAge = 0;
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip("Also group files whose names begin with the same word");
            }
            if (ImGui.beginChild("openList")) {
                openGroups();
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    private void openGroups() {
        Assets assets = context.assets();
        String wanted = filter.get();
        if (--openTreeAge < 0 || !wanted.equals(openTreeFilter)) {   // files come and go: looked at now and then
            openTreeAge = 30;
            openTreeFilter = wanted;
            List<OpenTree.Entry> entries = new ArrayList<>();
            for (String id : assets.ids()) {
                OpenTree.Kind kind = kind(assets, id);
                if (kind != null) {
                    entries.add(new OpenTree.Entry(id, kind, assets.path(id)));
                }
            }
            noMaps = entries.stream().noneMatch(e -> e.kind() == OpenTree.Kind.MAP);
            openTree = OpenTree.of(entries, openList.byName(), wanted);
        }
        if (noMaps) {
            ImGui.textWrapped("This project has no map yet: \"New map\" makes one.");
        }
        boolean filtering = !wanted.isBlank();
        if (!filtering) {
            List<String> recent = openList.recent().stream().filter(assets::contains).toList();
            if (!recent.isEmpty() && openGroup(OpenList.RECENT_KEY, OpenList.RECENT_KEY, false)) {
                for (String id : recent) {
                    openLine(id, id, "recent");
                }
                ImGui.treePop();
            }
        } else if (openTree.isEmpty()) {
            ImGui.textDisabled("Nothing with this name");
        }
        for (OpenTree.Group group : openTree) {
            openGroup(group, filtering);
        }
    }

    private void openGroup(OpenTree.Group group, boolean filtering) {
        if (!openGroup(group.key(), group.title() + " (" + group.count() + ")", filtering)) {
            return;
        }
        for (OpenTree.Group inside : group.groups()) {
            openGroup(inside, filtering);
        }
        for (OpenTree.Entry e : group.files()) {
            openLine(e.id(), e.label(), "all");
        }
        ImGui.treePop();
    }

    /** A line that opens; while filtering all are open, and what the user had open is kept for afterwards. */
    private boolean openGroup(String key, String title, boolean filtering) {
        boolean open = filtering || openList.isOpen(key);
        ImGui.setNextItemOpen(open);
        boolean now = ImGui.treeNodeEx(title + "###group " + key, ImGuiTreeNodeFlags.SpanAvailWidth);
        if (!filtering && now != open) {
            openList.setOpen(key, now);
        }
        return now;
    }

    private void openLine(String id, String label, String list) {
        Assets assets = context.assets();
        boolean start = id.equals(files.startMap());
        ImGui.beginDisabled(!assets.isLoaded(id));
        if (ImGui.selectable(label + (start ? "  (start map)" : "") + "###" + list + id,
                document != null && document.asset().equals(id))) {
            files.open(id);
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip(id + "\n" + assets.path(id));
        }
        if (ImGui.beginPopupContextItem()) {
            if (isMap(assets, id) && ImGui.menuItem("Set as start map", "", start, !start)) {
                files.setStartMap(id);
            }
            if (ImGui.menuItem("Open in code editor", "", false, files.isText(id))) {
                files.openInCodeEditor(id);
            }
            ImGui.endPopup();
        }
    }

    private OpenTree.Kind kind(Assets assets, String id) {
        return "model".equals(assets.type(id)) ? OpenTree.Kind.MODEL
                : "material".equals(assets.type(id)) ? OpenTree.Kind.MATERIAL
                : "environment".equals(assets.type(id)) ? OpenTree.Kind.ENVIRONMENT
                : "effect".equals(assets.type(id)) ? OpenTree.Kind.EFFECT
                : "trail".equals(assets.type(id)) ? OpenTree.Kind.TRAIL
                : ShaderGraphDocument.isGraph(assets, id, assetsDir()) ? OpenTree.Kind.SHADER
                : isPrefab(assets, id) ? OpenTree.Kind.PREFAB : isMap(assets, id) ? OpenTree.Kind.MAP
                : TileView.isTileMap(assets, id) ? OpenTree.Kind.TILE_MAP
                : TileView.isTileSet(assets, id) ? OpenTree.Kind.TILE_SET
                : isDungeon(assets, id) ? OpenTree.Kind.DUNGEON
                : MapEditor.isTerrain(assets, id) ? OpenTree.Kind.TERRAIN
                : LandDocument.isLand(assets, id) ? OpenTree.Kind.LAND : null;
    }

    /** The first loaded map by ID; null for none. */
    public String firstMap() {
        Assets assets = context.assets();
        String first = null;
        for (String id : assets.ids()) {
            if (isMap(assets, id) && (first == null || id.compareTo(first) < 0)) {
                first = id;
            }
        }
        return first;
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
    public static boolean isMap(Assets assets, String id) {
        return assets.contains(id) && "json".equals(assets.type(id)) && assets.isLoaded(id)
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
        if (on == effectsOff) {
            GraphicsSettings settings = renderer.graphics();
            if (effectsOff) {
                settings.environmentEffects = effectsBefore;
            } else {
                effectsBefore = settings.environmentEffects;
                settings.environmentEffects = false;
            }
            effectsOff = !on;
            renderer.setGraphicsLevel(renderer.graphicsLevel());
        }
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
