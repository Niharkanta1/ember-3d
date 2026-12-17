package dev.ember3d.demo.platformer.scene;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer.component.Crystal;
import dev.ember3d.demo.platformer.component.EnvironmentZone;
import dev.ember3d.demo.platformer.hero.HeroEffects;
import dev.ember3d.demo.platformer.rules.LevelRun;
import dev.ember3d.demo.platformer.rules.LevelRunListener;
import dev.ember3d.demo.platformer.ui.GameSettings;
import dev.ember3d.demo.platformer.ui.LevelHud;
import dev.ember3d.demo.platformer.ui.MenuPanel;
import dev.ember3d.demo.platformer.ui.SettingsMenu;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.GroundShadowSystem;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.ui.MenuList;

/**
 * Plays a level's map: the hero, the rules of {@link LevelRun}, what they look and sound like, and the pause and end
 * screens. A demo adds its camera.
 */
public abstract class LevelScene extends Scene implements LevelRunListener {

    private static final String PAUSE_ACTION = "pause";
    private static final String CALL_ACTION = "call";
    private static final String DROP_ACTION = "drop";
    private static final String CHECKPOINT_LIT_MODEL = "model.checkpoint-lit";

    private final PlatformerGame game;
    private final String map;
    private Physics physics;
    private LevelRun run;
    private HeroEffects effects;
    private LevelHud hud;
    private MenuPanel panel;
    /** The panel closed in this frame, so the key that closed it must not open the pause menu again. */
    private boolean panelJustClosed;

    protected LevelScene(PlatformerGame game, String map) {
        this.game = game;
        this.map = map;
    }

    /** Adds the camera and its systems; the level is loaded. */
    protected abstract void addCamera(EngineContext context, Physics physics);

    /** A new hero is there, at the start or after a fall. */
    protected abstract void followHero(int hero);

    /** Once a frame while the game runs, for the demo's own controls. */
    protected void updateLevel(float delta) {
        // Nothing by default.
    }

    /** A menu was opened or closed over the level; the settings may have changed. */
    protected void menuChanged(boolean open) {
        // Nothing by default.
    }

    @Override
    protected final void enter(EngineContext context) {
        context.time().setPaused(false);
        context.renderer().environment().show(null);
        GameSettings.read(context.saves().settings()).apply(context.renderer());
        physics = new Physics(world(), context.assets(), context.events());
        addSystems(context);
        Level level = new LevelLoader(context.assets(), context.prefabs()).setStrict(context.config().devMode)
                .load(world(), map);
        context.renderer().environment().show(level.environment());
        physics.makeBodies();
        addCamera(context, physics);
        effects = new HeroEffects(context, world());
        hud = new LevelHud(ui(), world().family(Crystal.class).entities().size > 0);
        try {
            run = new LevelRun(world(), physics, context.events(), context.prefabs(), level, this);
        } catch (IllegalArgumentException e) {
            hud.show(e.getMessage());   // a map from the editor that is not finished yet
            return;
        }
        run.start();
        prepareShaders(context, level.environment());
    }

    /** Compiles the shaders of every environment the hero can come to, so that entering a zone does not stutter. */
    private void prepareShaders(EngineContext context, String first) {
        IntArray zones = world().family(EnvironmentZone.class).entities();
        for (int i = 0; i < zones.size; i++) {
            context.renderer().environment().show(world().get(zones.get(i), EnvironmentZone.class).environment);
            context.renderer().materials().warmUp(world());
        }
        context.renderer().environment().show(first);
        context.renderer().materials().warmUp(world());
    }

    private void addSystems(EngineContext context) {
        PhysicsCharacters characters = new PhysicsCharacters(physics);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
        world().addSystem(new GroundShadowSystem(world(), characters));
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
    }

    @Override
    protected final void update(float delta) {
        if (context().input().justPressed(PAUSE_ACTION) && panel == null && !panelJustClosed) {
            showPause();
        }
        panelJustClosed = false;
        if (run == null || panel != null) {
            return;
        }
        run.update(delta);
        boolean canCall = run.canCallLift();
        context().input().setTouchButtonVisible(CALL_ACTION, canCall);
        if (canCall && context().input().justPressed(CALL_ACTION)) {
            run.callLift();
            context().audio().play("sfx.call");
        }
        LedgeGrab ledge = run.hero() == World.NONE ? null : world().get(run.hero(), LedgeGrab.class);
        context().input().setTouchButtonVisible(DROP_ACTION, ledge != null && ledge.hanging);
        hud.update(run, delta);
        updateLevel(delta);
    }

    @Override
    protected void exit() {
        if (panel != null) {
            context().input().popContext();
        }
        context().time().setPaused(false);
    }

    // ---- screens ----

    private void open(String title, MenuList menu, String... lines) {
        context().time().setPaused(true);
        context().input().pushContext(MenuPanel.INPUT_CONTEXT);
        panel = new MenuPanel(ui(), title, menu, 0, lines);
        menuChanged(true);
    }

    private void closePanel() {
        panel.close();
        panel = null;
        panelJustClosed = true;
        context().input().popContext();
        context().time().setPaused(false);
        menuChanged(false);
    }

    private void showPause() {
        MenuList menu = new MenuList(ui());
        menu.add("Continue", this::closePanel);
        if (run != null) {
            menu.add("Back to the checkpoint", () -> {
                closePanel();
                run.giveUp();
            });
        }
        menu.add("Settings", () -> {
            panel.close();
            new SettingsMenu(context(), ui(), game.keys(), game.turnsCamera(), () -> {
                context().input().popContext();
                showPause();
            });
        });
        menu.add("Quit to title", this::quit);
        menu.onBack(this::closePanel);
        open("Paused", menu);
    }

    private void quit() {
        context().scenes().replace(new TitleScene(game));
    }

    @Override
    public final void finished() {
        context().audio().play("sfx.goal");
        boolean best = game.recordTime(context().saves(), run.seconds());
        MenuList menu = new MenuList(ui());
        menu.add("Play again", () -> context().scenes().replace(game.levelScene().apply(map)));
        menu.add("Title", this::quit);
        menu.onBack(this::quit);
        String coins = "Coins: " + run.coins() + " of " + run.coinCount() + (run.hiddenCoinCount() == 0 ? ""
                : ", hidden ones: " + run.hiddenCoins() + " of " + run.hiddenCoinCount());
        open("Finished!", menu, "Time: " + TimeText.of(run.seconds()) + (best ? "  (your best)" : ""), coins,
                "Falls: " + run.falls());
    }

    // ---- what the rules tell ----

    @Override
    public final void heroSpawned(int hero) {
        effects.setHero(hero);
        effects.puff(world().get(hero, Transform.class).position);
        followHero(hero);
    }

    @Override
    public final void heroHurt(Vector3 place) {
        effects.puff(place);
        effects.setHero(World.NONE);
        context().audio().play("sfx.hurt");
        context().input().vibrate(60);
    }

    @Override
    public final void coinTaken(Vector3 place) {
        context().audio().playVaried("sfx.coin", 0.05f);
        context().particles().burst("effect.coin", place.x, place.y, place.z, 0f, 1f, 0f);
    }

    @Override
    public final void crystalTaken(Vector3 place, int left) {
        context().audio().play("sfx.crystal");
        context().particles().burst("effect.crystal", place.x, place.y, place.z, 0f, 1f, 0f);
        hud.show(left == 0 ? "The gate on the tower is open" : left == 1 ? "One crystal left" : left + " crystals left");
    }

    @Override
    public final void checkpointReached(int checkpoint) {
        context().audio().play("sfx.checkpoint");
        hud.show("Checkpoint");
        Model model = world().get(checkpoint, Model.class);
        if (model != null) {
            model.asset = CHECKPOINT_LIT_MODEL;
        }
    }

    @Override
    public final void springUsed(Vector3 place) {
        context().audio().play("sfx.spring");
    }

    @Override
    public final void environmentEntered(String environment, float blendSeconds) {
        context().renderer().environment().show(environment, blendSeconds);
    }

    protected final LevelRun run() {
        return run;
    }
}
