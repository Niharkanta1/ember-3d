package dev.ember3d.app;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.assets.AssetOverlay;
import dev.ember3d.assets.AssetWatcher;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.ui.Insets;
import dev.ember3d.ui.UiMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Startup configuration of an {@link EmberGame}. Set the fields before passing the config to the game; it is
 * validated and read once in {@code create()}, so changes after that have no effect.
 *
 * <p>Ported from Ember2D (F3-004) without its 2D fields (virtual resolution, pixels per unit, render mode) and its
 * climate. Every field has a working default; a game normally sets {@link #firstScene} and {@link #components}.
 */
@PublicApi
public final class EngineConfig {

    /** Longest fixed step accepted; frame deltas are clamped to the same value (ARCHITECTURE.md, runtime loop). */
    public static final float MAX_FIXED_STEP = 0.25f;

    /** Largest number of fixed steps run in one frame to catch up. */
    public static final int MAX_CATCH_UP_LIMIT = 60;

    /** Fixed simulation step in seconds. */
    public float fixedStep = 1f / 60f;

    /** Maximum fixed steps per frame before the accumulator is dropped. */
    public int maxCatchUpSteps = 5;

    /** Enables dev features: debug logging, boot timing, hot reload and dev tools hooks (later phases). */
    public boolean devMode = false;

    /** The visual quality tier (ADR3-004); the launchers pick the GL version from it (I3-050). */
    public QualityTier qualityTier = QualityTier.LOW_POLY;

    /**
     * The shader of model parts that no material file chooses (F3-011): {@code "ember.pbr"} (default),
     * {@code "ember.toon"} for a cartoon look, {@code "ember.unlit"}, {@code "ember.emissive"}, or a game's
     * {@code "shader"} asset ID.
     */
    public String defaultShader = "ember.pbr";

    /** The colour the screen is cleared to every frame ({@code renderer().setClearColor} changes it later). */
    public final Color backgroundColor = new Color(Color.BLACK);

    /** Allows the debug overlay (F3) in release builds; it is always available in dev mode (F-014). */
    public boolean debugOverlayInRelease = false;

    /** Shows the debug overlay from the start (useful on phones, which have no F3 key). */
    public boolean debugOverlayVisibleAtStart = false;

    /**
     * Skips models outside the camera's view and the shadow box (F3-036). On by default; turn it off to compare or to
     * rule it out when hunting a drawing bug. Read once, when the renderer is made.
     */
    public boolean viewCulling = true;

    /**
     * How much the game draws at the start (F3-083): render scale, shadows, grass and more. Null (the default) lets
     * the device choose: {@code MEDIUM} on phones and tablets, {@code HIGH} on desktops. A settings menu changes it
     * with {@code renderer.setGraphicsLevel}.
     */
    public GraphicsLevel graphicsLevel = null;

    /**
     * The parts of a dark mood that a {@code LOW_POLY} game wants (F3-167); none at first, which costs nothing and
     * looks as it always did. The graphics level may leave some out, and a settings menu can turn each of them off:
     * {@code renderer.graphics().features}. Read once, when the renderer is made.
     */
    public final Set<RenderFeature> features = EnumSet.noneOf(RenderFeature.class);

    /** The scene started at boot (F-010); null starts no scene. */
    public Supplier<Scene> firstScene;

    /** Asset manifest path relative to the assets root (F-008). */
    public String assetManifest = "manifest.json";

    /**
     * Asset ID of the input bindings file (F-005): a {@code json} entry of the manifest, normally in group
     * {@code global}. {@code null} means no bindings (every action query fails).
     */
    public String inputBindings = null;

    /**
     * Path of the game's Tiled project file ({@code .tiled-project}) in the assets, passed to every map load so class
     * properties resolve (F-009). {@code null} if the maps use no class properties.
     */
    public String tiledProject = null;

    /**
     * The game's component registrations (F-010), run once at boot; the build runs the same setup to generate R8 keep
     * rules and the component schema. {@code null} registers only the engine components ({@code Transform}).
     */
    public ComponentSetup components = null;

    /**
     * How the UI is laid out (F3-004): in screen pixels divided by {@link #uiScale} (default), or a reference size
     * ({@link #uiWidth} x {@link #uiHeight}) fitted into the window.
     */
    public UiMode uiMode = UiMode.SCREEN;

    /**
     * {@link UiMode#SCREEN} only: screen pixels per UI unit (2 makes everything twice as big); 0 (default) picks it
     * from the screen density (at least 1).
     */
    public float uiScale = 0f;

    /**
     * {@link UiMode#VIRTUAL} only: the reference UI width in UI units. The reference size is scaled uniformly to fit
     * the window and the spare width or height is added to the UI area (no bars).
     */
    public int uiWidth = 640;

    /** {@link UiMode#VIRTUAL} only: the reference UI height in UI units. */
    public int uiHeight = 360;

    /**
     * Dev builds only (ignored unless {@link #devMode}): fake safe-area insets in window pixels, to test notch layouts
     * on desktop (I-225). {@code null} uses the device's insets.
     */
    public Insets simulatedSafeInsets = null;

    /**
     * Asset ID of a {@code skin} whose drawables ({@code touch-base}, {@code touch-knob}, {@code touch-button},
     * {@code touch-button-down}, {@code touch-dpad}, {@code touch-dpad-down}) replace the on-screen controls' default
     * look (I-225); {@code null} uses the generated look.
     */
    public String touchControlsSkin = null;

    /**
     * The folder name saves and settings go in (F-013, I-230): a plain name such as {@code "my-game"}. Desktop:
     * {@code ~/.ember3d/<name>}; Android: the app's private {@code saves} folder. {@code null} keeps saves in memory
     * only (nothing survives a restart).
     */
    public String saveFolder = null;

    /** The language used when a text has no translation in the current one (F-025): its table is {@code strings.<code>}. */
    public String defaultLanguage = "en";

    /** The number of save slots (1 to 99). */
    public int saveSlots = 3;

    /** The current save version; older saves are upgraded by the store's migrations (F-013). */
    public int saveVersion = 1;

    /**
     * Drawn while a scene transition waits for the incoming scene's asset group (F-010, I-240); {@code null} shows only
     * the transition's cover colour.
     */
    public LoadingScreen loadingScreen = LoadingScreen.bar();

    /** When the on-screen controls of the bindings file are shown (F-022, I-122). */
    public TouchControlsMode touchControls = TouchControlsMode.AUTO;

    /**
     * Hot reload (F-008, dev builds only; ignored unless {@link #devMode}): an absolute folder the assets are read
     * from instead of the internal assets, normally the game's source assets folder. {@code null} reads the internal
     * assets.
     */
    public String assetsDir = null;

    /**
     * Hot reload (F-008, dev builds only; ignored unless {@link #devMode}): reports changed files in
     * {@link #assetsDir}, for example {@code new DirectoryWatcher(path)} from {@code ember-devtools}. The engine
     * closes it at shutdown. {@code null} turns hot reload off.
     */
    public AssetWatcher assetWatcher = null;

    /**
     * Files read in place of those in {@link #assetsDir} (F3-108, dev builds only; ignored without it): the editor
     * plays maps that are not saved. {@code null} reads all from disk.
     */
    public AssetOverlay assetOverlay = null;

    /**
     * Lets pixels have several samples, for smooth edges (F3-158); {@code DesktopGraphics.configure} sets it. {@code
     * null}, as on Android, is one sample.
     */
    public dev.ember3d.render.MultisampleTextures multisample = null;

    /**
     * Switches the GPU to drawing only the edges of triangles, and back (F3-123, dev builds only): {@code
     * RenderLook.WIRE} needs it. OpenGL ES cannot do it, so the editor gives its own. {@code null} draws such a view
     * filled.
     */
    public java.util.function.Consumer<Boolean> wireframe = null;

    /**
     * Lets the GPU leave out what a wall hides (F3-159, {@code GraphicsSettings.occlusionQueries}): called with a query's
     * number before a draw that depends on it, and with 0 after it. {@code DesktopGraphics.configure} sets it; OpenGL ES
     * cannot do it, so phones draw everything. {@code null} does too.
     */
    public java.util.function.IntConsumer drawIfSeen = null;

    /**
     * Checks every field and throws one exception listing all problems.
     *
     * @throws EngineConfigException if any field is invalid
     */
    public void validate() {
        List<String> problems = new ArrayList<>();
        if (!(fixedStep > 0f && fixedStep <= MAX_FIXED_STEP)) {
            problems.add("fixedStep must be > 0 and <= " + MAX_FIXED_STEP + " seconds (was " + fixedStep + ")");
        }
        if (maxCatchUpSteps < 1 || maxCatchUpSteps > MAX_CATCH_UP_LIMIT) {
            problems.add("maxCatchUpSteps must be between 1 and " + MAX_CATCH_UP_LIMIT
                    + " (was " + maxCatchUpSteps + ")");
        }
        if (qualityTier == null) {
            problems.add("qualityTier must be set (was null)");
        }
        if (defaultShader == null || defaultShader.isBlank()) {
            problems.add("defaultShader must be a shader ID such as \"ember.pbr\" (was " + quote(defaultShader) + ")");
        }
        if (assetManifest == null || assetManifest.isBlank()) {
            problems.add("assetManifest must be a non-empty path (was " + quote(assetManifest) + ")");
        }
        if (touchControls == null) {
            problems.add("touchControls must be set (was null)");
        }
        if (defaultLanguage == null || defaultLanguage.isBlank()) {
            problems.add("defaultLanguage must be a language code such as \"en\" (was " + quote(defaultLanguage) + ")");
        }
        if (tiledProject != null && tiledProject.isBlank()) {
            problems.add("tiledProject must be null or a path (was " + quote(tiledProject) + ")");
        }
        if (uiMode == null) {
            problems.add("uiMode must be set (was null)");
        }
        if (!(uiScale >= 0f) || Float.isInfinite(uiScale)) {
            problems.add("uiScale must be 0 (from density) or a finite number > 0 (was " + uiScale + ")");
        }
        if (uiWidth <= 0 || uiHeight <= 0) {
            problems.add("uiWidth and uiHeight must be > 0 (was " + uiWidth + "x" + uiHeight + ")");
        }
        if (assetsDir != null && assetsDir.isBlank()) {
            problems.add("assetsDir must be null or an absolute folder (was " + quote(assetsDir) + ")");
        }
        if (devMode && assetWatcher != null && assetsDir == null) {
            problems.add("assetWatcher needs assetsDir: the folder it watches must also be the one assets are read from");
        }
        if (saveFolder != null && !saveFolder.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
            problems.add("saveFolder must be null or a plain folder name of letters, digits, '.', '_' and '-' (was "
                    + quote(saveFolder) + ")");
        }
        if (saveSlots < 1 || saveSlots > 99) {
            problems.add("saveSlots must be between 1 and 99 (was " + saveSlots + ")");
        }
        if (saveVersion < 1) {
            problems.add("saveVersion must be >= 1 (was " + saveVersion + ")");
        }
        if (inputBindings != null && inputBindings.isBlank()) {
            problems.add("inputBindings must be null or an asset ID (was " + quote(inputBindings) + ")");
        }
        if (!problems.isEmpty()) {
            throw new EngineConfigException(problems);
        }
    }

    @Override
    public String toString() {
        return "EngineConfig[qualityTier=" + qualityTier + ", graphicsLevel="
                + (graphicsLevel == null ? "by device" : graphicsLevel) + ", fixedStep=" + fixedStep + ", maxCatchUpSteps="
                + maxCatchUpSteps + ", uiMode=" + uiMode + ", devMode=" + devMode
                + ", assetManifest=" + quote(assetManifest) + ", inputBindings=" + quote(inputBindings)
                + ", tiledProject=" + quote(tiledProject) + "]";
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
