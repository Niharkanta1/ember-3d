package dev.ember3d.demo.world;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.character.TwinStickControl;
import dev.ember3d.kit.character.TwinStickControlSystem;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HitFlashSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.SpawnerSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.procgen.DoorLocked;
import dev.ember3d.kit.procgen.KeyTaken;
import dev.ember3d.kit.procgen.LevelRoomBuilder;
import dev.ember3d.kit.procgen.MapStyle;
import dev.ember3d.kit.procgen.MinimapWidget;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.RoomFightStarted;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.RoomNav;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.kit.procgen.RoomsSettings;
import dev.ember3d.kit.procgen.SectorGenerated;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StreamSettings;
import dev.ember3d.kit.procgen.WorldMap;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.procgen.WorldStreamer;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.save.SaveData;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.RoomModules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The world (F3-043): sectors generated from the seed and streamed around the player (F3-038, F3-039), rooms with
 * doors, fights and keys (F3-041), the map (F3-042), saved as the player goes (F3-040). The fighting is
 * {@code demo-arena}'s (F3-033). Esc or P pauses, M or Tab opens the full map.
 *
 * <p>Enemies exist only in fights; they steer straight at the player they see. A death puts the
 * player back in the sector's safe room with full health, and the unfinished fight is aborted. The game saves when a
 * room is cleared or a key taken, every {@link #SAVE_SECONDS}, on pause, when the app is suspended and on exit.
 * Every {@link #LOG_SECONDS} the log gets the frame time, render calls, streaming and generation times.
 */
final class WorldScene extends Scene {

    private static final Log LOG = Log.get("world");

    static final int TEAM_PLAYER = 1;
    static final int TEAM_ENEMY = 2;
    static final float NAV_CELL = 0.5f;
    /** Two of the longest rooms and 8 m, so an enemy at the far end of the player's room is on it. */
    static final float NAV_SIZE = 56f;
    static final float CORPSE_SECONDS = 1.5f;
    static final float RESPAWN_SECONDS = 2.5f;
    static final float HURT_TRAUMA = 0.45f;
    static final float SAVE_SECONDS = 60f;
    static final float LOG_SECONDS = 5f;
    static final float MESSAGE_SECONDS = 3f;
    static final float HEART_DISTANCE = 1.3f;
    /** A frame slower than this while rooms stream in counts as a hitch (the phone runs at 60 Hz). */
    static final float HITCH_MILLIS = 33.4f;
    /** A frame slower than this missed a picture; F3-176 allows 2% of the walk's. */
    static final float LATE_MILLIS = 20f;
    /** The walk's streaming numbers count from this room on; before it the code and shaders warm up. */
    static final int WARM_ROOMS = 10;
    /** Sectors generated after the walk for the warm generation time. */
    static final int WARM_SECTORS = 30;
    /** The walk's speed, m/s: 1.5 times the player's, so streaming is tested harder than in play. */
    static final float WALK_SPEED = 9f;
    /** The full map's starting size of a cell, dp: larger than the kit's default for this demo's 12 m rooms. */
    static final float FULL_MAP_CELL_DP = 28f;
    /** The key of the walk's result in the save store's global data, for reading it off a phone. */
    static final String WALK_KEY = "demo.walk";

    /** How the scene starts: a new world from a seed (null for a random one), or a saved slot. */
    record Start(Long seed, SaveData slot) {
        static Start fresh(Long seed) {
            return new Start(seed, null);
        }

        static Start resume(SaveData slot) {
            return new Start(null, slot);
        }
    }

    /** Dev option {@code --map}: the full map opens when the world starts (screenshots). */
    static boolean openMapAtStart;

    private final Start start;
    private final int walkRooms;
    private final IntArray dying = new IntArray();
    private final FloatArray dyingLeft = new FloatArray();
    private final IntArray justDied = new IntArray();
    private final IntArray hearts = new IntArray();
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final Vector3 at = new Vector3();
    private final StringBuilder extra = new StringBuilder();

    private Collision collision;
    private HealthSystem health;
    private ActorAnimation animation;
    private EnemyStates states;
    private SectorGenerator generator;
    private WorldStreamer streamer;
    private TimedRoomBuilder builder;
    private WorldState state;
    private Rooms rooms;
    private RoomNav nav;
    private WorldMap map;
    private MinimapWidget minimap;
    private Table corner;
    private Table full;
    private WorldWalk walk;
    private int player;
    private Health playerHealth;
    private TwinStickControl stick;
    private TopDownCamera rig;
    private CameraShake shake;
    private float respawnIn = -1f;
    private boolean fighting;
    private String walkResult;
    private Label caption;
    private TextButton closeMap;
    private com.badlogic.gdx.scenes.scene2d.ui.Cell<Label> captionCell;
    private String shownCaption = "";
    private String message = "";
    private float messageLeft;
    private float playSeconds;
    private float saveIn = SAVE_SECONDS;
    private int lastSaveBytes;
    private boolean saveSoon;
    private float mapIn = -1f;
    private float saveMillis;
    /** The longest the enemies' grid took in a frame of the walk after the warm-up (F3-177). */
    private float navWorst;
    // measurements
    private float logSeconds;
    private int logFrames;
    private long logCalls;
    private float logWorstFrame;
    private float genWorst;
    private float genLast;
    private int sectors;
    private float streamWorstFrame;
    private int hitches;
    // every frame of the walk after its first room, the start room not counted (F3-176)
    private int walkFrames;
    private long walkFrom;
    private int walkLate;
    private int walkHitches;
    /** What the last frame did, whose length is known only in this one. */
    private float savedMillis;
    private float beforeStream;
    private float beforeSaved;
    private int mostCalls;
    private float coldWorstFrame = -1f;
    private int coldHitches;

    WorldScene(Start start, int walkRooms) {
        this.start = start;
        this.walkRooms = walkRooms;
    }

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);
        context.renderer().lighting().ambientIntensity = 0.45f;
        context.renderer().decals().setCapacity(100);
        defineEffects(context.particles());
        addSun();

        collision = new Collision(world(), context.events());
        health = new HealthSystem(world(), context.events());
        states = new EnemyStates(health);
        BrainSystem brains = new BrainSystem(world());
        states.register(brains);
        ProjectileSystem projectiles = new ProjectileSystem(world(), context.time(), context.prefabs(),
                context.events(), collision, health, context.renderer().decals())
                .decalStyle("scorch", new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(30f, 2f))
                .particles(context.particles())
                .audio(context.audio());
        world().addSystem(new TwinStickControlSystem(world(), context.input()));
        world().addSystem(new PerceptionSystem(world(), collision));
        world().addSystem(brains);
        nav = new RoomNav(world(), context.events(), WorldDemo.CELL, NAV_SIZE, NAV_CELL);
        world().addSystem(new SwarmSystem(world(), collision, nav.grid()).spreadFields());
        world().addSystem(new CharacterSystem(world(), context.events(), collision));
        world().addSystem(new WeaponSystem(world(), projectiles));
        world().addSystem(projectiles);
        world().addSystem(new SpawnerSystem(world(), context.prefabs(), context.events()));
        world().addSystem(new CollisionSystem(world(), collision));
        world().addSystem(health);
        world().addSystem(new HitFlashSystem(world(), context.events()));
        animation = new ActorAnimation(world());
        world().addSystem(animation);

        ProcgenRules rules = ProcgenRules.parse(context.assets().get("world.rules", JsonValue.class), "world.rules");
        generator = new SectorGenerator(rules, new RoomModules(context.assets(), WorldDemo.CELL));
        state = new WorldState(world(), context.events(), context.flags());
        int sx = 0;
        int sz = 0;
        String notice = "";
        if (start.slot() != null) {
            context.flags().load(start.slot());
            try {
                if (state.resume() == WorldState.Resume.ROOMS_RESET) {
                    notice = "This save is from an older generator: its rooms were reset";
                }
            } catch (ProcgenException e) {
                LOG.warn("Cannot resume the save: " + e.getMessage());
                context.scenes().replace(new TitleScene(null, "This save is from a newer version", false));
                return;
            }
            sx = start.slot().getInt(WorldSave.SECTOR_X, 0);
            sz = start.slot().getInt(WorldSave.SECTOR_Z, 0);
        } else {
            context.flags().clear();
            state.begin(start.seed() != null ? start.seed() : MathUtils.random(1L, 999_999L));
        }
        builder = new TimedRoomBuilder(new LevelRoomBuilder(new LevelLoader(context.assets(), context.prefabs()),
                context.prefabs(), rules));
        streamer = new WorldStreamer(world(), context.events(), generator, state.seed(), builder,
                StreamSettings.defaults(WorldDemo.CELL));
        rooms = new Rooms(world(), context.events(), streamer, state, context.prefabs(),
                RoomsSettings.defaults("prefab.key"));
        map = new WorldMap(context.events(), streamer, state, context.flags());

        rooms.safeRoomPosition(sx, sz, at);
        player = context.prefabs().spawn(world(), "prefab.player", at.x, 0f, at.z);
        world().setName(player, "player");
        playerHealth = world().get(player, Health.class);
        stick = world().get(player, TwinStickControl.class);
        addCamera(context);
        listen(context);
        streamer.prime(at.x, at.z);
        nav.updateAll(at.x, at.z);
        projectiles.warm("prefab.bolt.player", 24);
        projectiles.warm("prefab.bolt.enemy", 64);
        addHud();
        warmEnemies(context);
        context.saves().setSuspendSave(this::save);
        mapIn = openMapAtStart ? 1f : -1f;   // once the camera has followed the player
        if (walkRooms > 0) {
            walk = new WorldWalk(generator, state.seed(), walkRooms, WALK_SPEED);
            world().remove(player, Mover.class);   // the walk goes through walls
        }
        show(notice.isEmpty() ? String.format(Locale.ROOT, "Seed %d", state.seed()) : notice);
        LOG.info(String.format(Locale.ROOT, "World ready: seed %d, sector (%d, %d), %d rooms loaded, layout digest %s",
                state.seed(), sx, sz, streamer.stats().loadedRooms(), digest()));
    }

    /**
     * Compiles the enemies' shaders before the first fight: one of each, far below the world, warmed with the rest of
     * the scene's materials, then removed (otherwise the first fight's spawn costs a long frame).
     */
    private void warmEnemies(EngineContext context) {
        IntArray spawned = new IntArray();
        for (String enemy : new String[] {"prefab.chaser", "prefab.shooter", "prefab.spreader", "prefab.key",
            "prefab.heart"}) {
            spawned.add(context.prefabs().spawn(world(), enemy, 0f, -100f, 0f));
        }
        context.renderer().materials().warmUp(world());
        for (int i = 0; i < spawned.size; i++) {
            world().destroy(spawned.get(i));
        }
    }

    /** The layout hash of sector (0, 0), the same on every device for a seed (criterion 1). */
    String digest() {
        return Long.toHexString(generator.generate(state.seed(), 0, 0).hash());
    }

    private void listen(EngineContext context) {
        subscriptions.add(context.events().on(Died.class, e -> justDied.add(e.entity())));
        subscriptions.add(context.events().on(Damaged.class, this::damaged));
        subscriptions.add(context.events().on(RoomFightStarted.class, e -> {
            fighting = true;
            LOG.info("Fight started at " + String.format(Locale.ROOT, "%.1f s", playSeconds));
        }));
        subscriptions.add(context.events().on(RoomCleared.class, e -> {
            if (fighting) {
                show("Room cleared");
                fighting = false;
                saveSoon = true;   // rooms without a fight clear on entry: those wait for the timer
            }
        }));
        subscriptions.add(context.events().on(KeyTaken.class, e -> {
            show("Key taken: the boss door is open to you");
            saveSoon = true;
        }));
        subscriptions.add(context.events().on(DoorLocked.class, e -> show("Locked: find the key")));
        subscriptions.add(context.events().on(RoomLoaded.class, this::findHearts));
        subscriptions.add(context.events().on(SectorGenerated.class, this::timeGeneration));
    }

    /** Times generating the sector again, as the exit gate's generation budget is about generation alone. */
    private void timeGeneration(SectorGenerated e) {
        long t0 = System.nanoTime();
        generator.generate(state.seed(), e.layout().sectorX(), e.layout().sectorZ());
        genLast = (System.nanoTime() - t0) / 1e6f;
        genWorst = Math.max(genWorst, genLast);
        sectors++;
        LOG.info(String.format(Locale.ROOT, "Generated sector (%d, %d): %d rooms in %.2f ms",
                e.layout().sectorX(), e.layout().sectorZ(), e.layout().roomCount(), genLast));
    }

    private void findHearts(RoomLoaded e) {
        for (int i = 0; i < e.entities().size; i++) {
            int entity = e.entities().get(i);
            LevelNode node = world().isAlive(entity) ? world().get(entity, LevelNode.class) : null;
            if (node != null && node.properties.contains("\"prefab.heart\"")) {
                hearts.add(entity);
            }
        }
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

    private void addCamera(EngineContext context) {
        int camera = world().create();
        rig = world().add(camera, new TopDownCamera());
        rig.target = world().ref(player);
        rig.pitch = 57f;
        rig.distance = 18f;
        rig.smoothing = 6f;
        rig.lookAhead = 2.5f;
        shake = world().add(camera, new CameraShake());
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    private void addHud() {
        caption = new Label("", ui().skin());
        caption.setAlignment(Align.center);
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        captionCell = panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        Table top = new Table();   // added after the full map, so the caption stays above its dimming
        top.setFillParent(true);
        top.setTouchable(Touchable.disabled);
        top.top().add(panel).padTop(ui().dp(10f));

        minimap = new MinimapWidget(map, ui().skin(), MapStyle.defaults(ui()));
        corner = new Table();
        corner.setFillParent(true);
        corner.top().right().pad(ui().dp(10f)).padRight(ui().dp(84f));   // left of the pause and map buttons
        corner.setTouchable(Touchable.childrenOnly);
        corner.add(minimap);
        ui().stage().addActor(corner);
        full = new Table();
        full.setFillParent(true);
        full.setBackground(ui().skin().newDrawable("white", 0f, 0f, 0f, 0.55f));
        full.setVisible(false);
        closeMap = new TextButton("Close map", ui().skin());   // on a phone the map covers the Map button
        closeMap.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                if (minimap.isFull()) {
                    toggleMap();
                }
            }
        });
        ui().stage().addActor(full);
        ui().stage().addActor(top);
    }

    private void damaged(Damaged e) {
        animation.hurt(e.target());
        if (e.target() == player) {
            shake.addTrauma(HURT_TRAUMA);
            world().transforms().getWorldPosition(player, at);
            context().audio().playAt("sfx.hurt", at.x, at.y, at.z);
        }
    }

    @Override
    protected void update(float delta) {
        EngineContext context = context();
        if (context.input().justPressed("map")) {
            toggleMap();
        }
        if (context.input().justPressed("pause") && respawnIn < 0f) {
            if (minimap.isFull()) {
                toggleMap();
            } else {
                context.time().setPaused(!context.time().paused());
                if (context.time().paused()) {
                    save();
                }
            }
        }
        if (mapIn > 0f) {
            mapIn -= delta;
            if (mapIn <= 0f) {
                toggleMap();
            }
        }
        float dt = context.time().paused() ? 0f : delta;
        playSeconds += dt;
        world().transforms().getWorldPosition(player, at);
        streamer.update(at.x, at.z);
        rooms.update(player, dt);
        long navFrom = System.nanoTime();
        nav.update(at.x, at.z);
        if (walk != null && walk.done() > WARM_ROOMS) {
            navWorst = Math.max(navWorst, (System.nanoTime() - navFrom) / 1e6f);
        }
        handleDeaths(context.particles());
        updateCorpses(dt);
        takeHearts();
        updateAim();
        minimap.setPlayer(at.x, at.z, world().get(player, Transform.class).rotation.getYaw());
        if (respawnIn >= 0f) {
            respawnIn -= context.time().unscaledDelta();
            if (respawnIn <= 0f) {
                respawn();
            }
        }
        if (walk != null) {
            walk.update(world(), health, state, rooms.inFight(), player, dt);
            if (walk.done() == WARM_ROOMS && coldWorstFrame < 0f) {
                coldWorstFrame = streamWorstFrame;   // the walk's first rooms: code and shaders warming up
                coldHitches = hitches;
                streamWorstFrame = 0f;
                hitches = 0;
                streamer.resetStats();
                builder.reset();
            }
            if (walk.finished()) {
                finishWalk();
            }
        }
        saveIn -= dt;
        if (saveIn <= 0f || saveSoon) {
            save(true);   // at most once a frame
        }
        messageLeft -= delta;
        updateCaption(context);
        measure(context);
    }

    private void toggleMap() {
        boolean open = !minimap.isFull();
        minimap.remove();
        minimap.setFull(open);
        if (open) {
            minimap.setZoom(ui().dp(FULL_MAP_CELL_DP));
            full.add(minimap).prefSize(0f).grow().pad(ui().dp(24f)).padBottom(ui().dp(8f)).row();
            full.add(closeMap).width(ui().dp(160f)).height(ui().dp(48f)).padBottom(ui().dp(16f));
        } else {
            full.clearChildren();
            corner.add(minimap);
        }
        full.setVisible(open);
        context().time().setPaused(open);
    }

    /** Dead enemies stop and are removed later; broken props go at once; the player respawns. */
    private void handleDeaths(Particles particles) {
        for (int i = 0; i < justDied.size; i++) {
            int e = justDied.get(i);
            if (!world().isAlive(e)) {
                continue;
            }
            world().transforms().getWorldPosition(e, at);
            if (e == player) {
                respawnIn = RESPAWN_SECONDS;
                world().remove(e, TwinStickControl.class);
                stop(e);
                LOG.info("The player fell in room " + roomName());
                continue;
            }
            Team team = world().get(e, Team.class);
            if (team == null || team.id == 0) {
                particles.burst("poof", at.x, at.y + 0.4f, at.z, 0f, 1f, 0f);
                context().audio().playAt("sfx.death", at.x, at.y, at.z);
                world().destroy(e);   // a broken prop stays broken (F3-040)
                continue;
            }
            if (team.id != TEAM_ENEMY || dying.contains(e)) {
                continue;
            }
            states.forget(e);
            for (Class<?> type : new Class<?>[] {Brain.class, Senses.class, Swarm.class, Weapon.class,
                Hurtbox.class, Collider.class, Mover.class}) {
                world().remove(e, type);
            }
            stop(e);
            world().get(e, CharacterMotor.class).takesKnockback = false;
            particles.burst("poof", at.x, at.y + 0.6f, at.z, 0f, 1f, 0f);
            context().audio().playAt("sfx.death", at.x, at.y, at.z);
            dying.add(e);
            dyingLeft.add(CORPSE_SECONDS);
        }
        justDied.clear();
    }

    private void stop(int e) {
        Intent in = world().get(e, Intent.class);
        in.moveX = 0f;
        in.moveZ = 0f;
        in.firing = false;
    }

    private void updateCorpses(float delta) {
        for (int i = dying.size - 1; i >= 0; i--) {
            float left = dyingLeft.get(i) - delta;
            if (left > 0f) {
                dyingLeft.set(i, left);
                continue;
            }
            int e = dying.get(i);
            if (world().isAlive(e)) {
                world().destroy(e);
            }
            dying.removeIndex(i);
            dyingLeft.removeIndex(i);
        }
    }

    /** Back in the sector's safe room with full health; the unfinished fight starts again on return (GD3-001). */
    private void respawn() {
        respawnIn = -1f;
        rooms.abortFight();
        fighting = false;
        rooms.safeRoomPosition(streamer.sectorX(at.x), streamer.sectorZ(at.z), at);
        world().get(player, Transform.class).teleport(at.x, 0f, at.z);
        playerHealth.current = playerHealth.max;
        playerHealth.dead = false;
        stick = world().add(player, new TwinStickControl());
        show("Back in the safe room");
    }

    /** A heart in the treasure room heals fully; taken, it stays gone (F3-040). */
    private void takeHearts() {
        for (int i = hearts.size - 1; i >= 0; i--) {
            int h = hearts.get(i);
            if (!world().isAlive(h)) {
                hearts.removeIndex(i);
                continue;
            }
            Vector3 p = world().get(h, Transform.class).position;
            if (!playerHealth.dead && Math.abs(p.x - at.x) < HEART_DISTANCE && Math.abs(p.z - at.z) < HEART_DISTANCE) {
                health.heal(player, playerHealth.max);
                context().particles().burst("poof", p.x, p.y, p.z, 0f, 1f, 0f);
                world().destroy(h);
                hearts.removeIndex(i);
                show("Health restored");
            }
        }
    }

    /** The camera leans where the player aims. */
    private void updateAim() {
        if (world().has(player, TwinStickControl.class) && stick.aiming) {
            rig.aim.set(stick.aimX, 0f, stick.aimZ);
        } else {
            rig.aim.setZero();
        }
    }

    private void show(String text) {
        message = text;
        messageLeft = MESSAGE_SECONDS;
    }

    private String roomName() {
        SectorLayout l = rooms.currentLayout();
        return l == null ? "-" : l.roomKey(rooms.currentRoom()) + " (" + l.room(rooms.currentRoom()).module().asset()
                + ")";
    }

    private void updateCaption(EngineContext context) {
        String text;
        if (walkResult != null) {
            text = walkResult;
        } else if (respawnIn >= 0f) {
            text = "Down - back to the safe room";
        } else if (minimap.isFull()) {
            text = "Map - drag to pan, pinch or wheel to zoom, M or Close map to close";
        } else if (context.time().paused()) {
            text = "Paused - saved. Esc or P to go on";
        } else {
            text = String.format(Locale.ROOT, "Health %d/%d  |  Rooms %d%s", playerHealth.current, playerHealth.max,
                    map.visitedRooms(), messageLeft > 0f ? "  |  " + message : "");
        }
        if (!text.equals(shownCaption)) {
            shownCaption = text;
            caption.setText(text);
        }
    }

    /** Writes the slot now (pause, suspend, leaving); returns its size in bytes. */
    int save() {
        return save(false);
    }

    /** Writes the slot now, or {@code later} over the next frames, so that no frame of the game takes it all. */
    private int save(boolean later) {
        saveIn = SAVE_SECONDS;
        saveSoon = false;
        if (streamer == null) {
            return -1;
        }
        world().transforms().getWorldPosition(player, at);
        long t0 = System.nanoTime();
        int sx = streamer.sectorX(at.x);
        int sz = streamer.sectorZ(at.z);
        if (later) {
            WorldSave.writeLater(context().saves(), state, context().flags(), sx, sz, map.visitedRooms(), playSeconds);
        } else {
            lastSaveBytes = WorldSave.write(context().saves(), state, context().flags(), sx, sz, map.visitedRooms(),
                    playSeconds);
        }
        savedMillis = (System.nanoTime() - t0) / 1e6f;
        saveMillis = Math.max(saveMillis, savedMillis);
        return lastSaveBytes;
    }

    /**
     * The walk's results: generation cold (while walking, the first time the code runs) and warm (30 more sectors
     * generated at the end), and streaming since the walk's {@link #WARM_ROOMS}th room (the first rooms also pay for
     * the code and shaders warming up; both are logged).
     */
    private void finishWalk() {
        LOG.info("window walk " + walkFrom + " " + System.nanoTime());   // for phone-world.sh
        int bytes = save();
        WorldStreamer.Stats s = streamer.stats();
        float warmTotal = 0f;
        float warmWorst = 0f;
        for (int i = 0; i < WARM_SECTORS; i++) {
            long t0 = System.nanoTime();
            generator.generate(state.seed(), 100 + i, -100 - i);
            float ms = (System.nanoTime() - t0) / 1e6f;
            warmTotal += ms;
            warmWorst = Math.max(warmWorst, ms);
        }
        walkResult = String.format(Locale.ROOT, "Walk: %d rooms, %d sectors, save %d B, digest %s\n"
                        + "Generation: cold worst %.2f ms, warm %.2f ms average, %.2f ms worst\n"
                        + "From room %d: streaming worst %.1f ms a frame; worst frame %.0f ms, %d over %.0f ms\n"
                        + "Room build: %.1f ms average, worst %.1f ms (%s); render calls at most %d; save worst %.1f ms\n%s",
                walk.done(), sectors, bytes, digest(), genWorst, warmTotal / WARM_SECTORS, warmWorst, walk.done() > WARM_ROOMS ? WARM_ROOMS : 0,
                s.worstMillis(), streamWorstFrame, hitches, HITCH_MILLIS, builder.averageMillis(),
                builder.worstMillis(), builder.worstModule(), mostCalls, saveMillis, builder.perModule());
        context().debug().setVisible(false);
        caption.setWrap(true);
        caption.setAlignment(Align.left);
        captionCell.width(ui().width() * 0.8f);
        context().saves().global().set(WALK_KEY, walkResult);   // on a phone: run-as ... cat files/saves/global.json
        context().saves().flush();
        LOG.info(String.format(Locale.ROOT, "Walk done: %d rooms (%d skipped), %d visited, %d sectors generated; "
                        + "generation cold worst %.2f ms, warm average %.3f ms and worst %.3f ms over %d sectors; "
                        + "from room %d on: streaming worst %.2f ms a frame, worst frame while streaming %.1f ms, %d "
                        + "frames over %.1f ms (cold: %.1f ms, %d over); most render calls %d; save %d bytes; digest %s",
                walk.done(), walk.skipped(), map.visitedRooms(), sectors, genWorst, warmTotal / WARM_SECTORS,
                warmWorst, WARM_SECTORS, WARM_ROOMS, s.worstMillis(), streamWorstFrame, hitches, HITCH_MILLIS,
                coldWorstFrame, coldHitches, mostCalls, bytes, digest()));
        LOG.info(String.format(Locale.ROOT, "Walk frames after the first room: %d, over %.0f ms %d (%.1f%%), "
                        + "over %.1f ms %d; save worst %.1f ms; ways worst %.2f ms", walkFrames,
                        LATE_MILLIS, walkLate, 100f * walkLate / Math.max(1, walkFrames), HITCH_MILLIS,
                        walkHitches, saveMillis, navWorst));
        LOG.info(String.format(Locale.ROOT, "Room builds from room %d on: average %.2f ms, worst per module: %s",
                WARM_ROOMS, builder.averageMillis(), builder.perModule()));
        walk = null;
        if (Boolean.getBoolean("ember.exitAfterWalk")) {
            Gdx.app.exit();
        }
    }

    private void measure(EngineContext context) {
        float frame = Gdx.graphics.getDeltaTime() * 1000f;
        WorldStreamer.Stats s = streamer.stats();
        boolean streaming = s.waitingRooms() > 0 || s.lastMillis() > 0.5f;
        if (streaming && logFrames > 0) {
            streamWorstFrame = Math.max(streamWorstFrame, frame);
            if (frame > HITCH_MILLIS) {
                hitches++;
            }
        }
        if (walk != null && walk.done() > 1) {   // the start room counts as done at once
            walkFrom = walkFrames++ == 0 ? System.nanoTime() : walkFrom;
            walkLate += frame > LATE_MILLIS ? 1 : 0;
            walkHitches += frame > HITCH_MILLIS ? 1 : 0;
            if (frame > LATE_MILLIS) {
                LOG.info(String.format(Locale.ROOT, "late: %.1f ms, of it streaming %.1f, saving %.1f; room %d", frame,
                        beforeStream, beforeSaved, walk.done()));
            }
        }
        beforeStream = s.lastMillis();
        beforeSaved = savedMillis;
        savedMillis = 0f;
        int calls = context.renderer().renderCallsLastFrame();
        mostCalls = Math.max(mostCalls, calls);
        logSeconds += Gdx.graphics.getDeltaTime();
        logFrames++;
        logCalls += calls;
        logWorstFrame = Math.max(logWorstFrame, frame);
        if (logSeconds < LOG_SECONDS) {
            return;
        }
        extra.setLength(0);
        extra.append(String.format(Locale.ROOT, "world: %d rooms, stream %.1f/%.1f ms, gen %.2f/%.2f ms, save %d B",
                s.loadedRooms(), s.lastMillis(), s.worstMillis(), genLast, genWorst, lastSaveBytes));
        context.debug().recordExtra(extra);
        LOG.info(String.format(Locale.ROOT, "frame %.2f ms (worst %.1f); %d render calls; %d rooms loaded, %d "
                        + "waiting; streaming worst %.2f ms; generation worst %.2f ms; %d entities; room %s",
                logSeconds * 1000f / logFrames, logWorstFrame, logCalls / logFrames, s.loadedRooms(),
                s.waitingRooms(), s.worstMillis(), genWorst, world().entityCount(), roomName()));
        logSeconds = 0f;
        logFrames = 0;
        logCalls = 0;
        logWorstFrame = 0f;
    }

    @Override
    protected void exit() {
        if (streamer != null) {
            save();
            context().saves().setSuspendSave(null);
            for (Subscription s : subscriptions) {
                s.cancel();
            }
            map.dispose();
            rooms.dispose();
            nav.dispose();
            state.dispose();
        }
    }

    // ---- for tests ----

    WorldStreamer streamer() {
        return streamer;
    }

    WorldState state() {
        return state;
    }

    Rooms rooms() {
        return rooms;
    }

    WorldMap map() {
        return map;
    }

    int player() {
        return player;
    }

    WorldWalk walk() {
        return walk;
    }
}
