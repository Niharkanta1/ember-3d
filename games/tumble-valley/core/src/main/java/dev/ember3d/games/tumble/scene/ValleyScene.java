package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.camera.GroundFollowCamera;
import dev.ember3d.games.tumble.camera.ValleyCamera;
import dev.ember3d.games.tumble.player.LandingMarkerSystem;
import dev.ember3d.games.tumble.player.PlayerAim;
import dev.ember3d.games.tumble.player.PlayerAimSystem;
import dev.ember3d.games.tumble.player.ValleyPlayer;
import dev.ember3d.games.tumble.ui.ValleyHud;
import dev.ember3d.games.tumble.weapon.ValleyCombat;
import dev.ember3d.games.tumble.world.ValleyData;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.input.TwinStick;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.FallOutSystem;
import dev.ember3d.kit.character.GroundShadowSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.physics.HeightAim;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.kit.procgen.WorldMap;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.WaterSurfaces;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Model;
import dev.ember3d.render.SeeThroughWindow;
import java.util.Locale;

/**
 * Playing the valley (F3-091): a loading screen while the areas near the start are made, then the salvager in the
 * safe place, walking and jumping through generated areas of three themes and the hand-made places to the boss's
 * arena (empty until F3-092), with the minimap. Pause (Esc, Back, the II button) opens the pause menu, Map (M, Tab)
 * the full map; both stop the game's time. A valley that cannot be made goes back to the title with the reason in a
 * release build and throws in a dev run. A fall costs health (F3-084); at no health the player starts again at the
 * safe place until F3-093 brings the end of a game. With {@code walk} (the dev launcher's {@code --walk}) the player is
 * walked to the arena and the frames are logged.
 */
public final class ValleyScene extends Scene {

    private static final Log LOG = Log.get("valley");
    /** Until F3-093's items: every loot table gives a supply box. */
    private static final LootRoller LOOT = (table, seed) -> "prefab.supply";
    /** Where grass starts to shrink into the ground, as a share of where it is gone (F3-080). */
    private static final float GRASS_FADE_START = 0.7f;
    /** Seconds between updates of the dev line. */
    private static final float DEBUG_EVERY = 0.5f;

    private final long seed;
    private final boolean walk;
    private final boolean exitAfterWalk;
    private WalkPilot pilot;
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
    private Label loading;
    /** Frames until the valley is made: one to draw the loading screen first. */
    private int loadIn = 1;
    private int player = World.NONE;
    private int cross;
    private AreaPlan shownArea;
    private float debugClock;
    private int frames;
    private float frameTime;

    /**
     * @param walk walk the player to the arena and log the frames (dev)
     * @param exitAfterWalk quit when that walk ends
     */
    public ValleyScene(long seed, boolean walk, boolean exitAfterWalk) {
        this.seed = seed;
        this.walk = walk;
        this.exitAfterWalk = exitAfterWalk;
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
        physics = new Physics(world(), context.assets(), context.events());
        PhysicsCharacters characters = new PhysicsCharacters(physics);
        camera = new ValleyCamera(world(), Gdx.app.getType() == Application.ApplicationType.Android);
        groundCamera = new GroundFollowCamera(world(), camera.rig(), context.time());
        combat = new ValleyCombat(world(), context.events(), context.time(), context.assets(), context.prefabs(),
                physics, context.particles(), context.audio(), LOOT);
        aiming = new PlayerAimSystem(world(), context.input(), new HeightAim(world(), physics), combat.weapons(),
                aim);
        aiming.viewYaw = camera.rig().yaw;
        world().addSystem(aiming);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        GraphicsSettings graphics = context.renderer().graphics();
        context.renderer().materials().get("material.grass")
                .set("fadeStart", graphics.grassFadeEnd * GRASS_FADE_START)
                .set("fadeEnd", graphics.grassFadeEnd);
        valley = new ValleyWorld(world(), context.events(), context.assets(), context.prefabs(), physics,
                ValleyData.read(context.assets()), context.flags(), seed, ValleyWorld.Detail.of(graphics));
        foes = new ValleyFoes(context, world(), physics, combat, valley);   // its brains steer in this step
        world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
        world().addSystem(new GroundShadowSystem(world(), characters));
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(combat.explosions());
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new FallOutSystem(world(), combat.health(), characters, null));
        world().addSystem(new WaterSurfaces(world(), context.assets(), "material.water"));
        world().addSystem(new LandingMarkerSystem(world(), physics, marker("model.landing-ring"),
                PieceSettings.withoutDebris(~0)));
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
        if (walk) {
            pilot = new WalkPilot(world(), valley, player);   // after the controls, so its move is used
            world().addSystem(pilot);
            foes.enemies().fights().setEnabled(false);   // its route's gates stay open; the boss still fights
        }
        map = new WorldMap(context.events(), valley.streamer(), valley.state(), context.flags());
        hud = new ValleyHud(ui(), map, context.config().devMode, () -> context.time().setPaused(false));
        pause = new PauseOverlay(context, ui(), () -> context.scenes().replace(new TitleScene()));
        context.renderer().materials().warmUp(world());
        // compared between desktop and the phone (F3-091 criterion 2)
        LOG.info("Valley of seed " + seed + ": " + valley.layout().roomCount() + " areas, hash "
                + Long.toHexString(valley.hash()));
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
        if (context().input().justPressed("pause") && !hud.mapOpen()) {
            if (pause.isOpen()) {
                pause.close();
            } else {
                pause.open();
            }
        }
        if (context().input().justPressed("map") && !pause.isOpen()) {
            context().time().setPaused(hud.toggleMap());
        }
        Transform t = world().get(player, Transform.class);
        valley.update(t.position.x, t.position.z);
        foes.update(t.position.x, t.position.z, delta, hud);
        context().renderer().seeThrough().setFocus(t.position.x, t.position.y + 1f, t.position.z);
        camera.aim(aim.aiming || aim.firing, aim.wayX, aim.wayZ);
        showCross();
        hud.player(t.position.x, t.position.z, t.rotation.getYaw());
        Health h = world().get(player, Health.class);
        if (h.dead) {
            again(h);
        }
        hud.health(h.current / (float) h.max);
        if (valley.currentArea() != shownArea && valley.currentArea() != null) {
            shownArea = valley.currentArea();
            hud.area(shownArea.theme().id().substring(0, 1).toUpperCase(Locale.ROOT)
                    + shownArea.theme().id().substring(1));
        }
        watchFrames(delta);
        if (pilot != null && pilot.frame(delta) && exitAfterWalk) {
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
        foes.playerDied();
        valley.start(at);
        world().get(player, Transform.class).teleport(at.x, at.y + 0.05f, at.z);
        h.current = h.max;
        h.dead = false;
        groundCamera.restart();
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

    @Override
    protected void exit() {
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
