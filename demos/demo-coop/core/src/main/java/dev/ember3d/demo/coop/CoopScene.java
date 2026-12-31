package dev.ember3d.demo.coop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.app.SplitScreen;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.GroupCamera;
import dev.ember3d.camera.GroupCameraSystem;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.PlayerDeviceLost;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.kit.character.GroupEdgeSystem;
import dev.ember3d.kit.character.TwinStickControl;
import dev.ember3d.kit.character.TwinStickControlSystem;
import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Downed;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HitFlashSystem;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.GraphicsLevel;
import java.util.List;
import java.util.Locale;

/**
 * The game's picture, sound and controls (F3-182); its rules are in {@link CoopGame}. People come and go by their
 * seats, in one picture for all or in a part of the window for each; Esc or Start pauses, C changes the camera.
 */
final class CoopScene extends Scene {

    private static final Log LOG = Log.get("budget");
    private static final int DECALS = 80;
    private static final float END_SECONDS = 5f;

    private final CoopDemo.Options options;
    private final TopDownCamera[] rigs = new TopDownCamera[PlayerInputs.MOST];
    private final Label[] huds = new Label[PlayerInputs.MOST];
    private final Table[] panels = new Table[PlayerInputs.MOST];
    private final Table row = new Table();
    /** Which texts are where: a bit for each seat, and one for the split. */
    private int placed = -1;
    private final int[] shownHud = new int[PlayerInputs.MOST];
    private final Vector3 at = new Vector3();
    private FrameTimes times;
    private CoopGame game;
    private ActorAnimation animation;
    private SplitScreen split;
    private GroupCamera together;
    private CameraShake shake;
    private Label caption;
    private int shownCaption = -1;
    private float endIn = -1f;
    private boolean told;

    CoopScene(CoopDemo.Options options) {
        this.options = options;
    }

    @Override
    protected void enter(EngineContext context) {
        PlayerInputs seats = context.playerInputs();
        context.time().setPaused(false);
        if (options.auto) {   // what the limits are for
            context.renderer().setGraphicsLevel(GraphicsLevel.MEDIUM);
        }
        context.renderer().lighting().ambientIntensity = 0.45f;
        context.renderer().decals().setCapacity(DECALS);
        defineEffects(context.particles());
        addSun();
        game = new CoopGame(world(), context.events(), context.assets(), context.prefabs(), options.seed);
        game.measured = options.measure;
        game.wanted = options.enemies;
        if (options.auto) {
            world().addSystem(new CoopBot(game, options.help));
        } else {
            seats.setJoining(true);
            world().addSystem(new TwinStickControlSystem(world(), seats));
        }
        world().addSystem(new GroupEdgeSystem(world()));
        game.addSystems(context.events(), context.time(), context.renderer().decals());
        game.projectiles.decalStyle("scorch", new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(20f, 2f))
                .particles(context.particles()).audio(context.audio());
        world().addSystem(new HitFlashSystem(world(), context.events()));
        animation = new ActorAnimation(world(), game::isHelping);
        world().addSystem(animation);
        addCameras(context);
        addTexts();
        game.projectiles.warm("prefab.bolt.player", 32);
        game.projectiles.warm("prefab.bolt.enemy", 96);
        context.events().on(Damaged.class, this::damaged);
        context.events().on(Died.class, e -> burst(e.entity()));
        context.events().on(PlayerDeviceLost.class, e -> context.time().setPaused(true));
        people();
        context.renderer().materials().warmUp(world());
        times = new FrameTimes(options.seconds);
    }

    @Override
    protected void exit() {
        split.dispose();
        context().playerInputs().setJoining(false);
    }

    private void defineEffects(Particles particles) {
        ParticleEffect muzzle = new ParticleEffect()
                .setColors(new Color(1f, 0.95f, 0.6f, 1f), new Color(1f, 0.5f, 0.1f, 0f))
                .setSizes(0.22f, 0.02f).setSpeed(2f, 4f).setLifetime(0.06f, 0.12f);
        muzzle.count = 4;
        muzzle.spread = 25f;
        particles.define("muzzle", muzzle);
        ParticleEffect sparks = new ParticleEffect()
                .setColors(new Color(1f, 0.85f, 0.4f, 1f), new Color(1f, 0.25f, 0.05f, 0f))
                .setSizes(0.1f, 0.03f).setSpeed(3f, 7f).setLifetime(0.15f, 0.35f);
        sparks.count = 7;
        sparks.spread = 70f;
        sparks.gravity = 10f;
        sparks.stretch = 0.03f;
        particles.define("sparks", sparks);
        ParticleEffect poof = new ParticleEffect()
                .setColors(new Color(0.75f, 0.7f, 0.85f, 0.8f), new Color(0.4f, 0.35f, 0.5f, 0f))
                .setSizes(0.35f, 0.9f).setSpeed(1f, 3f).setLifetime(0.4f, 0.8f);
        poof.additive = false;
        poof.count = 14;
        poof.spread = 180f;
        poof.drag = 2f;
        particles.define("poof", poof);
    }

    private void addSun() {
        int sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(10f, 20f, 7f);
        t.lookAt(0f, 0f, 0f);
        DirectionalLight light = world().add(sun, new DirectionalLight());
        light.color.set(1f, 0.95f, 0.88f, 1f);
        light.intensity = 3f;
    }

    private void addCameras(EngineContext context) {
        split = new SplitScreen(context, ui()).setSplit(options.split).setUiScale(1f);
        if (options.auto) {
            split.setPeople(options.players);
        }
        context.renderer().seeThrough().setEnabled(!options.plain).setRadius(0.09f);
        int camera = world().create();
        together = world().add(camera, new GroupCamera());
        together.pitch = 57f;
        together.nearest = 15f;
        together.farthest = 27f;
        together.bounds = new Rectangle(-13f, -9f, 26f, 18f);
        shake = world().add(camera, new CameraShake());
        for (int seat = 0; seat < rigs.length; seat++) {
            TopDownCamera rig = world().add(world().create(), new TopDownCamera());
            rig.seat = seat;
            rig.pitch = 57f;
            rig.distance = 16f;
            rig.bounds = new Rectangle(-13f, -9f, 26f, 18f);
            rigs[seat] = rig;
        }
        world().addSystem(new TopDownCameraSystem(world(), split, context.time()));
        world().addSystem(new GroupCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    private void addTexts() {
        caption = new Label("", ui().skin());
        caption.setAlignment(Align.center);
        ui().root().top().add(panel(caption)).padTop(ui().dp(8f)).row();
        ui().root().add(row).expand().bottom().padBottom(ui().dp(8f));
        for (int seat = 0; seat < huds.length; seat++) {
            huds[seat] = new Label("", ui().skin());
            huds[seat].setColor(CoopGame.COLORS[seat]);
            panels[seat] = panel(huds[seat]);
            shownHud[seat] = -1;
        }
    }

    /** Each person's text in their part, or all in a row in one picture. */
    private void placeTexts() {
        int now = options.split ? 1 << PlayerInputs.MOST : 0;
        for (int seat = 0; seat < huds.length; seat++) {
            now |= game.isIn(seat) || game.isWaiting(seat) ? 1 << seat : 0;
        }
        if (now == placed) {
            return;
        }
        placed = now;
        row.clear();
        for (int seat = 0; seat < huds.length; seat++) {
            split.ui(seat).clear();
            if ((now & 1 << seat) == 0) {
                continue;
            }
            if (options.split) {
                split.ui(seat).bottom().add(panels[seat]).padBottom(ui().dp(8f));
            } else {
                row.add(panels[seat]).pad(0f, ui().dp(6f), 0f, ui().dp(6f));
            }
        }
    }

    private Table panel(Label label) {
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(label).pad(ui().dp(5f), ui().dp(10f), ui().dp(5f), ui().dp(10f));
        panel.setTouchable(Touchable.disabled);
        return panel;
    }

    private void damaged(Damaged e) {
        animation.hurt(e.target());
        for (int hero : game.heroes) {
            if (e.target() == hero) {
                shake.addTrauma(0.25f);
                world().transforms().getWorldPosition(hero, at);
                context().audio().playAt("sfx.hurt", at.x, at.y, at.z);
            }
        }
    }

    private void burst(int entity) {
        if (world().isAlive(entity)) {
            world().transforms().getWorldPosition(entity, at);
            context().particles().burst("poof", at.x, at.y + 0.6f, at.z, 0f, 1f, 0f);
            context().audio().playAt("sfx.death", at.x, at.y, at.z);
        }
    }

    /** Figures for those who have a seat, and none for those who left. */
    private void people() {
        PlayerInputs seats = context().playerInputs();
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            boolean here = options.auto ? seat < options.players : seats.isTaken(seat);
            if (here) {
                game.join(seat);
            } else if (game.isIn(seat) || game.isWaiting(seat)) {
                game.leave(seat);
            }
        }
    }

    @Override
    protected void update(float delta) {
        EngineContext context = context();
        if (!options.auto && controls(context)) {
            return;
        }
        people();
        if (!context.time().paused()) {
            game.update(delta);
        }
        follow();
        split.update();
        texts();
        if (options.auto) {
            script();
        } else if (game.state() != CoopGame.State.PLAYING) {
            endIn = endIn < 0f ? END_SECONDS : endIn - context.time().unscaledDelta();
            if (endIn <= 0f) {
                context.scenes().replace(new LobbyScene(options));
            }
        }
    }

    /** @return whether the scene is left */
    private boolean controls(EngineContext context) {
        PlayerInputs seats = context.playerInputs();
        if (context.input().justPressed("camera")) {
            options.split = !options.split;
            split.setSplit(options.split);
        }
        boolean pause = false;
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            pause |= seats.isTaken(seat) && seats.input(seat).justPressed("pause");
            if (context.time().paused() && seats.isTaken(seat) && seats.input(seat).justPressed("leave")) {
                seats.leave(seat);   // while it is paused
            }
        }
        if (pause) {
            context.time().setPaused(!context.time().paused());
        }
        if (seats.count() == 0) {
            context.scenes().replace(new LobbyScene(options));
            return true;
        }
        return false;
    }

    /** The cameras and the see-through windows follow whoever is there. */
    private void follow() {
        together.enabled = !options.split;
        together.targets.clear();
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            boolean in = game.isIn(seat);
            rigs[seat].enabled = options.split && in;
            if (!in) {
                rigs[seat].target = null;
                continue;
            }
            int hero = game.heroes[seat];
            if (rigs[seat].target == null || !rigs[seat].target.isAlive(world())) {
                rigs[seat].target = world().ref(hero);
                if (!options.auto && world().get(hero, TwinStickControl.class) == null) {
                    world().add(hero, new TwinStickControl()).seat = seat;
                }
            }
            if (game.stands(seat) || game.canBeHelped(seat)) {   // who cannot be helped holds nobody back
                together.targets.add(rigs[seat].target);
            }
            world().transforms().getWorldPosition(hero, at);
            split.setFocus(seat, at.x, at.y + 0.9f, at.z);
        }
    }

    // ---- Texts, made anew only when something in them changed ----

    private void texts() {
        placeTexts();
        for (int seat = 0; seat < huds.length; seat++) {
            int key = hudKey(seat);
            if (key != shownHud[seat]) {
                shownHud[seat] = key;
                huds[seat].setText(hud(seat));
            }
        }
        int key = captionKey();
        if (key != shownCaption) {
            shownCaption = key;
            caption.setText(caption());
        }
    }

    private int hudKey(int seat) {
        if (!game.isIn(seat)) {
            return game.isWaiting(seat) ? 1 : 0;
        }
        Downed d = world().get(game.heroes[seat], Downed.class);
        if (d.down) {
            return 1000 + (int) Math.ceil(d.left) + 100 * (int) (d.helped * 9f);
        }
        Ammo ammo = world().get(game.heroes[seat], Ammo.class);
        return 10_000 + world().get(game.heroes[seat], Health.class).current + 100 * ammo.loaded
                + 10_000 * ammo.reserve + (ammo.reload ? 1 << 30 : 0);
    }

    private String hud(int seat) {
        String name = CoopGame.NAMES[seat];
        if (!game.isIn(seat)) {
            return game.isWaiting(seat) ? name + ": in with the next wave" : name;
        }
        int hero = game.heroes[seat];
        Downed d = world().get(hero, Downed.class);
        if (d.down) {
            return d.helped > 0f ? name + " is helped up: " + (int) (d.helped * 100f) + "%"
                    : d.left > 0f ? name + " is down: " + (int) Math.ceil(d.left) + " s" : name + " is out";
        }
        Health h = world().get(hero, Health.class);
        Ammo ammo = world().get(hero, Ammo.class);
        return name + "  Health " + h.current + "/" + h.max + "  "
                + (ammo.reload ? "reloading" : ammo.loaded + " / " + ammo.reserve);
    }

    private int captionKey() {
        CoopWaves w = game.waves;
        int state = game.state().ordinal() + (context().time().paused() ? 4 : 0) + (w.on() ? 8 : 0);
        return state + 16 * w.wave() + 256 * (w.on() ? w.left(game.enemies.size) : (int) Math.ceil(w.untilNext()));
    }

    private String caption() {
        CoopWaves w = game.waves;
        if (game.state() == CoopGame.State.WON) {
            return "The yard is yours! " + game.kills + " enemies in " + time(game.seconds);
        }
        if (game.state() == CoopGame.State.LOST) {
            return "All down in wave " + w.wave();
        }
        if (context().time().paused()) {
            return "Paused - Start or Esc: go on, Back: leave";
        }
        if (!w.on()) {
            return (w.wave() + 1 == w.count() ? "The boss in " : "Wave " + (w.wave() + 1) + " in ")
                    + (int) Math.ceil(w.untilNext());
        }
        return (w.isLast() ? "The boss" : "Wave " + w.wave() + " of " + (w.count() - 1)) + "  |  "
                + w.left(game.enemies.size) + " left";
    }

    private static String time(float seconds) {
        return String.format(Locale.ROOT, "%d:%02d", (int) seconds / 60, (int) seconds % 60);
    }

    // ---- The script's end ----

    private void script() {
        if (told) {
            return;
        }
        boolean enough = times.add(context().lastFrameWorkMillis());
        if (options.measure ? !enough : game.state() == CoopGame.State.PLAYING) {
            return;
        }
        told = true;
        String what = (options.measure ? "measured-" : "played-") + options.players + (options.split ? "-split" : "");
        List<String> lines = List.of(times.window(what), times.line(what) + String.format(Locale.ROOT,
                "; %s after %s in wave %d, %d beaten, at most %d at once, %d helped up, %d render calls",
                game.state().name().toLowerCase(Locale.ROOT), time(game.seconds), game.waves.wave(), game.kills,
                game.most, game.helpedUp, context().renderer().renderCallsLastFrame()), "done");
        lines.forEach(LOG::info);
        if (options.keep != null) {
            options.keep.accept(lines);
        }
        if (options.exit) {
            Gdx.app.exit();
        }
    }
}
