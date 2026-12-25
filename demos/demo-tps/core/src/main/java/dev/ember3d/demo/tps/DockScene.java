package dev.ember3d.demo.tps;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.ShoulderCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.demo.shooter.FrameTimes;
import dev.ember3d.demo.shooter.Pilot;
import dev.ember3d.demo.shooter.ShotEffects;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.CoverDebugView;
import dev.ember3d.kit.character.AimBodySystem;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.FootIkSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.cover.CoverControlsSystem;
import dev.ember3d.kit.physics.Exploded;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.scene3d.LevelNode;
import java.util.Locale;

/**
 * The Dry Dock in its window (F3-164). WASD or the left stick walks, the mouse or the right stick looks, the right button
 * aims, the left one shoots, Space takes cover, V vaults, C crouches, G throws, R reloads, Q and 1 to 3 change weapons,
 * E looks over the other shoulder, Escape opens the menu; F3 shows cover and squads.
 */
final class DockScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final float MOST_SECONDS = 600f;
    private static final float AGAIN_SECONDS = 3f;
    private static final float TOUR_SECONDS = 40f;
    private static final float FIGHT_SECONDS = 45f;
    private static final int SLOT = 0;

    private final String map;
    private final SavedGame from;
    private final CoverDebugView debug = new CoverDebugView();
    private DockPlay play;
    private Hero hero;
    private Hud hud;
    private ShotEffects effects;
    private DockGraphics graphics;
    private PauseMenu menu;
    private Pilot pilot;
    private CameraFlight flight;
    private FrameTimes times;
    private boolean ready;
    private boolean finished;
    private float played;
    private float over;
    private float thrown;
    private long begun;

    DockScene(String map, SavedGame from) {
        this.map = map;
        this.from = from;
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
        graphics = DockGraphics.read(context.saves().settings(), context.renderer().graphicsLevel());
        if (TpsDemo.run == null) {
            graphics.apply(context.renderer());
        }
        var camera = context.renderer().camera();
        world().addSystem(new CharacterControlsSystem(world(), context.input(), camera));
        world().addSystem(new CoverControlsSystem(world(), context.input(), camera));
        world().addSystem(new AimBodySystem(world(), context.time()));
        play = new DockPlay(world(), context.assets(), context.prefabs(), context.events(), context.time(),
                context.particles(), context.audio(), map, from);
        play.level.ragdolls.maxRagdolls = 5;
        if (TpsDemo.run == null) {
            play.saved = this::save;
        }
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new FootIkSystem(world(), context.time(), play.level.characters));
        world().addSystem(new ShoulderCameraSystem(world(), camera, context.time(), context.input(),
                new PhysicsCameraProbe(play.level.physics)));
        effects = new ShotEffects(world(), context.prefabs(), context.audio());
        hero = new Hero(world(), context, play, effects);
        world().addSystem(hero);
        hud = new Hud(ui(), context, world(), play, hero);
        hud.visible(false);
        context.audio().listenFromCamera();
        context.audio().setDefaultDistances(6f, 70f);
        context.renderer().environment().show(play.level.level.environment());
        context.events().on(Exploded.class, e -> {
            float far = camera.position.dst(e.x(), e.y(), e.z());
            hero.shake.addTrauma(MathUtils.clamp(1f - far / 25f, 0f, 0.8f));
        });
        if ("fight".equals(TpsDemo.run) || "play".equals(TpsDemo.run)) {
            pilot = new Pilot(play.level, true, play::way);
            pilot.careful = 0.7f;
            pilot.sees = 360f;
        }
        lookFromStart();
    }

    /** While it loads the camera already stands behind the start. */
    private void lookFromStart() {
        var camera = context().renderer().camera();
        Vector3 at = play.level.at(play.level.level.spawnPoints("player", new IntArray()).first());
        camera.position.set(at).add(0.5f, 1.7f, -3.2f);
        camera.up.set(Vector3.Y);
        camera.lookAt(at.x, at.y + 1.5f, at.z + 8f);
        camera.fieldOfView = 60f;
        camera.update();
    }

    /** The map's words {@code puddle}, with the size. */
    private void puddles() {
        IntArray all = new IntArray(play.level.level.entities());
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
        context().renderer().environment().values().stops += graphics.stops();   // on top of what the level says
        if (!ready) {
            ready = play.load();
            if (!ready) {
                return;
            }
            begin();
        }
        if (pilot == null && flight == null && context().input().justPressed("pause") && menu == null) {
            pause(true);
        }
        if (context().time().paused()) {
            return;
        }
        if (pilot != null) {
            pilot.update(delta);
            throwForScript(delta);
        }
        play.update(delta);
        hero.update(delta);
        effects.update(delta);
        hud.update(delta);
        if (flight != null) {
            hero.rig.enabled = false;
            flight.update(context().renderer().camera(), delta);
        }
        if (context().debug().isVisible()) {
            debug.draw(context().debug(), world(), play.level.cover, play.level.squads);
        }
        if (times != null) {
            measure(delta);
        } else if (play.level.lost || play.level.won) {
            end(delta);
        }
    }

    private void begin() {
        puddles();
        LOG.info(String.format(Locale.ROOT, "%s: ready after %.0f ms, navmesh %s, %d places for cover", map,
                (System.nanoTime() - begun) / 1e6, play.level.baked ? "baked" : "built", play.level.cover.size()));
        hero.view = graphics.view;
        if (TpsDemo.run == null) {
            hud.visible(true);
            context().input().setMouseCaught(true);
        } else {
            TpsDemo.out.accept(String.format(Locale.ROOT, "loading %.2f s, %d MB used",
                    (System.nanoTime() - TpsStart.NANOS) / 1e9, Gdx.app.getNativeHeap() / 1048576));
            times = new FrameTimes();
            if (TpsDemo.gpu != null) {
                TpsDemo.gpu.begin();
            }
            if (pilot == null) {
                play.level.makePeace();
                flight = TpsDemo.run.startsWith("look:") ? new CameraFlight(TpsDemo.run.substring(5), TOUR_SECONDS)
                        : new CameraFlight(world(), play.level.level, TOUR_SECONDS);
            } else {
                hud.visible(true);
                hud.hints = false;
            }
        }
        hero.begin(TpsDemo.run != null);
        if (pilot != null) {
            pilot.begin();
        }
        context().renderer().materials().warmUp(world());
        hero.fade(0.5f);   // what the camera comes close to is drawn by a shader of its own
        context().renderer().materials().warmUp(world());
        hero.fade(1f);
    }

    /** The script throws at one with a shield, whom its shots do not hurt. */
    private void throwForScript(float delta) {
        thrown -= delta;
        ScriptThrows.update(play, thrown <= 0f, () -> thrown = 3.2f);
    }

    private void pause(boolean paused) {
        context().time().setPaused(paused);
        context().input().setMouseCaught(!paused);
        hero.locked = paused;
        if (!paused) {
            closeMenu();
            context().saves().flush();
            return;
        }
        boolean has = context().saves().load(SLOT).ok();
        context().input().pushContext("ui");
        menu = new PauseMenu(ui(), context().strings(), context().audio(), graphics, has, new PauseMenu.Actions(
                () -> pause(false), this::fromSaved, () -> replace(null), this::graphicsChanged, this::language,
                () -> Gdx.app.exit()));
    }

    private void closeMenu() {
        if (menu != null) {
            menu.close();
            menu = null;
            context().input().popContext();
        }
    }

    private void graphicsChanged() {
        graphics.apply(context().renderer());
        graphics.write(context().saves().settings());
        hero.view = graphics.view;
        context().renderer().camera().fieldOfView = graphics.view;   // seen behind the menu, while the game waits
        context().renderer().camera().update();
    }

    private void language() {
        String next = "de".equals(context().strings().language()) ? "en" : "de";
        context().strings().setLanguage(next);
        context().saves().settings().set(dev.ember3d.app.EngineSettings.LANGUAGE, next);
        hud.renew();
    }

    private void save(SavedGame game) {
        SaveData data = new SaveData();
        data.put(SavedGame.KEY, game, SavedGame.CODEC);
        context().saves().saveLater(SLOT, new SlotMeta(map, played, "point " + game.point()), data, result -> {
            if (result.ok()) {
                hud.say("told.saved", 2.5f);
                context().audio().play("sfx.saved");
            } else {
                LOG.warn("Not saved: " + result.error());
            }
        });
    }

    private void fromSaved() {
        LoadResult kept = context().saves().load(SLOT);
        replace(kept.ok() ? kept.data().get(SavedGame.KEY, SavedGame.CODEC, null) : null);
    }

    private void replace(SavedGame game) {
        context().time().setPaused(false);
        context().scenes().replace(new DockScene(map, game));
    }

    private void end(float delta) {
        if (over == 0f) {
            hud.say(play.level.won ? play.level.goalTold : "told.fallen", 30f);
        }
        over += delta;
        if (play.level.lost && over > AGAIN_SECONDS) {
            fromSaved();
        } else if (play.level.won && over > AGAIN_SECONDS && menu == null) {
            pause(true);
        }
    }

    /** A run lasts until it is over and there are enough frames. */
    private void measure(float delta) {
        played += delta;
        boolean ends = play.level.won || play.level.lost;
        boolean over = flight != null ? flight.done() : "fight".equals(TpsDemo.run) ? played > FIGHT_SECONDS : ends;
        boolean enough = times.add(context().lastFrameWorkMillis());
        if (finished || !(over && enough) && played < MOST_SECONDS) {
            return;
        }
        finished = true;
        Health h = world().get(play.level.player, Health.class);
        TpsDemo.out.accept(times.line(TpsDemo.run) + (flight != null ? "" : play.level.won ? ", played to its goal"
                : play.level.lost ? ", the player fell" : ", " + play.stage() + ", health " + h.current + ", "
                + play.level.soldiers.alive() + " soldiers left") + String.format(Locale.ROOT, ", after %.0f s", played));
        if (TpsDemo.gpu != null) {
            TpsDemo.out.accept(TpsDemo.gpu.line());
        }
        TpsDemo.out.accept("done");
        Gdx.app.exit();
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        closeMenu();
        if (play != null) {
            play.dispose();
        }
    }
}
