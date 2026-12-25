package dev.ember3d.demo.fps;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.camera.FirstPersonCameraSystem;
import dev.ember3d.camera.ViewModel;
import dev.ember3d.camera.ViewModelSystem;
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.combat.Recoiled;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.physics.CastHit;
import dev.ember3d.render.Model;

/** What the player sees and does: the camera, the weapon before it, aiming, shooting and changing weapons. */
final class Eyes {

    /** The render layer of the weapon in hand, and its own field of view. */
    private static final int NEAR = 1;
    private static final float NEAR_VIEW = 55f;
    private static final float CHANGE_SECONDS = 0.18f;
    private static final float AIM_SECONDS = 0.14f;
    /** The help for fingers: towards whom it aims within so many degrees, by so much a second. */
    private static final float HELP_ANGLE = 4f;
    private static final float HELP_SPEED = 5f;
    private static final float[][] SIGHTS = {{0f, -0.062f, 0.34f}, {0f, -0.086f, 0.36f}, {0f, -0.125f, 0.22f}};
    private static final float[][] HIPS = {{-0.17f, -0.19f, 0.5f}, {-0.2f, -0.23f, 0.5f}, {-0.25f, -0.24f, 0.55f}};
    private static final float[][] MUZZLES = {{0f, 0.03f, 0.2f}, {0f, 0.025f, 0.62f}, {0f, 0.02f, 0.46f}};
    private static final String[] MODELS = {"model.held-pistol", "model.held-rifle", "model.held-launcher"};

    final FirstPersonCamera camera;
    private final LevelPlay play;
    private final EngineContext context;
    private final World world;
    private final ViewModelSystem views;
    private final int[] held = new int[MODELS.length];
    /** The weapon that comes when the one in hand is down, or -1. */
    private int coming = -1;
    private int shown = -1;
    private final Vector3 eye = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final Vector3 muzzle = new Vector3();
    private final Vector3 there = new Vector3();
    private final CastHit hit = new CastHit();
    /** Towards whom a finger is helped; off with a mouse and a stick. */
    boolean aimHelp = true;

    Eyes(World world, EngineContext context, LevelPlay play) {
        this.world = world;
        this.context = context;
        this.play = play;
        int e = world.create();
        camera = world.add(e, new FirstPersonCamera());
        world.add(e, new CameraShake()).maxOffset = 0.08f;
        camera.eyeHeight = 1.55f;
        camera.yaw = 0f;
        context.renderer().setNearLayer(NEAR, NEAR_VIEW);
        for (int i = 0; i < held.length; i++) {
            held[i] = world.create();
            world.add(held[i], new Transform());
            Model m = world.add(held[i], new Model(MODELS[i]));
            m.material = "material.tiles";
            m.layer = NEAR;
            m.visible = false;
            ViewModel v = world.add(held[i], new ViewModel());
            v.hip.set(-HIPS[i][0], HIPS[i][1], HIPS[i][2]);
            v.sight.set(SIGHTS[i]);
            v.muzzle.set(MUZZLES[i]);
            v.lowered = 1f;
        }
        world.addSystem(new FirstPersonCameraSystem(world, context.renderer().views().main(), context.time(),
                context.input()));
        views = new ViewModelSystem(world, context.renderer());
        world.addSystem(views);
        context.events().on(Recoiled.class, this::kicked);
    }

    /** While the level loads: the view from where the player stands already. */
    void open() {
        if (play.player != World.NONE) {
            camera.target = world.ref(play.player);
        }
    }

    void begin() {
        open();
        show(play.gun);
    }

    /** No weapon in the picture. */
    void putAway() {
        world.get(held[shown], Model.class).visible = false;
    }

    private void show(int index) {
        for (int i = 0; i < held.length; i++) {
            world.get(held[i], Model.class).visible = i == index;
        }
        shown = index;
    }

    private void kicked(Recoiled r) {
        if (r.entity() != play.player) {
            return;
        }
        camera.kick(r.up(), r.right());
        world.get(held[shown], ViewModel.class).kick();
        views.muzzle(held[shown], muzzle);
        context.particles().burst("effect.muzzle", muzzle.x, muzzle.y, muzzle.z, ahead.x, ahead.y, ahead.z);
    }

    /** Degrees that shots may go aside now. */
    float spread() {
        Gun g = play.guns[play.gun];
        return g.weapon.spread + g.recoil.spread * (g.recoil.aimed ? g.recoil.aimedShare : 1f);
    }

    /** Each frame; {@code scripted}: the pilot moves the body, and the eyes follow where it aims. */
    void update(float delta, boolean scripted) {
        ViewModel v = world.get(held[shown], ViewModel.class);
        Input input = context.input();
        Gun g = play.guns[play.gun];
        boolean aims;
        if (scripted) {
            follow(delta);
            aims = false;
        } else {
            aims = input.pressed("aim") && coming < 0 && g.ammo.reloadLeft <= 0f;
            hands(input, g);
        }
        change(delta, v);
        boolean loading = g.ammo.reloadLeft > 0f;
        float lowered = coming >= 0 || play.lost ? 1f : loading ? 0.45f : 0f;
        v.lowered = toward(v.lowered, lowered, delta / CHANGE_SECONDS);
        v.aimed = toward(v.aimed, aims ? 1f : 0f, delta / AIM_SECONDS);
        v.walking = world.get(play.player, CharacterController.class).grounded;
        camera.zoom = v.aimed;
        camera.zoomFieldOfView = g.zoom;
        g.recoil.aimed = v.aimed > 0.5f;
        g.weapon.spread = v.aimed > 0.5f ? 0.05f : play.gun == 1 ? 0.7f : 0.5f;
        camera.aim(eye, ahead);
        if (!scripted && !play.lost && coming < 0 && input.pressed("fire")) {
            shoot();
        }
        if (aimHelp && !scripted && input.touchControlsActive() && (aims || input.pressed("fire"))) {
            help(delta);
        }
    }

    private void shoot() {
        if (play.guns[play.gun].weapon.hitscan) {
            there.set(ahead).scl(100f).add(eye);
            play.weapons.fireAt(play.player, eye, there);
            return;
        }
        // from a little below the eyes to where they look
        play.physics.raycast(eye, ahead, 80f, ~0, play.player, hit);
        float far = hit.entity == World.NONE ? 80f : Math.max(3f, hit.distance);
        there.set(ahead).scl(far).add(eye);
        muzzle.set(ahead).scl(0.5f).add(eye);
        muzzle.y -= 0.12f;
        play.weapons.fireAt(play.player, muzzle, there);
    }

    private void hands(Input input, Gun g) {
        if (input.justPressed("reload") && g.ammo.canReload()) {
            g.ammo.reload = true;
        }
        if (input.justPressed("next")) {
            want((play.gun + 1) % play.guns.length);
        }
        for (int i = 0; i < play.guns.length; i++) {
            if (input.justPressed("weapon" + (i + 1))) {
                want(i);
            }
        }
    }

    void want(int index) {
        coming = index == play.gun ? -1 : index;
    }

    private void change(float delta, ViewModel v) {
        if (coming < 0 || v.lowered < 1f) {
            return;
        }
        play.take(coming);
        coming = -1;
        show(play.gun);
        world.get(held[shown], ViewModel.class).lowered = 1f;
    }

    private static float toward(float value, float to, float most) {
        return value < to ? Math.min(to, value + most) : Math.max(to, value - most);
    }

    /** Turns to where the pilot aims or walks. */
    private void follow(float delta) {
        Intent in = world.get(play.player, Intent.class);
        CharacterController body = world.get(play.player, CharacterController.class);
        float x = in.firing ? in.aimX : in.faceX != 0f || in.faceZ != 0f ? in.faceX : body.velocity.x;
        float z = in.firing ? in.aimZ : in.faceX != 0f || in.faceZ != 0f ? in.faceZ : body.velocity.z;
        float flat = (float) Math.sqrt(x * x + z * z);
        if (flat < 0.3f) {
            return;
        }
        float pitch = in.firing ? MathUtils.atan2(in.aimY, flat) * MathUtils.radiansToDegrees : 0f;
        float part = 1f - (float) Math.exp(-(in.firing ? 14f : 6f) * delta);
        turn(MathUtils.atan2(x, z) * MathUtils.radiansToDegrees, pitch, part);
    }

    private void turn(float yaw, float pitch, float part) {
        camera.yaw += wrap(yaw - camera.yaw) * part;
        camera.pitch += (pitch - camera.pitch) * part;
    }

    private static float wrap(float degrees) {
        return degrees - 360f * Math.round(degrees / 360f);
    }

    /** Pulls the view gently to the enemy that a finger aims at almost. */
    private void help(float delta) {
        float best = HELP_ANGLE;
        float yaw = 0f;
        float pitch = 0f;
        for (int i = 0; i < play.soldiers.alive(); i++) {
            int e = play.soldiers.get(i);
            there.set(play.at(e)).add(0f, 1.05f, 0f).sub(eye);
            float flat = (float) Math.sqrt(there.x * there.x + there.z * there.z);
            float off = (float) Math.toDegrees(Math.acos(MathUtils.clamp(there.dot(ahead) / there.len(), -1f, 1f)));
            if (off < best && flat < 45f && play.sees(eye, e)) {
                best = off;
                yaw = MathUtils.atan2(there.x, there.z) * MathUtils.radiansToDegrees;
                pitch = MathUtils.atan2(there.y, flat) * MathUtils.radiansToDegrees;
            }
        }
        if (best < HELP_ANGLE) {
            turn(yaw, pitch, 1f - (float) Math.exp(-HELP_SPEED * delta));
        }
    }

    /** No near layer for the next scene. */
    void end() {
        context.renderer().setNearLayer(-1, NEAR_VIEW);
    }
}
