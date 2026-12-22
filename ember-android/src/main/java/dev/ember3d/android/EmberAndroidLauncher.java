package dev.ember3d.android;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.backends.android.AndroidAudio;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogLevel;
import dev.ember3d.core.PublicApi;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Base class for a game's Android launcher activity (F-022). A game implements {@link #config(boolean)} only;
 * the launcher starts an {@link EmberGame} with it. Android {@code onPause}/{@code onResume} reach the game as
 * suspend/resume through libGDX.
 *
 * <p>Dev mode is the app's debuggable flag: debug builds log at {@link LogLevel#DEBUG}, release builds at
 * {@link LogLevel#INFO}. Messages go to logcat.
 */
@PublicApi
public abstract class EmberAndroidLauncher extends AndroidApplication {

    /** The extra of the start command that names a map. */
    static final String MAP = "ember.map";
    private static final Log LOG = Log.get("launcher");

    /** The game's engine configuration; usually returned by the shared setup class in the game's core module. */
    protected abstract EngineConfig config(boolean devMode);

    /**
     * The scene that plays a map by its ID, as in the game's {@code GameProject}; null (the default) if the game has
     * none. The editor starts a debug build with a map this way (F3-108); release builds never ask.
     */
    protected Scene mapScene(String map) {
        return null;
    }

    /**
     * The libGDX Android settings: {@link #defaultConfiguration()}, that is immersive full screen under cut-outs,
     * accelerometer and compass off, OpenGL ES 3.0, 24-bit depth and 8-bit stencil. Override to change.
     */
    protected AndroidApplicationConfiguration androidConfig() {
        return defaultConfiguration();
    }

    /**
     * A new configuration with the engine's Android settings (F3-005), for the caller to adjust: immersive full
     * screen under cut-outs, accelerometer and compass off, an OpenGL ES 3.0 context, and a 24-bit depth and 8-bit
     * stencil buffer (libGDX's config chooser falls back when the device offers less).
     */
    public static AndroidApplicationConfiguration defaultConfiguration() {
        AndroidApplicationConfiguration configuration = new AndroidApplicationConfiguration();
        configuration.useImmersiveMode = true;
        configuration.renderUnderCutout = true;   // draw behind notches; the UI keeps clear of them (I-225)
        configuration.useAccelerometer = false;
        configuration.useCompass = false;
        configuration.useGL30 = true;   // the manifest requires ES 3.0; the renderer checks Gdx.gl30 at boot
        configuration.depth = 24;
        configuration.stencil = 8;
        return configuration;
    }

    /** Sound effects and music are driven from a worker thread (ADR3-012). */
    @Override
    public AndroidAudio createAudio(Context context, AndroidApplicationConfiguration config) {
        return config.disableAudio ? super.createAudio(context, config) : new WorkerAudio(context, config);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean devMode = isDebuggable();
        LogConfig.setDefaultLevel(devMode ? LogLevel.DEBUG : LogLevel.INFO);
        EngineConfig config = config(devMode);
        String map = devMode && getIntent() != null ? getIntent().getStringExtra(MAP) : null;
        if (map != null) {
            startWith(map, config, this::mapScene);
        }
        initialize(new EmberGame(config), androidConfig());
        LOG.info(getPackageName() + " " + versionName() + (devMode ? " (dev mode)" : ""));
    }

    /** Lets the game begin with a map, or as always when it has no scene for it. */
    static void startWith(String map, EngineConfig config, Function<String, Scene> mapScene) {
        Supplier<Scene> usual = config.firstScene;
        config.firstScene = () -> {
            Scene scene = mapScene.apply(map);
            if (scene == null) {
                LOG.warn("The launcher has no mapScene for " + map + ": the game starts from its beginning");
                return usual.get();
            }
            return scene;
        };
    }

    /** Whether the app was built debuggable (debug build type). */
    protected final boolean isDebuggable() {
        return (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private String versionName() {
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return name != null ? name : "unknown";
        } catch (PackageManager.NameNotFoundException e) {
            return "unknown";
        }
    }
}
