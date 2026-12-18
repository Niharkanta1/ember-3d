package dev.ember3d.proto.heights.scene;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.input.TwinStick;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.GroundShadowSystem;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.proto.heights.aim.AimMode;
import dev.ember3d.proto.heights.aim.HeightSnap;
import dev.ember3d.proto.heights.aim.PlayerAim;
import dev.ember3d.proto.heights.aim.PlayerAimSystem;
import dev.ember3d.proto.heights.aim.PointerAim;
import dev.ember3d.proto.heights.combat.GunSystem;
import dev.ember3d.proto.heights.combat.ShotListener;
import dev.ember3d.proto.heights.combat.ShotSystem;
import dev.ember3d.proto.heights.combat.TargetSystem;
import dev.ember3d.proto.heights.helper.GroundFollowCamera;
import dev.ember3d.proto.heights.helper.HeightHelper;
import dev.ember3d.proto.heights.helper.HeightHelpers;
import dev.ember3d.proto.heights.helper.LandingMarkerSystem;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;

/**
 * Plays the heights area (F3-075): the player with Phase 5's jumps under a top-down camera, three ways to aim
 * switched with the aim-mode action, four helpers switched with theirs; the pit is a lower floor with a ramp up.
 */
public final class HeightsScene extends Scene implements ShotListener {

    /** The area's map. */
    public static final String MAP = "map.heights";
    /** The player's prefab and the tag of their spawn point. */
    public static final String PLAYER_PREFAB = "prefab.hero";
    public static final String PLAYER_SPAWN = "player";

    private static final String AIM_MODE_ACTION = "aim-mode";
    private static final float CAMERA_PITCH = 55f;
    private static final float CAMERA_DISTANCE = 14f;
    /** Feet below this height have left the area (the pit's floor is at -4), metres. */
    private static final float FALLEN_BELOW = -8f;
    /** Seconds from a fall until the player is back. */
    private static final float RETURN_AFTER = 0.5f;
    /** Seconds between remembered safe places; the player comes back to the older of the last two. */
    private static final float SAFE_EVERY = 0.25f;
    private static final float SPAWN_CLEARANCE = 0.05f;
    /** The stick's aim line when nothing is snapped, metres. */
    private static final float AIM_LINE_LENGTH = 6f;

    private final PlayerAim aim = new PlayerAim();
    private final Vector3 safe = new Vector3();
    private final Vector3 saferBefore = new Vector3();
    private HeightHelpers helpers;
    private TopDownCamera rig;
    private GroundFollowCamera groundCamera;
    private HeightsHud hud;
    private int player = World.NONE;
    private int cross;
    private int aimLine;
    private float safeWait;
    private float returnWait;
    private int hits;
    private int misses;
    private int falls;

    @Override
    protected void enter(EngineContext context) {
        Physics physics = new Physics(world(), context.assets(), context.events());
        helpers = new HeightHelpers(world());
        hud = new HeightsHud(ui());
        int marker = marker("model.landing-ring");
        cross = marker("model.aim-cross");
        aimLine = marker("model.aim-line");
        int camera = world().create();
        rig = world().add(camera, new TopDownCamera());
        rig.pitch = CAMERA_PITCH;
        rig.distance = CAMERA_DISTANCE;
        groundCamera = new GroundFollowCamera(world(), rig, helpers, context.time());

        PhysicsCharacters characters = new PhysicsCharacters(physics);
        PlayerAimSystem aiming = new PlayerAimSystem(world(), context.input(), aim, new PointerAim(physics),
                new HeightSnap(world(), physics));
        aiming.viewYaw = rig.yaw;
        world().addSystem(aiming);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
        world().addSystem(new GroundShadowSystem(world(), characters));
        world().addSystem(new GunSystem(world(), aim, this));
        world().addSystem(new ShotSystem(world(), physics, this));
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new TargetSystem(world()));
        world().addSystem(new LandingMarkerSystem(world(), physics, helpers, marker));
        world().addSystem(groundCamera);
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));

        Level level = new LevelLoader(context.assets(), context.prefabs()).setStrict(context.config().devMode)
                .load(world(), MAP);
        context.renderer().environment().show(level.environment());
        physics.makeBodies();
        IntArray starts = level.spawnPoints(PLAYER_SPAWN, new IntArray());
        if (starts.isEmpty()) {
            hud.showProblem("The map " + MAP + " has no spawn point '" + PLAYER_SPAWN + "'");
            return;
        }
        spawnPlayer(world().get(starts.first(), Transform.class).position);
        context.renderer().materials().warmUp(world());
    }

    private int marker(String model) {
        int entity = world().create();
        world().add(entity, new Transform());
        world().add(entity, new Model(model)).visible = false;
        return entity;
    }

    private void spawnPlayer(Vector3 at) {
        player = context().prefabs().spawn(world(), PLAYER_PREFAB, at.x, at.y + SPAWN_CLEARANCE, at.z);
        rig.target = world().ref(player);
        groundCamera.restart();
        helpers.apply(player);
        safe.set(at);
        saferBefore.set(at);
        safeWait = SAFE_EVERY;
    }

    @Override
    protected void update(float delta) {
        Input input = context().input();
        if (input.justPressed(AIM_MODE_ACTION)) {
            aim.mode = aim.mode.next();
        }
        for (HeightHelper helper : HeightHelper.values()) {
            if (input.justPressed(helper.action())) {
                helpers.toggle(helper);
                helpers.apply(player);
            }
        }
        watchFalls(delta);
        showAim();
        hud.update(aim.mode, helpers, hits, misses, falls);
    }

    /** A player who left the area is taken out and put back where they stood safely a moment before. */
    private void watchFalls(float delta) {
        if (player == World.NONE) {
            if (returnWait > 0f) {
                returnWait -= delta;
                if (returnWait <= 0f) {
                    spawnPlayer(saferBefore);
                }
            }
            return;
        }
        Vector3 feet = world().get(player, Transform.class).position;
        if (feet.y < FALLEN_BELOW) {
            falls++;
            world().destroy(player);
            player = World.NONE;
            returnWait = RETURN_AFTER;
            return;
        }
        if (world().get(player, CharacterController.class).grounded) {
            safeWait -= delta;
            if (safeWait <= 0f) {
                safeWait = SAFE_EVERY;
                saferBefore.set(safe);
                safe.set(feet);
            }
        }
    }

    /** The pointer's cross where the pointer aims, or the stick's line along the shot's way. */
    private void showAim() {
        boolean active = aim.shooter != World.NONE;
        Model crossModel = world().get(cross, Model.class);
        crossModel.visible = active && aim.source == TwinStick.AimSource.MOUSE;
        if (crossModel.visible) {
            world().get(cross, Transform.class).position.set(aim.point);
        }
        Model lineModel = world().get(aimLine, Model.class);
        lineModel.visible = active && aim.source == TwinStick.AimSource.STICK && aim.aiming;
        if (lineModel.visible) {
            Transform t = world().get(aimLine, Transform.class);
            t.position.set(aim.origin);
            t.rotation.setFromCross(Vector3.Z, aim.direction);
            t.scale.z = aim.snapped != World.NONE ? aim.origin.dst(aim.point) : AIM_LINE_LENGTH;
        }
    }

    /** The aim mode in use, for tests and the screen. */
    public AimMode aimMode() {
        return aim.mode;
    }

    @Override
    public void fired(Vector3 origin) {
        context().audio().playVaried("sfx.shot", 0.08f);
    }

    @Override
    public void hit(int target, Vector3 place) {
        hits++;
        context().audio().play("sfx.hit");
    }

    @Override
    public void missed(Vector3 place) {
        misses++;
    }
}
