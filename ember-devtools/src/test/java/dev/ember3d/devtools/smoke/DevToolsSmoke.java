package dev.ember3d.devtools.smoke;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration.GLEmulation;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogLevel;
import dev.ember3d.core.Phase;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import java.nio.file.Path;

/**
 * Manual check of the dev tools in a real window (F3-006, risk 3): {@code gradlew :ember-devtools:runSmoke}. A GL 3.3
 * core window with a few named, spinning entities. The spinners come from {@code prefabs/spinner.json} in the smoke
 * assets folder, which is watched, so saving it shows a reload in the Assets panel. Test code: never in a jar.
 *
 * <p>Check: F1 shows and hides the tools; typing in a panel does not reach the game; editing a {@code Transform} or
 * {@code Spin} changes the entity at once; "Step one tick" while paused advances the fixed tick by one; the log shows
 * no GL errors.
 */
public final class DevToolsSmoke {

    /** Spins an entity around Y. */
    public static final class Spin {
        public float degreesPerSecond = 45f;
    }

    static final class Spinners extends Scene {
        private static final Vector3 UP = new Vector3(0f, 1f, 0f);

        @Override
        protected void enter(EngineContext context) {
            for (int i = 0; i < 5; i++) {
                int e = context.prefabs().spawn(world(), "prefab.spinner", (i - 2) * 2f, 0f, 0f);
                world().setName(e, "spinner-" + i);
                world().tag(e, i % 2 == 0 ? "even" : "odd");
            }
            world().addSystem(new EntitySystem(Phase.FIXED, world().family(Transform.class, Spin.class)) {
                @Override
                protected void process(int entity, float delta) {
                    float degrees = world().get(entity, Spin.class).degreesPerSecond * delta;
                    world().get(entity, Transform.class).rotate(UP, degrees);
                }
            });
        }
    }

    private DevToolsSmoke() {
    }

    public static void main(String[] args) {
        LogConfig.setDefaultLevel(LogLevel.DEBUG);
        String dir = System.getProperty("ember.assetsDir");
        EngineConfig config = new EngineConfig();
        config.devMode = true;
        config.backgroundColor.set(0.15f, 0.18f, 0.22f, 1f);
        config.components = registry -> registry.register(Spin.class, Spin::new);
        config.firstScene = Spinners::new;
        config.assetsDir = dir;
        config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));

        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setTitle("Ember3D dev tools smoke check");
        window.setWindowedMode(1280, 720);
        // DesktopGraphics.configure's settings (F3-005); ember-devtools may not depend on ember-desktop.
        window.setOpenGLEmulation(GLEmulation.GL30, 3, 3);
        window.setBackBufferConfig(8, 8, 8, 8, 24, 8, 0);
        new Lwjgl3Application(DevTools.wrap(new EmberGame(config)), window);
    }
}
