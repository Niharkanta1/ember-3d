package dev.ember3d.spike.s307;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.animation.Animator;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.TwinStick;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import java.util.Locale;

/**
 * Spike S3-07 (throwaway): the first game's combat load on one arena. 60 enemies follow a flow field on a 64 x 64
 * grid towards the player and push each other apart; 300 projectiles fly (instanced), hit walls (scorch decals, at
 * most 100) and enemies; all game logic runs at the 60 Hz fixed step. The player is driven by twin-stick controls
 * (I3-330, F3-027) and walks a loop on its own after three seconds without input.
 *
 * <p>Every 5 seconds the log gets the frame time, the fixed step's parts (flow field, enemies, projectiles) and the
 * render calls. Tap or M cycles the enemy look: the KayKit dummy (8 parts, skinned) with outlines, without, and a
 * one-part barrel.
 */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");

    static final int GRID = 64;
    static final float CELL = 0.5f;
    static final float HALF = GRID * CELL / 2f;   // 16 m: the arena is 32 x 32 m
    static final int ENEMIES = 60;
    static final int PROJECTILES = 300;
    static final int DECALS = 100;
    static final float ENEMY_RADIUS = 0.35f;
    static final float ENEMY_SPEED = 3.2f;
    static final float PLAYER_RADIUS = 0.4f;
    static final float PLAYER_SPEED = 5f;
    /** Seconds without twin-stick input before the player walks its loop again. */
    static final float MANUAL_SECONDS = 3f;
    /** Spread of the player's shots around the aim, radians either side. */
    static final float AIM_SPREAD = 0.12f;
    static final float SHOT_SPEED = 16f;
    static final float ENEMY_SHOT_SPEED = 7f;
    static final float SHOT_LIFE = 3f;
    static final float LOG_SECONDS = 5f;
    /** Enemy looks: dummy with outlines, dummy, barrel. */
    static final String[] LOOKS = {"dummy + outline", "dummy", "barrel"};

    private final ArenaGrid grid = new ArenaGrid(GRID, GRID, CELL, -HALF, -HALF);
    private final ArenaCollision collision = new ArenaCollision(-HALF - 2f, -HALF - 2f, 2f * HALF + 4f, 1f, 64,
            ENEMIES + 1);
    private final Transform[] enemies = new Transform[ENEMIES];
    private final Model[] enemyModels = new Model[ENEMIES];
    private final Outline[] enemyOutlines = new Outline[ENEMIES];
    /** I3-320: the dummies run (F3-026); the barrel look has no clips. */
    private final Animator[] enemyAnimators = new Animator[ENEMIES];
    private final int[] enemyEntity = new int[ENEMIES];
    private final int[] enemyHealth = new int[ENEMIES];
    private final Transform[] shots = new Transform[PROJECTILES];
    /** Per projectile: x, z, vx, vz, seconds left, from the player (1) or an enemy (0). */
    private final float[] shotData = new float[PROJECTILES * 6];
    private final float[] pos = new float[2];
    private final float[] dir = new float[2];
    private final float[] push = new float[2];
    private final float[] normal = new float[2];
    private final DecalStyle scorch = new DecalStyle("texture.scorch").setSize(0.9f).setLifetime(30f, 2f);
    private Transform player;
    private float playerAngle;
    /** I3-330: the player is driven by twin-stick controls (F3-027); without input for a while it walks its loop. */
    private TwinStick stick;
    private TopDownCamera rig;
    private final Vector2 stickMove = new Vector2();
    private final Vector2 stickAim = new Vector2();
    private float idleSeconds = MANUAL_SECONDS;
    private boolean manual;
    private boolean firing;
    private int look;
    private Label caption;
    private int lastGoal = -1;
    // timings, nanoseconds summed since the last log
    private long flowNanos;
    private long enemyNanos;
    private long shotNanos;
    private int steps;
    private int flowRebuilds;
    private float frameSeconds;
    private int frames;
    private long renderCalls;
    private int hits;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().lighting().ambientIntensity = 0.4f;
        context.renderer().decals().setCapacity(DECALS);
        addSun();
        addArena();
        addPlayer();
        addEnemies();
        addProjectiles();
        addCamera(context);
        stick = new TwinStick(context.input(), "move", "aim", "fire");
        world().addSystem(new CombatStep(world().family(PlayerTag.class)));
        addCaption();
        context.renderer().materials().warmUp(world());
    }

    private void addSun() {
        int sun = world().create();
        Transform t = new Transform();
        t.position.set(12f, 20f, 8f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, t);
        DirectionalLight light = new DirectionalLight();
        light.color.set(1f, 0.95f, 0.88f, 1f);
        light.intensity = 3f;
        world().add(sun, light);
    }

    /** Floor tiles and outer walls are instanced; the inner blocks are drawn one by one with outlines. */
    private void addArena() {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                instanced("model.floor", -HALF + 2f + x * 4f, -0.5f, -HALF + 2f + z * 4f, 0f, 1f, 1f);
            }
        }
        for (int i = 0; i < 8; i++) {
            float along = -HALF + 2f + i * 4f;
            instanced("model.wall", along, 0f, -HALF - 0.5f, 0f, 0.5f, 1f);
            instanced("model.wall", along, 0f, HALF + 0.5f, 0f, 0.5f, 1f);
            instanced("model.wall", -HALF - 0.5f, 0f, along, 90f, 0.5f, 1f);
            instanced("model.wall", HALF + 0.5f, 0f, along, 90f, 0.5f, 1f);
        }
        collision.addBox(-HALF - 1f, -HALF - 1f, HALF + 1f, -HALF);
        collision.addBox(-HALF - 1f, HALF, HALF + 1f, HALF + 1f);
        collision.addBox(-HALF - 1f, -HALF, -HALF, HALF);
        collision.addBox(HALF, -HALF, HALF + 1f, HALF);
        // inner blocks (2 x 2 m) in two rings, and four barrels (1 m)
        float[][] blocks = {{-8, -8}, {8, -8}, {-8, 8}, {8, 8}, {0, -10}, {0, 10}, {-10, 0}, {10, 0},
            {-4, -4}, {4, 4}, {-4, 4}, {4, -4}, {-12, -12}, {12, 12}, {-12, 12}, {12, -12}};
        for (float[] b : blocks) {
            block("model.block", b[0], 0f, b[1], 0.5f, 1f);
        }
        float[][] barrels = {{-6, 0}, {6, 0}, {0, -6}, {0, 6}};
        for (float[] b : barrels) {
            block("model.barrel", b[0], 0.5f, b[1], 1f, 0.5f);
        }
    }

    private void instanced(String asset, float x, float y, float z, float yaw, float scaleY, float scale) {
        int e = world().create();
        Transform t = new Transform();
        t.position.set(x, y, z);
        t.setRotation(yaw, 0f, 0f);
        t.scale.set(scale, scaleY, scale);
        world().add(e, t);
        Model m = new Model(asset);
        m.instanced = true;
        world().add(e, m);
    }

    private void block(String asset, float x, float y, float z, float scale, float half) {
        int e = world().create();
        Transform t = new Transform();
        t.position.set(x, y, z);
        t.scale.set(scale, scale, scale);
        world().add(e, t);
        world().add(e, new Model(asset));
        Outline o = world().add(e, new Outline());
        o.width = 2.5f;
        collision.addBox(x - half, z - half, x + half, z + half);
        grid.block(x - half, z - half, x + half, z + half, ENEMY_RADIUS);
    }

    private void addPlayer() {
        int e = world().create();
        world().setName(e, "player");
        player = new Transform();
        player.scale.set(0.75f, 0.75f, 0.75f);
        player.teleport(0f, 0f, -2f);
        world().add(e, player);
        Model m = world().add(e, new Model("model.dummy"));
        m.flash.set(0.3f, 0.6f, 1f, 0.45f);
        world().add(e, new Outline()).width = 3f;
        world().add(e, new Animator("Running_A"));
    }

    private void addEnemies() {
        for (int i = 0; i < ENEMIES; i++) {
            int e = world().create();
            enemyEntity[i] = e;
            enemies[i] = new Transform();
            world().add(e, enemies[i]);
            enemyModels[i] = world().add(e, new Model("model.dummy"));
            enemyOutlines[i] = world().add(e, new Outline());
            enemyOutlines[i].width = 2f;
            enemyAnimators[i] = world().add(e, new Animator());
            enemyAnimators[i].speed = 0.9f + (i % 5) * 0.05f;
            respawn(i);
        }
        applyLook();
    }

    /** Puts enemy i at a random open cell near a corner. */
    private void respawn(int i) {
        float cx = (i % 2 == 0 ? -1f : 1f) * (HALF - 2.5f);
        float cz = ((i / 2) % 2 == 0 ? -1f : 1f) * (HALF - 2.5f);
        float x;
        float z;
        do {
            x = cx + MathUtils.random(-2f, 2f);
            z = cz + MathUtils.random(-2f, 2f);
        } while (grid.blocked(grid.cellX(x), grid.cellZ(z)));
        enemies[i].teleport(x, 0f, z);
        enemyHealth[i] = 3;
    }

    private void applyLook() {
        for (int i = 0; i < ENEMIES; i++) {
            boolean dummy = look != 2;
            enemyModels[i].asset = dummy ? "model.dummy" : "model.barrel";
            enemyAnimators[i].clip = dummy ? "Running_A" : null;
            float s = dummy ? 0.7f : 0.7f;
            enemies[i].scale.set(s, s, s);
            if (look == 0 && !world().has(enemyEntity[i], Outline.class)) {
                world().add(enemyEntity[i], enemyOutlines[i]);
            } else if (look != 0 && world().has(enemyEntity[i], Outline.class)) {
                world().remove(enemyEntity[i], Outline.class);
            }
        }
    }

    private void addProjectiles() {
        for (int i = 0; i < PROJECTILES; i++) {
            int e = world().create();
            shots[i] = new Transform();
            shots[i].scale.set(2f, 2f, 2f);
            world().add(e, shots[i]);
            Model m = new Model("model.bullet");
            m.instanced = true;
            world().add(e, m);
            fire(i);
            shotData[i * 6 + 4] = MathUtils.random(SHOT_LIFE);   // spread out at the start
        }
    }

    /** Fires projectile i: even ones from the player in a turning spray, odd ones from a random enemy at the player. */
    private void fire(int i) {
        int f = i * 6;
        float x;
        float z;
        float angle;
        float speed;
        if (i % 2 == 0 && manual && !firing) {   // held back until the player fires
            shotData[f] = player.position.x;
            shotData[f + 1] = player.position.z;
            shotData[f + 2] = 0f;
            shotData[f + 3] = 0f;
            shotData[f + 4] = MathUtils.random(0.02f, 0.2f);
            shotData[f + 5] = -1f;
            shots[i].teleport(player.position.x, -5f, player.position.z);
            return;
        }
        if (i % 2 == 0) {
            x = player.position.x;
            z = player.position.z;
            angle = manual ? MathUtils.atan2(stickAim.x, stickAim.y) + MathUtils.random(-AIM_SPREAD, AIM_SPREAD)
                    : playerAngle * 7f + i * 0.37f;
            speed = SHOT_SPEED;
            shotData[f + 5] = 1f;
        } else {
            Transform from = enemies[MathUtils.random(ENEMIES - 1)];
            x = from.position.x;
            z = from.position.z;
            angle = MathUtils.atan2(player.position.x - x, player.position.z - z) + MathUtils.random(-0.3f, 0.3f);
            speed = ENEMY_SHOT_SPEED;
            shotData[f + 5] = 0f;
        }
        float vx = MathUtils.sin(angle) * speed;
        float vz = MathUtils.cos(angle) * speed;
        shotData[f] = x;
        shotData[f + 1] = z;
        shotData[f + 2] = vx;
        shotData[f + 3] = vz;
        shotData[f + 4] = SHOT_LIFE;
        shots[i].teleport(x, 1f, z);
        shots[i].setRotation(angle * MathUtils.radiansToDegrees, 0f, 0f);
    }

    private void addCamera(EngineContext context) {
        int camera = world().create();
        rig = world().add(camera, new TopDownCamera());
        rig.target = world().ref(world().findByName("player"));
        rig.pitch = 60f;
        rig.distance = 24f;
        rig.smoothing = 5f;
        rig.bounds = new Rectangle(-8f, -8f, 16f, 16f);
        rig.lookAhead = 3f;
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    private void addCaption() {
        caption = new Label(captionText(), ui().skin());
        caption.setAlignment(Align.center);
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        ui().root().bottom().add(panel).padBottom(ui().dp(12f));
    }

    private String captionText() {
        return "S3-07: " + ENEMIES + " enemies, " + PROJECTILES + " projectiles  |  enemies: " + LOOKS[look]
                + "  |  M: change";
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("look")) {
            look = (look + 1) % LOOKS.length;
            applyLook();
            caption.setText(captionText());
            LOG.info("enemy look: " + LOOKS[look]);
            resetCounters();
        }
        updateStick(delta);
        frameSeconds += Gdx.graphics.getDeltaTime();
        frames++;
        renderCalls += context().renderer().renderCallsLastFrame();
        if (frameSeconds >= LOG_SECONDS) {
            float frameMs = frameSeconds * 1000f / frames;
            float perStep = steps == 0 ? 0f : 1f / steps / 1e6f;
            LOG.info(String.format(Locale.ROOT,
                    "[%s] frame %.2f ms (%d fps); per fixed step: flow %.3f ms (%d rebuilds, %.3f ms each), enemies %.3f ms, "
                            + "projectiles %.3f ms; %d render calls; %d entities; %d decals; %d hits",
                    LOOKS[look], frameMs, Math.round(1000f / frameMs), flowNanos * perStep, flowRebuilds,
                    flowRebuilds == 0 ? 0f : flowNanos / 1e6f / flowRebuilds,
                    enemyNanos * perStep, shotNanos * perStep, renderCalls / frames, world().entityCount(),
                    context().renderer().decals().count(), hits));
            resetCounters();
        }
    }

    /** Reads the twin-stick controls once per frame; the fixed step reads the copies. */
    private void updateStick(float delta) {
        stick.viewYaw = rig.yaw;
        stick.update(player.position.x, 1f, player.position.z);
        stick.move(stickMove);
        stick.aim(stickAim);
        boolean stickAims = stick.aiming() && stick.aimSource() == TwinStick.AimSource.STICK;
        if (!stickMove.isZero() || stick.firing() || stickAims) {
            idleSeconds = 0f;
        } else {
            idleSeconds += delta;
        }
        manual = idleSeconds < MANUAL_SECONDS;
        firing = manual && stick.firing();
        if (manual && stick.aiming()) {
            rig.aim.set(stickAim.x, 0f, stickAim.y);   // the camera leans where the player aims
        } else {
            rig.aim.setZero();
        }
    }

    private void resetCounters() {
        frameSeconds = 0f;
        frames = 0;
        renderCalls = 0;
        flowNanos = 0;
        enemyNanos = 0;
        shotNanos = 0;
        steps = 0;
        flowRebuilds = 0;
        hits = 0;
    }

    /** The game logic at the fixed step: player, flow field, enemies, projectiles. */
    private final class CombatStep extends EntitySystem {

        CombatStep(dev.ember3d.ecs.Family family) {
            super(Phase.FIXED, family);
        }

        @Override
        protected void begin() {
            float delta = context().config().fixedStep;
            steps++;
            movePlayer(delta);
            long t0 = System.nanoTime();
            int gx = grid.cellX(player.position.x);
            int gz = grid.cellZ(player.position.z);
            int goal = gz * GRID + gx;
            if (goal != lastGoal) {   // the field is rebuilt when the player enters another cell
                grid.flowTo(gx, gz);
                lastGoal = goal;
                flowRebuilds++;
            }
            long t1 = System.nanoTime();
            moveEnemies(delta);
            long t2 = System.nanoTime();
            moveShots(delta);
            long t3 = System.nanoTime();
            flowNanos += t1 - t0;
            enemyNanos += t2 - t1;
            shotNanos += t3 - t2;
        }

        @Override
        protected void process(int entity, float delta) {
            // all work is in begin()
        }
    }

    /** A marker the step's family needs; no entity has it. */
    static final class PlayerTag {
    }

    private void movePlayer(float delta) {
        if (manual) {
            pos[0] = player.position.x + stickMove.x * PLAYER_SPEED * delta;
            pos[1] = player.position.z + stickMove.y * PLAYER_SPEED * delta;
            collision.resolve(pos, PLAYER_RADIUS);
            player.position.set(pos[0], 0f, pos[1]);
            player.setRotation(MathUtils.atan2(stickAim.x, stickAim.y) * MathUtils.radiansToDegrees, 0f, 0f);
            return;
        }
        playerAngle += delta * 0.25f;
        float tx = MathUtils.sin(playerAngle) * 11f;
        float tz = MathUtils.sin(playerAngle * 2f) * 7f;
        float dx = tx - player.position.x;
        float dz = tz - player.position.z;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len > 0.01f) {
            float step = Math.min(len, 4f * delta);
            pos[0] = player.position.x + dx / len * step;
            pos[1] = player.position.z + dz / len * step;
            collision.resolve(pos, PLAYER_RADIUS);
            player.position.set(pos[0], 0f, pos[1]);
            player.setRotation(MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees, 0f, 0f);
        }
    }

    private void moveEnemies(float delta) {
        collision.clearMovers();
        for (int i = 0; i < ENEMIES; i++) {
            collision.addMover(i, enemies[i].position.x, enemies[i].position.z);
        }
        for (int i = 0; i < ENEMIES; i++) {
            Transform t = enemies[i];
            float x = t.position.x;
            float z = t.position.z;
            grid.direction(grid.cellX(x), grid.cellZ(z), dir);
            collision.separation(i, x, z, ENEMY_RADIUS * 2.2f, push);
            float vx = dir[0] * ENEMY_SPEED + push[0] * 4f;
            float vz = dir[1] * ENEMY_SPEED + push[1] * 4f;
            pos[0] = x + vx * delta;
            pos[1] = z + vz * delta;
            collision.resolve(pos, ENEMY_RADIUS);
            t.position.set(pos[0], 0f, pos[1]);
            if (dir[0] != 0f || dir[1] != 0f) {
                t.setRotation(MathUtils.atan2(dir[0], dir[1]) * MathUtils.radiansToDegrees, 0f, 0f);
            }
            if (enemyModels[i].flash.a > 0f) {
                enemyModels[i].flash.a = Math.max(0f, enemyModels[i].flash.a - delta * 6f);
            }
        }
    }

    private void moveShots(float delta) {
        Decals decals = context().renderer().decals();
        for (int i = 0; i < PROJECTILES; i++) {
            int f = i * 6;
            float x = shotData[f];
            float z = shotData[f + 1];
            float nx = x + shotData[f + 2] * delta;
            float nz = z + shotData[f + 3] * delta;
            shotData[f + 4] -= delta;
            if (shotData[f + 4] <= 0f) {
                fire(i);
                continue;
            }
            if (shotData[f + 5] < 0f) {   // held back (manual control, not firing)
                continue;
            }
            if (collision.pointHit(nx, nz, x, z, normal) >= 0) {
                decals.spawn(scorch, nx, 1f, nz, normal[0], 0f, normal[1], MathUtils.random(360f));
                fire(i);
                continue;
            }
            if (shotData[f + 5] > 0f) {
                int enemy = collision.moverAt(nx, nz, ENEMY_RADIUS + 0.05f);
                if (enemy >= 0) {
                    hits++;
                    enemyModels[enemy].flash.set(Color.WHITE);
                    if (--enemyHealth[enemy] <= 0) {
                        respawn(enemy);
                    }
                    fire(i);
                    continue;
                }
            }
            shotData[f] = nx;
            shotData[f + 1] = nz;
            shots[i].position.set(nx, 1f, nz);
        }
    }
}
