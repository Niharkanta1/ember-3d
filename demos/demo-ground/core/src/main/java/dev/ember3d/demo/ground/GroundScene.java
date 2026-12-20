package dev.ember3d.demo.ground;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.FallOut;
import dev.ember3d.kit.character.FallOutSystem;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsFootprints;
import dev.ember3d.kit.physics.PhysicsGround;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.CoverArea;
import dev.ember3d.kit.procgen.CoverPlanner;
import dev.ember3d.kit.procgen.CoverTree;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.kit.procgen.PlaceSpawner;
import dev.ember3d.kit.procgen.Places;
import dev.ember3d.kit.procgen.PrefabScatterSpawner;
import dev.ember3d.kit.procgen.ScatterDebugView;
import dev.ember3d.kit.procgen.Scatterer;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StreamSettings;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.procgen.WorldStreamer;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.Ragdolls;
import dev.ember3d.physics.WaterSurfaces;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Model;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelLoader;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A world of generated ground (F3-078): areas of three themes joined by paths, made around the player while walking,
 * a few steps a frame, with crates, barrels and supplies strewn by each theme's scatter rules (F3-079), and grass and
 * trees by its cover rules (F3-080), as much as the graphics level draws (F3-083; "Level" goes through them and makes
 * the world again around the player); the debug overlay shows the checks of the area the player is in. Trees in the way open with the see-through window (F3-081):
 * "Window" goes through its looks, "Tree" puts the player behind the next tree. Ground
 * below its theme's level lies under water (F3-082), where props float and the player wades but does not go in deep:
 * "Water" goes to the nearest shore and drops props in. "Shots" sets up figures and props to fire at with "Fire", over
 * the heights between (F3-084); "Hunters" sets up enemies that see, hear and follow the player over edges
 * and round props (F3-085, F3-086); hunters that die fall as ragdolls, thrown by the shot or blast (F3-089). Crates and barrels break into pieces that fade, from shots, or barrels from a fall;
 * "Break" breaks the ten nearest at once and the caption shows what that and the physics cost, and areas visited keep
 * their broken props broken (F3-087). Barrels explode when they break, throwing what is near and setting each other
 * off, with a flash and a shake of the camera (F3-088).
 * The caption shows where the player is,
 * what making the ground costs and the mean frame since the last of these; "Measure" runs through 20 areas three times
 * at 8 m/s and reports every step's time.
 */
final class GroundScene extends Scene {

    private static final Log LOG = Log.get("demo");
    /** The grass kinds of the themes, the shortest first: a graphics level plants the first few. */
    private static final List<String> GRASS_KINDS = List.of("short", "tall", "flowers");
    /** Where grass starts to shrink into the ground, as a share of where it is gone. */
    private static final float GRASS_FADE_START = 0.7f;
    /** Ground slots made before the start, so that walking makes no GL meshes. */
    private static final int PREPARED = 16;
    /** The demo's one loot table: a supply box. */
    private static final LootRoller LOOT = (table, seed) -> "prefab.supply";

    /** The looks "Window" goes through: the first is at the start. */
    private enum Window {
        DITHERED(SeeThroughWindow.Style.DITHERED, SeeThroughWindow.SOFT_MASK),
        LEAFY_CUT(SeeThroughWindow.Style.CUT, SeeThroughWindow.LEAFY_MASK),
        SMOOTH(SeeThroughWindow.Style.SMOOTH, SeeThroughWindow.SOFT_MASK),
        OFF(null, null);

        private final SeeThroughWindow.Style style;
        private final String mask;

        Window(SeeThroughWindow.Style style, String mask) {
            this.style = style;
            this.mask = mask;
        }
    }

    /** How far behind a broadleaf tree's trunk the player stands, for the camera's pitch and distance. */
    private static final float BEHIND_TREE = 4.5f;
    /** Seconds after a change that do not count in the mean frame: shaders compile and the camera settles. */
    private static final float SETTLE = 1f;

    /** Below all ground: whoever walks off what is made so far comes back (F3-084). */
    private static final float LOWEST = -40f;

    private long seed = 7L;
    private Window window = Window.DITHERED;
    private int nextTree;
    private float meanClock;
    private int meanFrames;
    private Physics physics;
    private PhysicsFootprints footprints;
    private final WaterShow waterShow = new WaterShow();
    private ShotShow shotShow;
    private StepTimer stepTimer;
    private SwarmShow swarmShow;
    private Ragdolls ragdolls;
    private HunterRagdolls hunterRagdolls;
    /** The most milliseconds writing ragdolls to bones took in a frame, since the last "Hunters". */
    private float worstBones;
    private final ScatterDebugView scatterView = new ScatterDebugView();
    private Themes themes;
    /** Hand-made places set into the ground: the arena, the lifts, the hollow and the ruins (F3-090). */
    private Places places;
    private SectorGenerator generator;
    private GroundRule rule;
    private Ground ground;
    private GroundBuilder builder;
    private WorldStreamer streamer;
    /** What changed in visited areas, such as broken props (F3-087); in memory, for the seed it was made for. */
    private WorldState worldState;
    private long stateSeed;
    private FollowCamera follow;
    private int player = World.NONE;
    private int runner = World.NONE;
    private GroundRun run;
    private Label caption;
    private String measured = "";
    private float startX;
    private float startZ;
    private float captionClock;
    private int frameSteps;
    private float worstStep;
    private String worstName = "";

    @Override
    protected void enter(EngineContext context) {
        physics = new Physics(world(), context.assets(), context.events());
        stepTimer = new StepTimer(world());
        footprints = new PhysicsFootprints(context.prefabs());
        PhysicsCharacters characters = new PhysicsCharacters(physics);
        ground = new Ground();
        swarmShow = new SwarmShow(world(), context, physics, ground);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
        shotShow = new ShotShow(world(), context, physics, LOOT);
        world().addSystem(stepTimer.start());
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(stepTimer.stop());
        world().addSystem(shotShow.explosions());
        // hunters fall as ragdolls when they die (F3-089), posed by the animation until then
        ragdolls = new Ragdolls(physics, context.assets(), context.events());
        world().addSystem(ragdolls);
        hunterRagdolls = new HunterRagdolls(world(), context.events());
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new FallOutSystem(world(), null, characters, null));
        world().addSystem(new WaterSurfaces(world(), context.assets(), "material.water"));
        int camera = world().create();
        follow = world().add(camera, new FollowCamera());
        world().add(camera, new CameraShake());   // explosions shake it by their distance (F3-088)
        follow.distance = 9f;
        follow.pitch = 28f;
        follow.probeMask = PieceSettings.withoutDebris(~(1 << SwarmShow.LAYER));
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input(), new PhysicsCameraProbe(physics)));
        addLight(context);
        show(Window.DITHERED);

        themes = Themes.load(context.assets(), "theme.");
        places = GroundWorldData.places(id -> context.assets().get(id, JsonValue.class));
        generator = GroundWorldData.generator(id -> context.assets().get(id, JsonValue.class), places);
        makeWorld();
        toCamp();
        context.renderer().materials().warmUp(world());
        addCaption();
    }

    @Override
    protected void exit() {
        context().renderer().seeThrough().setEnabled(false);
        if (builder != null) {
            streamer.unloadAll();
            builder.dispose();
        }
    }

    /** The world of {@link #seed}: a new rule, builder and streamer; nothing is made until the player is placed. */
    private void makeWorld() {
        if (builder != null) {
            streamer.unloadAll();
            builder.dispose();
        }
        rule = new GroundRule(seed, themes, places);
        // three ragdolls at once on phones, six at the highest level (F3-089)
        ragdolls.maxRagdolls = context().renderer().graphicsLevel() == GraphicsLevel.HIGH ? 6 : 3;
        builder = new GroundBuilder(context().assets(), rule, ground, new PhysicsGround(physics), "material.ground");
        builder.prepare(PREPARED);
        builder.setStepListener(this::stepped);
        // checked by GroundPlacesTest over many seeds, not while playing
        builder.setPlaces(PlaceSpawner.of(new LevelLoader(context().assets(), context().prefabs())), null);
        PrefabScatterSpawner spawner = new PrefabScatterSpawner(context().prefabs(), footprints, LOOT);
        builder.setScattering(new Scatterer(footprints), spawner);
        CoverPlanner cover = new CoverPlanner(footprints);
        GraphicsSettings graphics = context().renderer().graphics();
        cover.setGrassDensity(graphics.grassDensity);
        cover.setGrassKinds(Set.copyOf(GRASS_KINDS.subList(0, Math.min(graphics.grassKinds, GRASS_KINDS.size()))));
        context().renderer().materials().get("material.grass")
                .set("fadeStart", graphics.grassFadeEnd * GRASS_FADE_START)
                .set("fadeEnd", graphics.grassFadeEnd);
        builder.setCover(cover, spawner);
        if (worldState == null || stateSeed != seed) {   // made before the streamer, which tells it of areas
            if (worldState != null) {
                worldState.dispose();
            }
            worldState = new WorldState(world(), context().events(), new WorldFlags(context().events()));
            stateSeed = seed;
        }
        streamer = new WorldStreamer(world(), context().events(), generator, seed, builder,
                streaming(graphics.areasDrawn));
        SectorLayout layout = generator.generate(seed, 0, 0);
        AreaPlan camp = rule.plan(layout, layout.safeRoom());
        startX = camp.hubXMm() / 1000f;
        startZ = camp.hubZMm() / 1000f;
    }

    /**
     * Streaming that keeps about {@code areas} areas around the player, at about a millisecond a frame. Within 64 m
     * there are 12; the number grows with the square of the distance, measured from the middle of the player's area.
     */
    private static StreamSettings streaming(int areas) {
        float half = GroundRule.CELL_SIZE / 2f;
        float load = Math.max(half, (64f + half) * (float) Math.sqrt(areas / 12f) - half);
        return new StreamSettings(GroundRule.CELL_SIZE, load, load * 1.5f, 2, 1f);
    }

    /** The next graphics level; the world is made again where the player stands, so grass and areas follow too. */
    private void nextLevel() {
        if (run != null) {
            return;
        }
        GraphicsLevel[] levels = GraphicsLevel.values();
        context().renderer().setGraphicsLevel(
                levels[(context().renderer().graphicsLevel().ordinal() + 1) % levels.length]);
        Transform t = world().get(player, Transform.class);
        float x = t.position.x;
        float z = t.position.z;
        makeWorld();
        streamer.prime(x, z);
        restartMean();
    }

    /** Back to the camp in the middle of sector (0, 0), with the player on its feet. */
    private void toCamp() {
        streamer.prime(startX, startZ);
        if (player != World.NONE) {
            world().destroy(player);
        }
        player = world().create();
        world().setName(player, "player");
        world().add(player, new Transform()).teleport(startX, ground.heightAt(startX, startZ) + 0.05f, startZ);
        world().add(player, new Model("model.walker"));
        world().add(player, new CapsuleBody()).mask = PieceSettings.withoutDebris(~0);   // runs through debris
        world().add(player, new CharacterController()).speed = 6f;
        world().add(player, new CharacterControls());
        world().add(player, new FallOut()).killHeight = LOWEST;
        shotShow.arm(player);
        follow.target = world().ref(player);
        worstStep = 0f;   // the steps of the prime above were all in one frame, behind the start
        worstName = "";
    }

    private void show(Window next) {
        window = next;
        SeeThroughWindow s = context().renderer().seeThrough().setEnabled(next.style != null);
        if (next.style != null) {
            s.setStyle(next.style).setMask(next.mask);
        }
        restartMean();
    }

    private void nextWindow() {
        show(Window.values()[(window.ordinal() + 1) % Window.values().length]);
    }

    private void restartMean() {
        meanClock = -SETTLE;
        meanFrames = 0;
    }

    /** Puts the player behind the next broadleaf tree of the area, as the camera sees it (F3-081). */
    private void behindTree() {
        if (run != null) {
            return;
        }
        Transform t = world().get(player, Transform.class);
        AreaGround area = ground.areaAt(t.position.x, t.position.z);
        CoverArea cover = area == null ? null : builder.coverOf(area);
        int count = cover == null ? 0 : cover.trees().size();
        for (int i = 0; i < count; i++) {
            CoverTree tree = cover.trees().get(nextTree++ % count);
            float z = tree.z() + BEHIND_TREE;
            float h = ground.heightAt(tree.x(), z);
            if (tree.model().equals("model.tree-broadleaf") && Math.abs(h - tree.y()) < 0.5f) {   // false for NaN
                follow.yaw = 0f;
                t.teleport(tree.x(), h + 0.05f, z);
                restartMean();
                return;
            }
        }
    }

    /** Puts the player on the shore of the nearest deep water, drops props into it and looks at them. */
    private void toWater() {
        if (run != null) {
            return;
        }
        Transform t = world().get(player, Transform.class);
        if (waterShow.find(ground, t.position.x, t.position.z)) {
            t.teleport(waterShow.shore.x, waterShow.shore.y + 0.05f, waterShow.shore.z);
            follow.yaw = waterShow.yaw();
            waterShow.drop(world(), context().prefabs());
            restartMean();
        }
    }

    /** Sets up figures and props to shoot at before the player and looks their way (F3-084). */
    private void toShots() {
        if (run == null) {
            shotShow.setUp(ground, player);
            follow.yaw = world().get(player, CharacterController.class).yaw;
            restartMean();
        }
    }

    /** Breaks the ten props nearest to the player in one frame (F3-087), and times the physics from then on. */
    private void breakNearby() {
        if (run == null) {
            shotShow.breakNearby(player, 10);
            stepTimer.restart();
        }
    }

    /** Sets enemies up around the player. */
    private void toHunters() {
        if (run != null) {
            return;
        }
        swarmShow.setUp(player);
        worstBones = 0f;
        restartMean();
    }

    private void addLight(EngineContext context) {
        context.renderer().environment().show(null);
        context.renderer().lighting().ambientIntensity = 0.35f;
        int sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(30f, 60f, 20f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 1.5f;
    }

    private void addCaption() {
        caption = new Label("", ui().skin());
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        Table buttons = new Table();   // a row of its own: beside the caption they leave a phone's screen
        addButton(buttons, "Camp", this::again);
        addButton(buttons, "New world", this::newWorld);
        addButton(buttons, "Window", this::nextWindow);
        addButton(buttons, "Tree", this::behindTree);
        addButton(buttons, "Water", this::toWater);
        addButton(buttons, "Shots", this::toShots);
        addButton(buttons, "Hunters", this::toHunters);
        addButton(buttons, "Break", this::breakNearby);
        addButton(buttons, "Level", this::nextLevel);
        addButton(buttons, "Measure", this::startRun);
        ui().root().bottom().add(panel).padBottom(ui().dp(6f)).row();
        ui().root().add(buttons).padBottom(ui().dp(12f));
    }

    private void addButton(Table row, String text, Runnable action) {
        row.add(button(text, action)).pad(0f, ui().dp(6f), 0f, ui().dp(6f));
    }

    private TextButton button(String text, Runnable action) {
        TextButton button = new TextButton(text, ui().skin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    private void again() {
        if (run == null) {
            toCamp();
        }
    }

    private void newWorld() {
        if (run == null) {
            shotShow.clear();
            swarmShow.clear();
            seed++;
            makeWorld();
            toCamp();
            context().renderer().materials().warmUp(world());
        }
    }

    /** Starts the measured run: the player waits, a point runs ahead and the camera follows it. */
    private void startRun() {
        if (run != null) {
            return;
        }
        measured = "";
        run = new GroundRun(startX, startZ);
        world().destroy(player);
        player = World.NONE;
        runner = world().create();
        world().add(runner, new Transform()).teleport(startX, 0f, startZ);
        follow.target = world().ref(runner);
        follow.yaw = 90f;
        streamer.unloadAll();
        streamer.prime(startX, startZ);
        streamer.resetStats();
    }

    private void stepped(String name, long nanos) {
        frameSteps++;
        float ms = nanos / 1e6f;
        if (ms > worstStep) {
            worstStep = ms;
            worstName = name;
        }
        if (run != null) {
            run.stepped(name, nanos);
        }
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("reset")) {
            again();
        }
        if (context().input().justPressed("seed")) {
            newWorld();
        }
        if (context().input().justPressed("measure")) {
            startRun();
        }
        if (context().input().justPressed("window")) {
            nextWindow();
        }
        if (context().input().justPressed("tree")) {
            behindTree();
        }
        if (context().input().justPressed("water")) {
            toWater();
        }
        if (context().input().justPressed("level")) {
            nextLevel();
        }
        if (context().input().justPressed("shots")) {
            toShots();
        }
        if (context().input().justPressed("hunters")) {
            toHunters();
        }
        if (run == null) {
            shotShow.update(player);
        }
        meanClock += delta;
        if (meanClock > 0f) {
            meanFrames++;
        }
        float x;
        float z;
        if (run != null) {
            x = run.x();
            z = run.startZ;
            float h = ground.heightAt(x, z);
            world().get(runner, Transform.class).teleport(x, Float.isNaN(h) ? 0f : h, z);
        } else {
            Transform t = world().get(player, Transform.class);
            x = t.position.x;
            z = t.position.z;
        }
        Transform seen = world().get(run != null ? runner : player, Transform.class);
        context().renderer().seeThrough().setFocus(seen.position.x, seen.position.y + 1f, seen.position.z);
        frameSteps = 0;
        streamer.update(x, z);
        if (run == null) {
            swarmShow.update(player);
        }
        if (run != null && run.frame(delta, delta * 1000f)) {
            measured = run.report();
            if (run.finished()) {
                LOG.info("Measured:\n" + measured);
                endRun();
            } else {
                streamer.unloadAll();
                streamer.prime(startX, startZ);
            }
        }
        if (context().debug().isVisible()) {
            AreaGround area = ground.areaAt(x, z);
            if (area != null) {
                scatterView.draw(context().debug(), area, builder.scatteredOf(area));
            }
        }
        captionClock -= delta;
        if (captionClock <= 0f) {
            captionClock = 0.25f;
            caption.setText(status(x, z) + (measured.isEmpty() ? "" : "\n" + measured.trim()));
        }
    }

    private void endRun() {
        run = null;
        world().destroy(runner);
        runner = World.NONE;
        follow.yaw = 0f;
        toCamp();
    }

    private String status(float x, float z) {
        AreaGround area = ground.areaAt(x, z);
        String where = area == null ? "no ground"
                : area.plan().name() + ", " + area.plan().theme().id() + String.format(Locale.ROOT, ", %.2f m",
                        ground.heightAt(x, z));
        WorldStreamer.Stats s = streamer.stats();
        String running = run == null ? ""
                : String.format(Locale.ROOT, "\nmeasuring: round %d of %d, %.0f m", run.round() + 1,
                        GroundRun.ROUNDS, run.x() - startX);
        return String.format(Locale.ROOT,
                "seed %d   |   %s   |   window %s, mean frame %.2f ms%n"
                        + "level %s, areas %d, waiting %d, ground models %d   |   "
                        + "worst step %.2f ms (%s)%s%s%s",
                seed, where, window, meanFrames == 0 ? 0f : meanClock * 1000f / meanFrames,
                context().renderer().graphicsLevel(), ground.areaCount(), s.waitingRooms(), builder.slotCount(),
                worstStep, worstName, shotShow.setUpCount() == 0 ? "" : String.format(Locale.ROOT,
                        "   |   figures %d of %d", shotShow.standing(), shotShow.setUpCount()),
                swarmShow.count() == 0 ? "" : "\n" + swarmShow.status() + ragdollStatus(),
                shotShow.breakStatus().isEmpty() ? running : String.format(Locale.ROOT,
                        "%n%s   |   physics step worst %.2f ms, bodies %d, awake %d%s", shotShow.breakStatus(),
                        stepTimer.worst(), physics.bodyCount(), physics.awakeCount(), running));
    }

    /** Hunters fallen as ragdolls, those moving now, and the most a frame's bones cost, for the caption. */
    private String ragdollStatus() {
        worstBones = Math.max(worstBones, ragdolls.takeWriteMillis());
        return hunterRagdolls.fallen() == 0 ? "" : String.format(Locale.ROOT,
                ", %d fell, ragdolls %d of %d, bones worst %.2f ms", hunterRagdolls.fallen(), ragdolls.activeCount(),
                ragdolls.maxRagdolls, worstBones);
    }
}
