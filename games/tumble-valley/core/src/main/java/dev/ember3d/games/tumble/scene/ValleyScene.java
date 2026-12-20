package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.Subscription;
import dev.ember3d.games.tumble.boss.ArenaGate;
import dev.ember3d.games.tumble.boss.ForemanDefeated;
import dev.ember3d.games.tumble.camera.GroundFollowCamera;
import dev.ember3d.games.tumble.camera.ValleyCamera;
import dev.ember3d.games.tumble.item.TumbleItems;
import dev.ember3d.games.tumble.player.LandingMarkerSystem;
import dev.ember3d.games.tumble.player.PlayerAim;
import dev.ember3d.games.tumble.player.PlayerAimSystem;
import dev.ember3d.games.tumble.player.PlayerStats;
import dev.ember3d.games.tumble.player.Upgrades;
import dev.ember3d.games.tumble.player.ValleyPlayer;
import dev.ember3d.games.tumble.save.ValleySave;
import dev.ember3d.games.tumble.save.ValleyState;
import dev.ember3d.games.tumble.ui.MenuPanel;
import dev.ember3d.games.tumble.ui.SettingsMenu;
import dev.ember3d.games.tumble.ui.TumbleSettings;
import dev.ember3d.games.tumble.ui.UpgradeStation;
import dev.ember3d.games.tumble.ui.ValleyHud;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.games.tumble.weapon.ValleyCombat;
import dev.ember3d.games.tumble.world.ValleyData;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.input.TwinStick;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.FallOutSystem;
import dev.ember3d.kit.character.GroundShadowSystem;
import dev.ember3d.kit.combat.ProjectileImpact;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.physics.HeightAim;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.RoomEntered;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.WorldMap;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsConfig;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.WaterSurfaces;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Model;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Playing the valley (F3-091, F3-093): a loading screen while the areas near the start are made, then the salvager in
 * the safe place, walking and jumping through generated areas of three themes and the hand-made places to the
 * Foreman's locked arena, with the minimap, four weapons, items, the upgrade station and saving. Pause (Esc, Back, the
 * II button) opens the pause menu with the settings, Map (M, Tab) the full map; both stop the game's time. A new game
 * or a continued one starts at the safe place; the game is saved there, on clearing an area, on quitting and when the
 * app is suspended. At no health the game-over panel takes the salvager back to the safe place; beating the Foreman
 * shows the victory. A valley that cannot be made goes back to the title with the reason in a release build and throws
 * in a dev run. A {@link DevRun} (the dev launcher's {@code --walk} or {@code --run}) drives the player instead,
 * with the arena open and no area fights of its own, and logs its frames against F3-094's budgets.
 */
public final class ValleyScene extends Scene {

    private static final Log LOG = Log.get("valley");
    /** Seconds from the Foreman's fall to the victory panel. */
    private static final float VICTORY_SECONDS = 2.5f;
    /** Where grass starts to shrink into the ground, as a share of where it is gone (F3-080). */
    private static final float GRASS_FADE_START = 0.7f;
    /** Seconds between updates of the dev line. */
    private static final float DEBUG_EVERY = 0.5f;
    /** The actions that take a weapon by its number, in {@link TumbleWeapons#ORDER}. */
    private static final String[] WEAPON_KEYS = {"weapon1", "weapon2", "weapon3", "weapon4"};
    /** The models and material of the pieces props and the Foreman break into (prefabs chip, plank and stave). */
    private static final String[] PIECE_MODELS = {"model.box", "model.barrel"};
    private static final String PIECE_MATERIAL = "material.debris";

    private final long seed;
    /** The continued game, or null for a new one. */
    private final ValleyState saved;
    /** A scripted dev run (the walk, F3-094's budget runs), or null when played. */
    private final DevRun run;
    private BudgetMeter meter;
    private BudgetRuns runs;
    private final PlayerAim aim = new PlayerAim();
    private final Vector3 at = new Vector3();
    private final StringBuilder debugText = new StringBuilder(160);
    private Physics physics;
    private ValleyCombat combat;
    private ValleyCamera camera;
    private GroundFollowCamera groundCamera;
    private PlayerAimSystem aiming;
    private ValleyWorld valley;
    private ValleyFoes foes;
    private WorldMap map;
    private ValleyHud hud;
    private PauseOverlay pause;
    private TumbleSettings settings;
    private ValleySave saves;
    private SalvagerKit kit;
    private ArenaGate gate;
    private ArenaGate.State gateSeen = ArenaGate.State.LOCKED;
    private LandingMarkerSystem marker;
    private UpgradeStation station;
    private MenuPanel endPanel;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private float playSeconds;
    private boolean victory;
    private float victoryIn = -1f;
    private int lastArea = -1;
    private boolean saveSoon;
    /** Health to give back once the saved upgrades are applied, or 0. */
    private int restoreHealth;
    private Label loading;
    /** Frames until the valley is made: one to draw the loading screen first. */
    private int loadIn = 1;
    private int player = World.NONE;
    private int cross;
    private AreaPlan shownArea;
    private float debugClock;
    private int frames;
    private float frameTime;

    /** A new game. */
    public ValleyScene(long seed) {
        this(seed, null);
    }

    /** A new game driven by a scripted dev run, or played when {@code run} is null. */
    public ValleyScene(long seed, DevRun run) {
        this.seed = seed;
        this.saved = null;
        this.run = run;
    }

    /** Continues a saved game at the safe place. */
    public ValleyScene(ValleyState saved) {
        this.seed = saved.seed();
        this.saved = saved;
        this.run = null;
    }

    @Override
    protected void enter(EngineContext context) {
        Table screen = new Table();
        screen.setFillParent(true);
        loading = new Label("Into the valley...", ui().skin(), "title");
        screen.add(loading);
        ui().stage().addActor(screen);
    }

    /** Made behind the loading screen: the systems, the valley around the start and the player. */
    private void load() {
        EngineContext context = context();
        boolean phone = Gdx.app.getType() == Application.ApplicationType.Android;
        settings = TumbleSettings.read(context.saves().settings(), context.renderer().graphicsLevel(), phone);
        if (run != null && run.level() != null) {
            settings.graphics = run.level();   // for this run only: not written
        }
        settings.apply(context.renderer());   // before the valley, whose detail follows the level
        saves = new ValleySave(context.saves(), SectorGenerator.VERSION, GroundRule.VERSION);
        if (saved != null) {
            context.flags().load(saved.flags());
        } else {
            context.flags().clear();
        }
        TumbleItems items = TumbleItems.read(context.assets());
        physics = new Physics(world(), context.assets(), context.events());
        PhysicsCharacters characters = new PhysicsCharacters(physics);
        camera = new ValleyCamera(world(), Gdx.app.getType() == Application.ApplicationType.Android);
        groundCamera = new GroundFollowCamera(world(), camera.rig(), context.time());
        combat = new ValleyCombat(world(), context.events(), context.time(), context.assets(), context.prefabs(),
                physics, context.particles(), context.audio(), items.roller());
        aiming = new PlayerAimSystem(world(), context.input(), new HeightAim(world(), physics), combat.weapons(),
                aim);
        aiming.viewYaw = camera.rig().yaw;
        aiming.mode = settings.aim;
        world().addSystem(aiming);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        GraphicsSettings graphics = context.renderer().graphics();
        context.renderer().materials().get("material.grass")
                .set("fadeStart", graphics.grassFadeEnd * GRASS_FADE_START)
                .set("fadeEnd", graphics.grassFadeEnd);
        valley = new ValleyWorld(world(), context.events(), context.assets(), context.prefabs(), physics,
                ValleyData.read(context.assets()), context.flags(), seed, ValleyWorld.Detail.of(graphics),
                items.roller());
        if (saved == null) {
            valley.state().begin(seed);
        } else if (saved.attempt() != valley.layout().attempt()) {
            throw new ProcgenException("This save's valley comes out differently in this version of the game",
                    List.of("its sector was made at attempt " + saved.attempt() + ", now at "
                            + valley.layout().attempt()));
        }
        foes = new ValleyFoes(context, world(), physics, combat, valley);   // its brains steer in this step
        kit = new SalvagerKit(world(), context.events(), context.input(), context.prefabs(), items,
                TumbleWeapons.read(context.assets()), Upgrades.parse(context.assets().get("world.upgrades",
                        JsonValue.class), "world.upgrades"), combat, valley, context.flags(),
                -new PhysicsConfig().gravity.y, seed, this::say);
        aiming.setTrigger(kit.arsenal()::fire);
        world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
        world().addSystem(new GroundShadowSystem(world(), characters));
        if (run != null) {
            meter = new BudgetMeter(world());
            world().addSystem(meter.beforePhysics());
        }
        world().addSystem(new PhysicsSystem(world(), physics));
        if (meter != null) {
            world().addSystem(meter.afterPhysics());
        }
        world().addSystem(combat.explosions());
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new FallOutSystem(world(), combat.health(), characters, null));
        world().addSystem(new WaterSurfaces(world(), context.assets(), "material.water"));
        marker = new LandingMarkerSystem(world(), physics, marker("model.landing-ring"),
                PieceSettings.withoutDebris(~0));
        marker.enabled = settings.landingMarker;
        world().addSystem(marker);
        cross = marker("model.aim-cross");
        world().addSystem(groundCamera);
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
        addLight();
        SeeThroughWindow window = context.renderer().seeThrough().setEnabled(true);
        window.setStyle(SeeThroughWindow.Style.DITHERED).setMask(SeeThroughWindow.SOFT_MASK);

        valley.start(at);
        valley.prime(at.x, at.z);
        valley.start(at);   // on the ground, now that it is made
        player = ValleyPlayer.spawn(world(), context.prefabs(), at.x, at.y, at.z);
        camera.follow(world(), player);
        foes.setPlayer(player, at.x, at.z);
        kit.setPlayer(player);
        if (saved != null) {
            kit.load(saved.arsenal(), saved.inventory(), saved.stats());
            restoreHealth = saved.health();
            playSeconds = saved.playSeconds();
            victory = saved.victory();
            lastArea = saved.lastArea();
        }
        gate = new ArenaGate(world(), valley, context.flags(), TumbleItems.GATE_KEY,
                foes.enemies().data().barrierHeight);
        if (run != null) {
            // after the controls, so a pilot's move is used; the area fights are the run's, the arena stays open
            foes.enemies().fights().setEnabled(false);
            gate.unlock();
            runs = new BudgetRuns(run, meter, BudgetRuns.pilot(run, world(), valley, foes, kit, player,
                    context.renderer().camera()), valley, physics, foes, context.renderer(), this::state, saves);
        }
        listen(context);
        map = new WorldMap(context.events(), valley.streamer(), valley.state(), context.flags());
        hud = new ValleyHud(ui(), map, context.config().devMode, () -> context.time().setPaused(false));
        pause = new PauseOverlay(context, ui(), this::quitToTitle, this::openSettings);
        station = new UpgradeStation(ui(), context.time(), context.input(), kit.shop(), () -> saveSoon = true);
        kit.setStation(station);
        context.saves().setSuspendSave(this::save);
        warmUpShaders(context);
        // compared between desktop and the phone (F3-091 criterion 2)
        LOG.info("Valley of seed " + seed + ": " + valley.layout().roomCount() + " areas, hash "
                + Long.toHexString(valley.hash()));
    }

    /**
     * Compiles the shader variants of what is in the valley now, and of the pieces things break into, which dissolve
     * (F3-087): compiled at the first break instead, the dissolve variant took 66 ms in a frame of the boss run.
     */
    private void warmUpShaders(EngineContext context) {
        int[] pieces = new int[PIECE_MODELS.length];
        for (int i = 0; i < pieces.length; i++) {
            pieces[i] = marker(PIECE_MODELS[i]);
            world().get(pieces[i], Model.class).material = PIECE_MATERIAL;
        }
        context.renderer().materials().warmUp(world());
        for (int piece : pieces) {
            world().destroy(piece);
        }
    }

    private int marker(String model) {
        int entity = world().create();
        world().add(entity, new Transform());
        world().add(entity, new Model(model)).visible = false;
        return entity;
    }

    private void addLight() {
        context().renderer().environment().show(null);
        context().renderer().lighting().ambientIntensity = 0.35f;
        int sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(30f, 60f, 20f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 1.5f;
    }

    @Override
    protected void update(float delta) {
        if (loadIn > 0) {
            loadIn--;
            return;
        }
        if (valley == null) {
            if (!tryLoad()) {
                return;
            }
            loading.getParent().remove();
        }
        if (!context().time().paused()) {
            playSeconds += delta;
        }
        if (context().input().justPressed("pause") && !hud.mapOpen() && !menuOpen()) {
            if (pause.isOpen()) {
                pause.close();
            } else {
                pause.open();
            }
        }
        if (context().input().justPressed("map") && !pause.isOpen()) {
            context().time().setPaused(hud.toggleMap());
        }
        playerInput();
        Transform t = world().get(player, Transform.class);
        valley.update(t.position.x, t.position.z);
        foes.update(t.position.x, t.position.z, delta, hud);
        context().renderer().seeThrough().setFocus(t.position.x, t.position.y + 1f, t.position.z);
        camera.aim(aim.aiming || aim.firing, aim.wayX, aim.wayZ);
        showCross();
        hud.player(t.position.x, t.position.z, t.rotation.getYaw());
        Health h = world().get(player, Health.class);
        restoreHealth(h);
        if (h.dead && endPanel == null) {
            showDown(h);
        }
        hud.health(h.current / (float) h.max);
        hud.kit(kit.arsenal().held().name(), kit.arsenal().ammo(), kit.count(TumbleItems.SCRAP),
                kit.count(TumbleItems.CHIP), kit.count(TumbleItems.GATE_KEY), kit.shielded());
        lookAtGate(t);
        if (victoryIn > 0f && !context().time().paused()) {
            victoryIn -= delta;
            if (victoryIn <= 0f) {
                showVictory();
            }
        }
        if (saveSoon && !h.dead) {
            save();
        }
        if (valley.currentArea() != shownArea && valley.currentArea() != null) {
            shownArea = valley.currentArea();
            hud.area(shownArea.theme().id().substring(0, 1).toUpperCase(Locale.ROOT)
                    + shownArea.theme().id().substring(1));
        }
        watchFrames(delta);
        if (runs != null && runs.frame(delta) && run.exit()) {
            Gdx.app.exit();
        }
    }

    /** Makes the valley, or goes back to the title with the reason (a dev run throws). */
    private boolean tryLoad() {
        try {
            load();
            return true;
        } catch (ProcgenException e) {
            if (context().config().devMode) {
                throw e;
            }
            LOG.error("The valley of seed " + seed + " could not be made: " + e.getMessage());
            context().scenes().replace(new TitleScene(null, "The valley could not be made. Try a new game."));
            return false;
        }
    }

    /** At no health the player starts again at the safe place, with full health; a fight under way is given up. */
    private void again(Health h) {
        closeEndPanel();
        foes.playerDied();
        valley.start(at);
        world().get(player, Transform.class).teleport(at.x, at.y + 0.05f, at.z);
        h.current = h.max;
        h.dead = false;
        groundCamera.restart();
        saveSoon = true;
    }

    // ---- F3-093: weapons, the gate, panels and saving ----

    private void listen(EngineContext context) {
        subscriptions.add(context.events().on(RoomEntered.class, e -> {
            if (valley.isHome(e.layout())) {
                lastArea = e.room();
                if (e.room() == e.layout().safeRoom()) {
                    saveSoon = true;
                }
            }
        }));
        subscriptions.add(context.events().on(RoomCleared.class, e -> saveSoon = true));
        subscriptions.add(context.events().on(ProjectileImpact.class, e -> {
            if (kit.arsenal().held().knocksOver()) {
                foes.enemies().knockOver(e.target());
            }
        }));
        subscriptions.add(context.events().on(ForemanDefeated.class, e -> {
            victory = true;
            victoryIn = VICTORY_SECONDS;
            saveSoon = true;
        }));
    }

    /** Switching weapons: the next one, or by number. */
    private void playerInput() {
        if (menuOpen()) {
            return;
        }
        if (context().input().justPressed("switch")) {
            kit.arsenal().next();
        }
        for (int i = 0; i < TumbleWeapons.ORDER.size(); i++) {
            if (context().input().justPressed(WEAPON_KEYS[i])) {
                kit.arsenal().equip(TumbleWeapons.ORDER.get(i));
            }
        }
    }

    /** The arena's gate: tells once when it needs the key, and when the key opens it. */
    private void lookAtGate(Transform t) {
        ArenaGate.State state = gate.update(t.position.x, t.position.z, kit.inventory());
        if (state != gateSeen) {
            if (state == ArenaGate.State.NEEDS_KEY) {
                say("The gate is locked: a gate key opens it");
            } else if (state == ArenaGate.State.OPENED) {
                say("The gate key opens the Foreman's gate");
                saveSoon = true;
            }
            gateSeen = state;
        }
    }

    /** The saved health, once the saved upgrades have set the most health. */
    private void restoreHealth(Health h) {
        if (restoreHealth <= 0) {
            return;
        }
        if (!Float.isNaN(kit.stats().value(PlayerStats.HEALTH_MAX))) {
            h.current = Math.min(restoreHealth, h.max);
            restoreHealth = 0;
        }
    }

    private void say(String text) {
        if (hud != null) {
            hud.notice(text);
        }
    }

    private boolean menuOpen() {
        return endPanel != null || station.isOpen() || pause.isOpen();
    }

    /** The end of a life: back to the safe place, or to the title. */
    private void showDown(Health h) {
        endPanel = MenuPanel.open(ui(), context().time(), context().input(), "Down",
                List.of("Back at the safe place with full health.", "A fight under way is given up."), menu -> {
                    menu.add("Go on", () -> again(h));
                    menu.add("Quit to title", () -> {
                        again(h);
                        quitToTitle();
                    });
                }, null);
    }

    /** The Foreman is beaten: the game's time and the areas cleared; the game can go on. */
    private void showVictory() {
        int minutes = Math.max(1, Math.round(playSeconds / 60f));
        endPanel = MenuPanel.open(ui(), context().time(), context().input(), "The valley is clear",
                List.of("The Foreman is down.", String.format(Locale.ROOT, "%d areas cleared in %d min",
                        kit.rewards().clearedAreas(), minutes)), menu -> {
                    menu.add("Go on", this::closeEndPanel);
                    menu.add("Quit to title", this::quitToTitle);
                }, this::closeEndPanel);
    }

    private void closeEndPanel() {
        if (endPanel != null) {
            endPanel.close();
            endPanel = null;
        }
    }

    /** Saves and goes to the title. */
    private void quitToTitle() {
        save();
        context().scenes().replace(new TitleScene());
    }

    /** The settings over the pause menu; they apply at once. */
    private void openSettings(Runnable back) {
        SettingsMenu.open(new SettingsMenu.Parts(ui(), context().input(), context().audio(),
                context().saves().settings(), context().renderer().graphicsLevel(),
                Gdx.app.getType() == Application.ApplicationType.Android,
                context().config().devMode ? context().debug() : null), this::applySettings, () -> {
                    context().saveSettings();
                    back.run();
                });
    }

    private void applySettings() {
        settings = TumbleSettings.read(context().saves().settings(), context().renderer().graphicsLevel(),
                Gdx.app.getType() == Application.ApplicationType.Android);
        settings.apply(context().renderer());
        aiming.mode = settings.aim;
        marker.enabled = settings.landingMarker;
    }

    /**
     * Writes the game: the world's flags with the broken props and taken items of the areas loaded (F3-040), and what
     * the salvager carries. Returns the size in bytes, or -1. A scripted dev run saves nothing, so it leaves the
     * player's own save as it was.
     */
    int save() {
        saveSoon = false;
        if (valley == null || player == World.NONE || saves == null || run != null) {
            return -1;
        }
        long t0 = System.nanoTime();
        int bytes = saves.write(state());
        LOG.info(String.format(Locale.ROOT, "Saved the valley: %d bytes in %.2f ms", bytes,
                (System.nanoTime() - t0) / 1e6f));
        return bytes;
    }

    /** The cross where the pointer aims; sticks show the shot's way by the player's turn. */
    private void showCross() {
        Model model = world().get(cross, Model.class);
        model.visible = aim.shooter != World.NONE && aim.source == TwinStick.AimSource.MOUSE;
        if (model.visible) {
            world().get(cross, Transform.class).position.set(aim.point);
        }
    }

    /** The dev line: the mean frame, the longest streaming step, what is loaded. */
    private void watchFrames(float delta) {
        frames++;
        frameTime += delta;
        debugClock -= delta;
        if (debugClock > 0f || !context().config().devMode) {
            return;
        }
        debugClock = DEBUG_EVERY;
        debugText.setLength(0);
        debugText.append("seed ").append(seed).append("   mean frame ")
                .append(Math.round(frameTime * 100000f / Math.max(1, frames)) / 100f).append(" ms   worst step ")
                .append(Math.round(valley.worstStepMillis() * 100f) / 100f).append(" ms (")
                .append(valley.worstStepName()).append(")   areas ").append(valley.ground().areaCount())
                .append("   ground models ").append(valley.groundModels())
                .append("   enemies ").append(foes.enemies().fights().alive()).append("   ragdolls ")
                .append(foes.ragdolls().activeCount()).append('/').append(foes.ragdolls().maxRagdolls);
        hud.debug(debugText);
        frames = 0;
        frameTime = 0f;
    }

    /** The game as it is now, for a save: the broken props and taken items of the areas loaded go into the flags. */
    private ValleyState state() {
        valley.state().capture();
        SaveData flags = new SaveData();
        context().flags().save(flags);
        SaveData arsenal = new SaveData();
        SaveData inventory = new SaveData();
        SaveData stats = new SaveData();
        kit.save(arsenal, inventory, stats);
        Health h = world().get(player, Health.class);
        return new ValleyState(seed, SectorGenerator.VERSION, GroundRule.VERSION, valley.layout().attempt(), flags,
                h.dead ? 0 : h.current, arsenal, inventory, stats, lastArea, playSeconds, victory);
    }

    @Override
    protected void exit() {
        context().saves().setSuspendSave(null);
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
        closeEndPanel();
        if (station != null) {
            station.close();
        }
        if (kit != null) {
            kit.dispose();
        }
        if (pause != null) {
            pause.close();
        }
        context().time().setPaused(false);
        context().renderer().seeThrough().setEnabled(false);
        if (map != null) {
            map.dispose();
        }
        if (valley != null) {
            valley.dispose();
        }
    }

    /** The valley being played, or null while loading; for tests. */
    ValleyWorld valley() {
        return valley;
    }

    int player() {
        return player;
    }
}
