package dev.ember3d.demo.fps;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.demo.shooter.FrameTimes;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.Pilot;
import dev.ember3d.demo.shooter.StillViews;
import dev.ember3d.kit.ai.CoverDebugView;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.common.HitFlashSystem;
import java.util.Locale;

/**
 * Plays a level in first person (F3-131): WASD or the stick walks, the mouse or a finger at the right looks, the left
 * button shoots, the right one aims, Space jumps, C crouches, R reloads, Q and 1 to 3 change weapons; F3 shows cover
 * and squads.
 */
final class DepotScene extends Scene {

    private static final Log LOG = Log.get("demo");
    /** After so long a script has failed. */
    private static final float MOST_SECONDS = 240f;
    private static final float AGAIN_SECONDS = 2.5f;

    private final String map;
    private LevelPlay play;
    private Eyes eyes;
    private Hud hud;
    private Pilot pilot;
    private RangeRun range;
    private StillViews still;
    private FrameTimes times;
    private Table menu;
    private final CoverDebugView debug = new CoverDebugView();
    private boolean ready;
    private boolean finished;
    private float played;
    private float over;
    private long begun;

    DepotScene(String map) {
        this.map = map;
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
        boolean scripted = FpsDemo.run != null;
        if (!scripted) {
            world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        }
        play = new LevelPlay(world(), context.assets(), context.prefabs(), context.events(), context.time(),
                context.particles(), context.audio(), map, FpsDemo.cast());
        world().addSystem(new HitFlashSystem(world(), context.events()));
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        eyes = new Eyes(world(), context, play);
        hud = new Hud(ui(), world(), context.events(), play, eyes);
        context.audio().listenFromCamera();
        context.renderer().environment().show(play.level.environment());
        if ("fight".equals(FpsDemo.run) || "walk".equals(FpsDemo.run)) {
            pilot = new Pilot(play, true);
        }
        context.input().setMouseCaught(!scripted);
        menu();
    }

    private void menu() {
        menu = new Table();
        menu.setFillParent(true);
        menu.setVisible(false);
        menu.add(button("Go on", () -> pause(false))).width(ui().dp(200f)).pad(ui().dp(6f)).row();
        menu.add(button("From the start", this::again)).width(ui().dp(200f)).pad(ui().dp(6f)).row();
        ui().stage().addActor(menu);
    }

    private TextButton button(String text, Runnable tapped) {
        TextButton out = new TextButton(text, ui().skin());
        out.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                tapped.run();
            }
        });
        return out;
    }

    private void pause(boolean paused) {
        menu.setVisible(paused);
        context().time().setPaused(paused);
        context().input().setMouseCaught(!paused);
    }

    private void again() {
        context().time().setPaused(false);
        context().scenes().replace(new DepotScene(map));
    }

    @Override
    protected void update(float delta) {
        if (!ready) {
            ready = play.load();
            if (!ready) {
                eyes.open();
                return;
            }
            begin();
        }
        if (context().input().justPressed("pause")) {
            pause(!menu.isVisible());
        }
        if (context().time().paused()) {
            return;
        }
        if (pilot != null) {
            pilot.update(delta);
        }
        if (range != null) {
            range.update(delta);
        }
        play.update(delta);
        if (still == null) {
            eyes.update(delta, pilot != null || range != null);
        }
        hud.update(delta);
        if (still != null) {
            still.update(context().renderer().camera(), delta);
        }
        if (context().debug().isVisible()) {
            debug.draw(context().debug(), world(), play.cover, play.squads);
        }
        if (times != null) {
            measure(delta);
        } else if (play.lost || play.won) {
            end(delta);
        }
    }

    private void begin() {
        LOG.info(String.format(Locale.ROOT, "%s: ready after %.0f ms, navmesh %s, %d places for cover", map,
                (System.nanoTime() - begun) / 1e6, play.baked ? "baked" : "built", play.cover.size()));
        if (FpsDemo.run == null) {
            world().add(play.player, new CharacterControls());
            hud.say("Find the switch upstairs in the hall; the way out is behind it", 7f);
        } else {
            times = new FrameTimes();
            hud.say("", 0f);
            if (!"fight".equals(FpsDemo.run)) {
                play.makePeace();
            }
            if (pilot != null) {
                pilot.begin();
            } else if (FpsDemo.run.startsWith("look:")) {
                still = new StillViews(FpsDemo.run.substring(5));
                eyes.camera.enabled = false;
            } else {
                range = new RangeRun(play, eyes);
            }
        }
        eyes.begin();
        if (still != null) {
            eyes.putAway();
        }
        context().renderer().materials().warmUp(world());
    }

    private void end(float delta) {
        if (over == 0f) {
            hud.say(play.won ? play.goalTold : "You fell. Once more ...", 30f);
        }
        over += delta;
        if (play.lost && over > AGAIN_SECONDS) {
            again();
        } else if (play.won && over > AGAIN_SECONDS && !menu.isVisible()) {
            pause(true);
        }
    }

    /** A run lasts until it is over and there are enough frames. */
    private void measure(float delta) {
        played += delta;
        boolean over = range != null ? range.done() : still != null || play.won || play.lost;
        boolean enough = times.add(context().lastFrameWorkMillis());
        if (finished || !(over && enough) && played < MOST_SECONDS) {
            return;
        }
        finished = true;
        FpsDemo.out.accept(times.window(FpsDemo.run));
        FpsDemo.out.accept(times.line(FpsDemo.run) + (range != null ? ", " + range.told()
                : play.won ? ", played to its goal" : play.lost ? ", the player fell" : ", goal NOT reached"));
        FpsDemo.out.accept("done");
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        if (eyes != null) {
            eyes.end();
        }
        if (play != null) {
            play.dispose();
        }
    }
}
