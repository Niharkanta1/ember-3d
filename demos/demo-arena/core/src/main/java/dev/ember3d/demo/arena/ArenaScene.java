package dev.ember3d.demo.arena;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.audio.Audio;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Log;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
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
import dev.ember3d.kit.common.Team;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.DirectionalLight;
import java.util.Locale;

/**
 * The arena (F3-033): the player against endless {@link Waves} of chasers, shooters and spreaders. Wires the kits
 * together: twin-stick controls drive the player's intent; perception, brains ({@link EnemyStates}) and swarm steering
 * drive the enemies'; motors move everyone on planar collision; weapons fire pooled projectiles that hurt, flash, knock
 * back, burst particles, leave scorch decals and are heard where they land.
 *
 * <p>Esc or P pauses, R restarts; in dev mode G draws the navigation grid and the flow field to the player. Every 5
 * seconds the log gets the frame time, render calls and the number of enemies.
 */
final class ArenaScene extends Scene {

    private static final Log LOG = Log.get("arena");

    static final int GRID = 48;
    static final float CELL = 0.5f;
    static final float AGENT_RADIUS = 0.4f;
    static final int TEAM_ENEMY = 2;
    static final int DECALS = 100;
    static final float CORPSE_SECONDS = 1.5f;
    static final float RESTART_SECONDS = 2.5f;
    static final float HURT_TRAUMA = 0.45f;
    static final float LOG_SECONDS = 5f;
    private static final Color BLOCKED = new Color(1f, 0.3f, 0.3f, 0.5f);
    private static final Color FLOW = new Color(0.4f, 1f, 0.6f, 0.8f);

    private final NavGrid grid = new NavGrid(GRID, GRID, CELL, -ArenaLayout.HALF, -ArenaLayout.HALF);
    private final Waves waves = new Waves(ArenaLayout.GATES.length / 2);
    private final IntArray dying = new IntArray();
    private final FloatArray dyingLeft = new FloatArray();
    private final IntArray justDied = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector2 flow = new Vector2();
    private Collision collision;
    private HealthSystem health;
    private ActorAnimation animation;
    private EnemyStates states;
    private FlowField debugField;
    private int player;
    private Health playerHealth;
    private TwinStickControl stick;
    private TopDownCamera rig;
    private CameraShake shake;
    private int alive;
    private int kills;
    private float restartIn = -1f;
    private boolean showGrid;
    private Label caption;
    private String shownCaption = "";
    private float logSeconds;
    private int logFrames;
    private long logCalls;
    private int maxAlive;

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);
        context.renderer().lighting().ambientIntensity = 0.45f;
        context.renderer().decals().setCapacity(DECALS);
        defineEffects(context.particles());
        addSun();
        ArenaLayout.build(world());

        collision = new Collision(world(), context.events());
        collision.step();
        new NavGridBuilder(collision, world()).agentRadius(AGENT_RADIUS).build(grid);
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
        world().addSystem(new SwarmSystem(world(), collision, grid));
        world().addSystem(new CharacterSystem(world(), context.events(), collision));
        world().addSystem(new WeaponSystem(world(), projectiles));
        world().addSystem(projectiles);
        world().addSystem(new CollisionSystem(world(), collision));
        world().addSystem(health);
        world().addSystem(new HitFlashSystem(world(), context.events()));
        animation = new ActorAnimation(world());
        world().addSystem(animation);

        player = context.prefabs().spawn(world(), "prefab.player", ArenaLayout.START_X, 0f, ArenaLayout.START_Z);
        world().setName(player, "player");
        playerHealth = world().get(player, Health.class);
        stick = world().get(player, TwinStickControl.class);
        addCamera(context);
        projectiles.warm("prefab.bolt.player", 24);
        projectiles.warm("prefab.bolt.enemy", 64);

        context.events().on(Died.class, e -> justDied.add(e.entity()));
        context.events().on(Damaged.class, this::damaged);
        addCaption();
        context.renderer().materials().warmUp(world());
        LOG.info("Arena ready: " + countWalkable() + " walkable cells of " + GRID * GRID);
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
        rig.distance = 16f;
        rig.smoothing = 6f;
        rig.lookAhead = 2.5f;
        float inner = ArenaLayout.HALF - 5f;
        rig.bounds = new Rectangle(-inner, -inner, 2f * inner, 2f * inner);
        shake = world().add(camera, new CameraShake());
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    private void addCaption() {
        caption = new Label("", ui().skin());
        caption.setAlignment(Align.center);
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        ui().root().top().add(panel).padTop(ui().dp(10f));
    }

    private int countWalkable() {
        int n = 0;
        for (int x = 0; x < GRID; x++) {
            for (int z = 0; z < GRID; z++) {
                n += grid.isWalkable(x, z) ? 1 : 0;
            }
        }
        return n;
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
        if (context.input().justPressed("restart")) {
            context.scenes().restart();
            return;
        }
        if (context.input().justPressed("pause") && restartIn < 0f) {
            context.time().setPaused(!context.time().paused());
        }
        if (context.input().justPressed("grid") && context.debug().isAvailable()) {
            showGrid = !showGrid;
        }
        handleDeaths(context.audio(), context.particles());
        updateCorpses(delta);
        waves.update(delta, alive, this::spawn);
        updateAim();
        if (restartIn >= 0f) {
            restartIn -= context.time().unscaledDelta();
            if (restartIn <= 0f) {
                context.scenes().restart();
                return;
            }
        }
        if (showGrid) {
            drawGrid(context.debug());
        }
        updateCaption(context);
        logBudget(context);
    }

    /** Puts one enemy at a gate: the group stands side by side across the gate, facing the middle. */
    private void spawn(int archetype, int gate, int slot) {
        float gx = ArenaLayout.GATES[gate * 2];
        float gz = ArenaLayout.GATES[gate * 2 + 1];
        float side = (slot - 1) * 1.2f;
        float x = gz != 0f ? gx + side : gx;
        float z = gz != 0f ? gz : gz + side;
        int e = context().prefabs().spawn(world(), Waves.ARCHETYPES[archetype], x, 0f, z);
        world().get(e, Transform.class).setRotation(MathUtils.atan2(-x, -z) * MathUtils.radiansToDegrees, 0f, 0f);
        if (!playerHealth.dead) {
            EnemyStates.alert(world(), e, player);
        }
        alive++;
        maxAlive = Math.max(maxAlive, alive);
    }

    /** Dead enemies stop thinking, moving, firing and colliding, fall, puff and are removed later. */
    private void handleDeaths(Audio audio, Particles particles) {
        for (int i = 0; i < justDied.size; i++) {
            int e = justDied.get(i);
            if (!world().isAlive(e)) {
                continue;
            }
            world().transforms().getWorldPosition(e, at);
            if (e == player) {
                restartIn = RESTART_SECONDS;
                world().remove(e, TwinStickControl.class);
                Intent in = world().get(e, Intent.class);
                in.moveX = 0f;
                in.moveZ = 0f;
                in.firing = false;
                LOG.info("The player fell in wave " + waves.wave() + " after " + kills + " kills");
                continue;
            }
            Team team = world().get(e, Team.class);
            if (team == null || team.id != TEAM_ENEMY || dying.contains(e)) {
                continue;
            }
            kills++;
            alive--;
            states.forget(e);
            for (Class<?> type : new Class<?>[] {Brain.class, Senses.class, Swarm.class, Weapon.class,
                Hurtbox.class, Collider.class, Mover.class}) {
                world().remove(e, type);
            }
            Intent in = world().get(e, Intent.class);
            in.moveX = 0f;
            in.moveZ = 0f;
            in.firing = false;
            world().get(e, CharacterMotor.class).takesKnockback = false;
            particles.burst("poof", at.x, at.y + 0.6f, at.z, 0f, 1f, 0f);
            audio.playAt("sfx.death", at.x, at.y, at.z);
            dying.add(e);
            dyingLeft.add(CORPSE_SECONDS);
        }
        justDied.clear();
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

    /** The camera leans where the player aims. */
    private void updateAim() {
        if (world().has(player, TwinStickControl.class) && stick.aiming) {
            rig.aim.set(stick.aimX, 0f, stick.aimZ);
        } else {
            rig.aim.setZero();
        }
    }

    private void updateCaption(EngineContext context) {
        String text;
        if (restartIn >= 0f) {
            text = String.format(Locale.ROOT, "Down in wave %d with %d kills - starting over", waves.wave(), kills);
        } else if (context.time().paused()) {
            text = "Paused - Esc or P to go on, R to restart";
        } else if (waves.wave() == 0 || waves.untilNext() > 0f) {
            text = String.format(Locale.ROOT, "Wave %d in %d  |  Health %d/%d  |  Kills %d", waves.wave() + 1,
                    (int) Math.ceil(waves.untilNext() > 0f ? waves.untilNext() : 3f), playerHealth.current,
                    playerHealth.max, kills);
        } else {
            text = String.format(Locale.ROOT, "Wave %d  |  %d left  |  Health %d/%d  |  Kills %d", waves.wave(),
                    waves.left(), playerHealth.current, playerHealth.max, kills);
        }
        if (!text.equals(shownCaption)) {
            shownCaption = text;
            caption.setText(text);
        }
    }

    /** Blocked cells, and the flow towards the player on every other cell (dev mode, G). */
    private void drawGrid(DebugOverlay debug) {
        if (debugField == null) {
            debugField = new FlowField(grid);
        }
        world().transforms().getWorldPosition(player, at);
        debugField.setGoal(at.x, at.z);
        debugField.update();
        for (int x = 0; x < GRID; x++) {
            for (int z = 0; z < GRID; z++) {
                float cx = grid.centerX(x);
                float cz = grid.centerZ(z);
                if (!grid.isWalkable(x, z)) {
                    debug.rect(cx - CELL / 2f, cz - CELL / 2f, CELL, CELL, BLOCKED);
                } else if ((x + z) % 2 == 0 && debugField.direction(cx, cz, flow)) {
                    debug.line(cx, cz, cx + flow.x * CELL * 0.8f, cz + flow.y * CELL * 0.8f, FLOW);
                }
            }
        }
    }

    private void logBudget(EngineContext context) {
        logSeconds += Gdx.graphics.getDeltaTime();
        logFrames++;
        logCalls += context.renderer().renderCallsLastFrame();
        if (logSeconds < LOG_SECONDS) {
            return;
        }
        LOG.info(String.format(Locale.ROOT, "frame %.2f ms; %d render calls; wave %d, %d enemies (most %d); %d "
                        + "entities; %d decals; %d particles", logSeconds * 1000f / logFrames, logCalls / logFrames,
                waves.wave(), alive, maxAlive, world().entityCount(), context.renderer().decals().count(),
                context.particles().count()));
        logSeconds = 0f;
        logFrames = 0;
        logCalls = 0;
    }
}
