package dev.ember3d.demo.fpshd;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.demo.shooter.FrameTimes;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.Pilot;
import dev.ember3d.demo.shooter.ShotEffects;
import dev.ember3d.demo.shooter.StillViews;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.CoverDebugView;
import dev.ember3d.kit.character.AimBodySystem;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.FootIkSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.scene3d.LevelNode;
import java.util.Locale;

/**
 * The Depot in its window (F3-165). WASD or the left stick walks, the mouse or the right stick looks, the right button
 * aims through the sight, the left one shoots, Space jumps, C crouches, R reloads, T looks at the weapon, Q and 1 to 3
 * change weapons, Escape opens the menu; F3 shows cover and squads.
 */
final class DepotScene extends Scene implements DepotMenu.Actions {

    private static final Log LOG = Log.get("demo");
    private static final String SIGHT = "depot.sight";
    /** After so long a script has failed. */
    private static final float MOST_SECONDS = 240f;
    private static final int PREPARED_FRAMES = 4;
    private static final float AGAIN_SECONDS = 2.5f;

    private final String map;
    /** Once more after a fall: no menu before it. */
    private final boolean atOnce;
    private final CoverDebugView debug = new CoverDebugView();
    private LevelPlay play;
    private PlayerView view;
    private ShotEffects effects;
    private Hud hud;
    private DepotMenu menu;
    private Pilot pilot;
    private RangeRun range;
    private StillViews still;
    private FrameTimes times;
    private FrameTimes scoped;
    private boolean ready;
    private Image curtain;
    private int preparing;
    private boolean started;
    private Team unseen;
    private boolean finished;
    private float played;
    private float over;
    private long begun;

    DepotScene(String map, boolean atOnce) {
        this.map = map;
        this.atOnce = atOnce;
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
        if (FpsHdDemo.run == null) {
            world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        }
        world().addSystem(new AimBodySystem(world(), context.time()));
        int sight = Math.max(0, Math.min(Loadout.SIGHTS.length - 1, context.saves().settings().getInt(SIGHT, 1)));
        Loadout loadout = new Loadout(world(), context.prefabs(), PlayerView.NEAR, sight);
        play = new LevelPlay(world(), context.assets(), context.prefabs(), context.events(), context.time(),
                context.particles(), context.audio(), map, loadout.cast());
        play.ragdolls.maxRagdolls = 5;
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new FootIkSystem(world(), context.time(), play.characters));
        effects = new ShotEffects(world(), context.prefabs(), context.audio());
        view = new PlayerView(world(), context, play, loadout, effects);
        world().addSystem(view);
        hud = new Hud(ui(), context, play, view);
        context.audio().listenFromCamera();
        context.audio().setDefaultDistances(6f, 70f);
        context.renderer().environment().show(play.level.environment());
        if ("fight".equals(FpsHdDemo.run) || "walk".equals(FpsHdDemo.run)) {
            pilot = new Pilot(play, true);
        }
    }

    /** The map's words {@code puddle}, with the size. */
    private void puddles() {
        IntArray all = play.level.entities();
        DecalStyle style = DecalStyle.ofMaterial("material.puddle");
        for (int i = 0; i < all.size; i++) {
            LevelNode node = world().get(all.get(i), LevelNode.class);
            JsonValue words = node == null || node.properties == null ? null : new JsonReader().parse(node.properties);
            if (words != null && words.isObject() && words.has("puddle")) {
                Transform t = world().get(all.get(i), Transform.class);
                context().renderer().decals().spawn(style.setSize(words.getFloat("puddle")), t.position.x,
                        t.position.y, t.position.z, 0f, 1f, 0f, t.rotation.getYaw());
            }
        }
    }

    @Override
    protected void update(float delta) {
        if (!ready) {
            ready = play.load();
            if (!ready) {
                view.open();
                return;
            }
            prepare();
        }
        if (preparing > 0) {
            if (--preparing == 0) {
                curtain.remove();
                begin();
            }
            return;
        }
        if (FpsHdDemo.run == null && menu == null && context().input().justPressed("pause")) {
            open(false);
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
        view.update(delta);
        effects.update(delta);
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

    /** Some frames behind a curtain draw what would else be drawn for the first time in a fight. */
    private void prepare() {
        puddles();
        view.open();
        view.showAll();
        context().renderer().materials().warmUp(world());
        curtain = new Image(ui().skin().getDrawable("white"));
        curtain.setColor(Color.BLACK);
        curtain.setFillParent(true);
        ui().stage().addActor(curtain);
        preparing = PREPARED_FRAMES;
    }

    private void begin() {
        LOG.info(String.format(Locale.ROOT, "%s: ready after %.0f ms, navmesh %s, %d places for cover", map,
                (System.nanoTime() - begun) / 1e6, play.baked ? "baked" : "built", play.cover.size()));
        view.begin(FpsHdDemo.run != null);
        if (FpsHdDemo.run == null) {
            world().add(play.player, new CharacterControls());
            if (FpsHdDemo.peace) {
                play.makePeace();
            }
            if (atOnce) {
                goOn();
            } else {
                open(true);
            }
        } else {
            script();
        }
    }

    private void script() {
        String run = FpsHdDemo.run;
        FpsHdDemo.out.accept(String.format(Locale.ROOT, "loading %.2f s", (System.nanoTime() - FpsHdStart.NANOS) / 1e9));
        times = new FrameTimes();
        if (FpsHdDemo.gpu != null) {
            FpsHdDemo.gpu.begin();
        }
        if (!"fight".equals(run)) {
            play.makePeace();
        }
        if (pilot != null) {
            pilot.begin();
            hud.visible(true);
        } else if (run.startsWith("look:")) {
            still = new StillViews(run.substring(5));
            view.camera.enabled = false;
            view.held().show(false);
        } else {
            range = new RangeRun(play, view);
            scoped = new FrameTimes();
            hud.visible(true);
        }
    }

    /** Before the start the world runs, so that the weapon is seen, but nobody sees the player. */
    private void open(boolean start) {
        if (start) {
            unseen = world().get(play.player, Team.class);
            world().remove(play.player, Team.class);
            world().get(play.player, CharacterControls.class).locked = true;
            view.camera.lookAxis = null;
        } else {
            context().time().setPaused(true);
        }
        context().input().setMouseCaught(false);
        context().input().pushContext("ui");
        view.locked = true;
        menu = new DepotMenu(ui(), context().strings(), this, start);
    }

    private void close() {
        if (menu != null) {
            menu.close();
            menu = null;
            context().input().popContext();
        }
    }

    @Override
    public void goOn() {
        close();
        context().time().setPaused(false);
        context().input().setMouseCaught(true);
        view.locked = false;
        if (!started) {
            started = true;
            world().get(play.player, CharacterControls.class).locked = false;
            view.camera.lookAxis = "look";
            if (unseen != null) {
                world().add(play.player, unseen);
            }
            hud.visible(true);
            hud.say("depot.goal", 7f);
            context().saves().flush();
        }
    }

    @Override
    public void again() {
        replace(false);
    }

    private void replace(boolean once) {
        close();
        context().time().setPaused(false);
        context().scenes().replace(new DepotScene(map, once));
    }

    @Override
    public void nextSight() {
        view.mount((view.loadout.sight() + 1) % Loadout.SIGHTS.length);
        context().saves().settings().set(SIGHT, view.loadout.sight());
    }

    @Override
    public int sight() {
        return view.loadout.sight();
    }

    @Override
    public void quit() {
        Gdx.app.exit();
    }

    private void end(float delta) {
        if (over == 0f) {
            hud.say(play.won ? play.goalTold : "told.fallen", 30f);
        }
        over += delta;
        if (play.lost && over > AGAIN_SECONDS) {
            replace(true);
        } else if (play.won && over > AGAIN_SECONDS && menu == null) {
            open(false);
        }
    }

    /** A run lasts until it is over and there are enough frames. */
    private void measure(float delta) {
        played += delta;
        boolean ends = range != null ? range.done() : still != null || play.won || play.lost;
        boolean enough = times.add(context().lastFrameWorkMillis());
        if (range != null) {
            if (range.scoped()) {
                scoped.add(context().lastFrameWorkMillis());
            } else {
                scoped.skip();
            }
        }
        if (finished || !(ends && enough) && played < MOST_SECONDS) {
            return;
        }
        finished = true;
        FpsHdDemo.out.accept(times.line(FpsHdDemo.run) + (range != null ? ", " + range.told()
                : play.won ? ", played to its goal" : play.lost ? ", the player fell" : still != null ? ""
                : ", goal NOT reached"));
        if (range != null) {
            FpsHdDemo.out.accept(scoped.line("through the scope"));
        }
        if (FpsHdDemo.gpu != null) {
            FpsHdDemo.out.accept(FpsHdDemo.gpu.line());
        }
        FpsHdDemo.out.accept("done");
        Gdx.app.exit();
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        close();
        if (view != null) {
            view.leave();
        }
        if (play != null) {
            play.dispose();
        }
    }
}
