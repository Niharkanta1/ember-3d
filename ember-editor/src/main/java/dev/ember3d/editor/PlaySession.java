package dev.ember3d.editor;

import com.badlogic.gdx.graphics.Texture;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.GameProject;
import dev.ember3d.app.Scene;
import dev.ember3d.app.SceneManager;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.Time;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.PanelFlags;
import dev.ember3d.devtools.internal.ToMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The copy of the open project that is played beside the one that is edited (F3-108). What goes wrong in it ends it and
 * nothing else.
 */
final class PlaySession {

    static final float LEAST_SPEED = 0.1f;
    static final float MOST_SPEED = 4f;
    private static final Log LOG = Log.get("editor");
    private static final int LOOK_EVERY = 20;   // frames between two looks at the scenes

    final EmbeddedTools.PanelView view = new EmbeddedTools.PanelView("Game###game");

    private GameHost game;
    private Texture picture;
    private PlayRequest request;    // the last one, for Restart
    private String error;           // why it did not start or has ended
    private List<EmbeddedTools.PlayedScene> scenes = List.of();
    private int untilLook;

    /**
     * Starts a copy, in place of one that runs.
     *
     * @param beside the copy that is edited, which gives its classes
     * @param files read in place of those on disk, by path
     */
    void start(PlayRequest what, GameHost beside, Map<String, byte[]> files, PanelFlags panels, ToMap toMap) {
        stop();
        request = what;
        long start = System.nanoTime();
        ProjectFile project = beside.file();
        boolean piece = what.map() != null && beside.tools().isPiece(what.map());
        GameHost next = new GameHost(project, project.saves(), (int) view.width, (int) view.height);
        next.left = (int) view.x;
        next.top = (int) view.y;
        next.ignored = path -> path.endsWith(".map.json");   // a map saved now is for the next run
        try {
            next.open(null, beside, view, panels, null, (its, config) -> prepare(what, piece, files, its, config));
            next.tools().setToMap(toMap);
            game = next;
            untilLook = 0;
            LOG.info("Playing " + (what.map() == null ? project.name() : what.map()) + " after "
                    + (System.nanoTime() - start) / 1_000_000 + " ms");
        } catch (Exception | LinkageError problem) {
            next.close();
            failed(problem, project);
        }
    }

    private static void prepare(PlayRequest what, boolean piece, Map<String, byte[]> files, GameProject project,
            EngineConfig config) {
        config.assetOverlay = files.isEmpty() ? null : files::get;
        if (what.map() != null) {
            config.firstScene = () -> {
                Scene scene = project.mapScene(what.map());
                Objects.requireNonNull(scene, () -> project.getClass().getSimpleName()
                        + ".mapScene has no scene for " + what.map());
                return piece ? new Loading(what.map(), scene) : scene;
            };
        }
    }

    /** Loads the group of a piece of a land, which no game has at its start (F3-184), and goes on to the map. */
    private static final class Loading extends Scene {
        private final String map;
        private final Scene next;

        Loading(String map, Scene next) {
            this.map = map;
            this.next = next;
        }

        @Override
        protected void enter(EngineContext context) {
            Assets assets = context.assets();
            assets.groups(map).forEach(group -> assets.loadGroup(group).finish());
            context.scenes().replace(next);
        }
    }

    /** One frame. Returns whether the game still runs. */
    boolean render() {
        if (game == null) {
            return false;
        }
        try {
            game.render();
            picture = game.copyPicture(picture);
            SceneManager stack = game.game().context().scenes();
            if (game.exitAsked() || stack.current() == null && !stack.inTransition()) {
                LOG.info("The game has ended");
                stop();
                return false;
            }
            if (--untilLook < 0) {
                untilLook = LOOK_EVERY;
                scenes = game.tools().scenes();
            }
            return true;
        } catch (RuntimeException | LinkageError | StackOverflowError problem) {
            failed(problem, game.file());
            return false;
        }
    }

    void size(int width, int height) {
        try {
            game.size(width, height);
        } catch (RuntimeException | LinkageError problem) {
            failed(problem, game.file());
        }
    }

    /** Runs something in the game; an exception ends it. */
    void inside(Runnable code) {
        try {
            game.inside(code);
        } catch (RuntimeException | LinkageError problem) {
            failed(problem, game.file());
        }
    }

    void failed(Throwable problem, ProjectFile project) {
        LOG.error("The played game failed", problem);
        String text = GameHost.describe(problem, project.id());
        stop();
        error = text;
    }

    /** Does not start, and shows why. */
    void refuse(PlayRequest what, String why) {
        stop();
        request = what;
        error = why;
        LOG.warn(why);
    }

    void stop() {
        error = null;
        scenes = List.of();
        view.hovered = false;
        view.focused = false;
        if (game != null) {
            GameHost ending = game;
            game = null;
            ending.close();
        }
    }

    /** Another project comes: also forgets what was played. */
    void clear() {
        stop();
        request = null;
        if (picture != null) {
            picture.dispose();
            picture = null;
        }
    }

    boolean isRunning() {
        return game != null;
    }

    /** Whether its panel is there: while it runs, and after an error until that is closed. */
    boolean isShown() {
        return game != null || error != null;
    }

    GameHost game() {
        return game;
    }

    Texture picture() {
        return picture;
    }

    String error() {
        return error;
    }

    PlayRequest request() {
        return request;
    }

    /** The scenes on the stack, the running one first; looked at a few times a second. */
    List<EmbeddedTools.PlayedScene> scenes() {
        return scenes;
    }

    // ---- Time ----

    private Time time() {
        return game.game().context().time();
    }

    boolean isPaused() {
        return game != null && time().paused();
    }

    void pause(boolean on) {
        time().setPaused(on);
    }

    /** One step of the simulation, 1/60 s in most games, while paused. */
    void step() {
        time().step();
    }

    float speed() {
        return time().timeScale();
    }

    void speed(float times) {
        time().setTimeScale(Math.max(LEAST_SPEED, Math.min(MOST_SPEED, times)));
    }
}
