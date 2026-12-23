package dev.ember3d.demo.levels;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.particles.TrailSystem;
import dev.ember3d.terrain.TerrainPlantSystem;
import dev.ember3d.ui.Ui;
import java.util.Locale;

/** Plays a map, or a crypt thrown from a seed (F3-117). WASD or the stick walks, Escape goes back to the title. */
final class LevelScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final long LOAD_NANOS = 8_000_000L;
    private static final String DAY = "env.valley-day";
    private static final String EVENING = "env.valley-evening";
    private static final float DUSK_SECONDS = 4f;
    /** After so long a scripted walk has failed. */
    private static final float MOST_SECONDS = 120f;

    private final String level;
    private final Long seed;   // null: as the editor shows it
    private LevelPlay play;
    private Monitor monitor;
    private ScriptedWalker script;
    private FrameTimes times;
    private float played;
    private float goalAfter;
    private Label caption;
    private TopDownCamera camera;
    private boolean ready;
    private int storey = Integer.MIN_VALUE;
    private String shown = "";
    private long begun;

    LevelScene(String level, Long seed) {
        this.level = level;
        this.seed = seed;
    }

    /** Whether it is a dungeon file's, not a map. */
    static boolean isDungeon(String level) {
        return level.startsWith("dungeon.");
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
        if (!LevelsDemo.measure) {
            world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        }
        String environment = "env.crypt";
        if (isDungeon(level)) {
            play = new CryptPlay(world(), context.assets(), context.prefabs(), context.events(),
                    CryptPlay.layout(context.assets(), level, seed));
        } else {
            MapPlay map = new MapPlay(world(), context.assets(), context.prefabs(), context.events(), level);
            play = map;
            environment = map.level.environment();
            if (map.hasLand()) {
                world().addSystem(new TerrainPlantSystem(world(), context.renderer()));
            }
            if (map.monitor != World.NONE && map.camera != World.NONE && map.looksAt != World.NONE) {
                monitor = new Monitor(world(), context.renderer().views(), map.monitor, map.camera, map.looksAt);
            }
        }
        context.renderer().environment().show(environment);
        camera = world().add(world().create(), new TopDownCamera());
        camera.distance = 16f;
        camera.pitch = 54f;
        camera.yaw = play.start.z > play.goal.z ? 180f : 0f;
        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        world().addSystem(new TrailSystem(world(), context.particles()));
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
        buttons();
    }

    private void buttons() {
        Table row = new Table();
        row.setFillParent(true);
        row.top().left().pad(ui().dp(12f));
        caption = new Label("Building ...", ui().skin());
        row.add(caption).expandX().left().top();
        if (isDungeon(level)) {
            row.add(button(ui(), "Another", () -> context().scenes().replace(new LevelScene(level, seed == null ? 1L
                    : seed + 1L)))).padRight(ui().dp(8f));
        }
        if (DAY.equals(context().renderer().environment().current())) {
            row.add(button(ui(), "Day / evening", () -> context().renderer().environment().show(DAY.equals(
                    context().renderer().environment().current()) ? EVENING : DAY,
                            DUSK_SECONDS))).padRight(ui().dp(8f));
        }
        row.add(button(ui(), "Levels", this::back)).padRight(ui().dp(8f));
        ui().stage().addActor(row);
    }

    static TextButton button(Ui ui, String text, Runnable tapped) {
        TextButton out = new TextButton(text, ui.skin());
        out.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                tapped.run();
            }
        });
        return out;
    }

    private void back() {
        context().scenes().replace(new TitleScene());
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("back")) {
            back();
            return;
        }
        if (!ready) {
            ready = play.load(System.nanoTime() + LOAD_NANOS);
            if (!ready) {
                return;
            }
            LOG.info(String.format(Locale.ROOT, "%s: ready after %.0f ms, navmesh %s", level,
                    (System.nanoTime() - begun) / 1e6, play.baked ? "baked" : "built"));
            camera.target = world().ref(play.player);
            context().renderer().materials().warmUp(world());
            if (LevelsDemo.measure) {
                play.makePeace();
                script = new ScriptedWalker(play);
                times = new FrameTimes();
            }
        }
        if (script != null) {
            script.update(delta);
        }
        play.update(delta);
        if (times != null) {
            played += delta;
            if (play.won && goalAfter == 0f) {
                goalAfter = played;
            }
        }
        if (times != null && times.add(context().lastFrameWorkMillis()) && (play.won || played > MOST_SECONDS)) {
            LevelsDemo.out.accept(times.window(level));
            LevelsDemo.next(context(), times.line(level) + (play.won
                    ? String.format(Locale.ROOT, ", played to its goal in %.0f s", goalAfter) : ", goal NOT reached"));
            times = null;
        }
        Vector3 at = play.at(play.player);
        int now = play.tiles() == null ? 0 : play.tiles().storey(at.y + 1f);
        if (now != storey) {
            storey = now;
            play.showUpTo(now);
        }
        if (!shown.equals(play.locks.told)) {
            shown = play.locks.told;
            caption.setText(shown);
        } else if (shown.isEmpty() && caption.textEquals("Building ...")) {
            caption.setText(hint());
        }
    }

    private String hint() {
        return isDungeon(level) || level.equals(LevelsDemo.CRYPT) ? "Find the key, then the boss's room"
                : level.equals(LevelsDemo.HOUSE) ? "Something below opens a gate above; the screen shows where"
                : level.equals(LevelsDemo.VALLEY) ? "Follow the path to the hut on the hill" : "";
    }

    @Override
    protected void exit() {
        if (monitor != null) {
            monitor.remove();
        }
        if (play != null) {
            play.dispose();
        }
    }
}
