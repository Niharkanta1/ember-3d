package dev.ember3d.demo.fpshd;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.app.EngineContext;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.camera.FirstPersonCameraSystem;
import dev.ember3d.camera.ViewModelSystem;
import dev.ember3d.camera.ViewSightSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.ShotEffects;
import dev.ember3d.demo.shooter.WeaponInHands;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.combat.MagazineEmpty;
import dev.ember3d.kit.combat.Recoiled;
import dev.ember3d.kit.combat.ReloadStep;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.DecalStyle;

/**
 * What the player sees and does (F3-165): the eyes, the weapon before them, aiming through its sight, shooting and
 * changing weapons. Shoots after the camera has moved, so that a shot goes where the sight points in this picture.
 */
final class PlayerView extends EntitySystem {

    /** The render layer of the weapon in hand, and its own field of view. */
    static final int NEAR = 1;
    private static final float NEAR_VIEW = 55f;
    private static final float WALK = 4.6f;
    private static final float WALK_AIMED = 2.4f;
    private static final float FAR = 250f;
    private static final float STEP = 2.1f;

    final FirstPersonCamera camera;
    final Loadout loadout;
    private final LevelPlay play;
    private final EngineContext context;
    private final ViewModelSystem models;
    private final ViewSightSystem sights;
    private final ShotEffects effects;
    private final DecalStyle hole = DecalStyle.ofMaterial("material.bullet_hole").setSize(0.09f).setLifetime(60f, 4f);
    private final Vector3 eye = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 muzzle = new Vector3();
    private final Vector3 there = new Vector3();
    /** The weapon that comes when the one in hand is down, or -1. */
    private int coming = -1;
    private WeaponInHands held;
    private boolean scripted;
    private float walked;
    /** A script aims. */
    boolean scriptAims;
    /** Nobody may do anything: a menu is open. */
    boolean locked;

    PlayerView(World world, EngineContext context, LevelPlay play, Loadout loadout, ShotEffects effects) {
        super(Phase.LATE, world.family(FirstPersonCamera.class));
        this.context = context;
        this.play = play;
        this.loadout = loadout;
        this.effects = effects;
        int e = world.create();
        camera = world.add(e, new FirstPersonCamera());
        world.add(e, new CameraShake()).maxOffset = 0.05f;
        camera.eyeHeight = 1.62f;
        context.renderer().setNearLayer(NEAR, NEAR_VIEW);
        world.addSystem(new FirstPersonCameraSystem(world, context.renderer().views().main(), context.time(),
                context.input()));
        models = new ViewModelSystem(world, context.renderer());
        world.addSystem(models);
        sights = new ViewSightSystem(world, context.renderer(), models);
        world.addSystem(sights);
        listen();
    }

    private void listen() {
        context.events().on(Recoiled.class, r -> {
            if (r.entity() == play.player && held != null) {
                camera.kick(r.up(), r.right());
                held.fired();
                models.muzzle(held.entity, muzzle);
                effects.flash(muzzle);
                right.set(ahead).crs(Vector3.Y).nor();
                there.set(eye).mulAdd(ahead, 0.4f).mulAdd(right, 0.12f).add(0f, -0.12f, 0f);
                effects.eject(there, right, play.at(play.player).y);
            }
        });
        context.events().on(ReloadStep.class, s -> {
            if (s.entity() != play.player || held == null) {
                return;
            }
            held.step(s);
            switch (s.step()) {
                case OUT -> at("sfx.mag-out", s.entity(), 0.7f);
                case IN -> at("sfx.mag-in", s.entity(), 0.7f);
                case BOLT -> at("sfx.bolt", s.entity(), 0.7f);
                default -> { }
            }
        });
        context.events().on(MagazineEmpty.class, m -> {
            if (m.entity() == play.player) {
                at("sfx.empty", m.entity(), 0.6f);
            }
        });
        context.events().on(AnimationEvent.class, e -> {
            if ("step".equals(e.name()) && world().isAlive(e.entity())) {
                at("sfx.step-" + MathUtils.random(1, 3), e.entity(), 0.6f);
            }
        });
        context.events().on(HitscanHit.class, this::hit);
    }

    private void at(String sound, int entity, float loud) {
        Vector3 p = play.at(entity);
        context.audio().playAt(sound, p.x, p.y + 1f, p.z, loud, MathUtils.random(0.94f, 1.06f));
    }

    /** Every shot, the soldiers' too: its light, its mark and its sound. */
    private void hit(HitscanHit h) {
        if (h.shooter() != play.player && world().isAlive(h.shooter())) {
            effects.flash(muzzle.set(h.fromX(), h.fromY(), h.fromZ()));
        }
        if (h.target() == World.NONE || !world().isAlive(h.target())) {
            return;
        }
        boolean person = play.soldiers.lives(h.target()) || h.target() == play.player;
        context.audio().playAt(person ? "sfx.hit-body" : "sfx.hit-metal", h.toX(), h.toY(), h.toZ(),
                person ? 0.8f : 0.45f, MathUtils.random(0.9f, 1.1f));
        RigidBody body = world().get(h.target(), RigidBody.class);
        if (!person && body != null && body.type == RigidBody.Type.STATIC) {
            context.renderer().decals().spawn(hole, h.toX(), h.toY(), h.toZ(), h.normalX(), h.normalY(), h.normalZ(),
                    MathUtils.random(360f));
        }
    }

    /** While the level loads: the view from where the player stands already. */
    void open() {
        if (play.player != World.NONE) {
            camera.target = world().ref(play.player);
        }
    }

    void begin(boolean script) {
        scripted = script;
        camera.lookAxis = script ? null : "look";
        open();
        show(play.gun);
    }

    /** Another sight for the rifle, while a menu is open. */
    void mount(int sight) {
        loadout.mount(sight);
        show(play.gun);
    }

    /**
     * Draws every weapon and the scope's picture, so that their shaders are made while loading; {@link #begin} hides
     * them again.
     */
    void showAll() {
        for (int i = 0; i < Loadout.SIGHTS.length; i++) {
            loadout.rifle(i).show(true);
        }
        loadout.held(Loadout.PISTOL).show(true);
        loadout.held(Loadout.MARKSMAN).show(true);
        loadout.held(Loadout.MARKSMAN).view.aimed = 1f;
        loadout.held(Loadout.MARKSMAN).view.lowered = 0f;
    }

    private void show(int index) {
        play.take(index);
        for (int i = 0; i < Loadout.SIGHTS.length; i++) {
            loadout.rifle(i).show(index == Loadout.RIFLE && i == loadout.sight());
        }
        loadout.held(Loadout.PISTOL).show(index == Loadout.PISTOL);
        loadout.held(Loadout.MARKSMAN).show(index == Loadout.MARKSMAN);
        held = loadout.held(index);
        held.view.holder = world().ref(play.player);
    }

    void want(int index) {
        coming = index == play.gun ? -1 : index;
    }

    WeaponInHands held() {
        return held;
    }

    Gun gun() {
        return play.guns[play.gun];
    }

    /** The half angle in which the next shot goes, in degrees. */
    float spread() {
        Gun g = gun();
        return g.weapon.spread + g.recoil.spread * (g.recoil.aimed ? g.recoil.aimedShare : 1f);
    }

    /** Before the camera moves: the buttons, and the weapon in the hands. Each frame. */
    void update(float delta) {
        Input input = context.input();
        CharacterController body = world().get(play.player, CharacterController.class);
        boolean mayAct = !locked && !play.lost;
        boolean aims;
        if (scripted) {
            follow(delta);
            aims = scriptAims;
        } else {
            aims = mayAct && input.pressed("aim") && coming < 0;
            if (mayAct) {
                hands(input);
            }
        }
        if (coming >= 0 && held.view.lowered >= 1f) {
            show(coming);
            coming = -1;
        }
        float fast = (float) Math.hypot(body.velocity.x, body.velocity.z);
        held.update(delta, aims, coming >= 0 || play.lost, body.grounded && fast > 0.5f);
        steps(delta, body.grounded ? fast : 0f);
        camera.zoom = held.view.aimed;
        camera.zoomFieldOfView = gun().zoom;
        if (!scripted) {
            body.speed = MathUtils.lerp(WALK, WALK_AIMED, held.view.aimed);
        }
    }

    private void steps(float delta, float fast) {
        walked += delta * fast;
        if (walked > STEP) {
            walked = 0f;
            at("sfx.step-" + MathUtils.random(1, 3), play.player, 0.3f);
        }
    }

    private void hands(Input input) {
        Gun g = gun();
        if (input.justPressed("reload") && g.ammo.canReload()) {
            g.ammo.reload = true;
        }
        if (input.justPressed("inspect")) {
            held.look();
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

    /** Turns to where the script aims or walks. */
    private void follow(float delta) {
        Intent in = world().get(play.player, Intent.class);
        if (in == null) {
            return;
        }
        CharacterController body = world().get(play.player, CharacterController.class);
        boolean faces = in.faceX != 0f || in.faceZ != 0f;
        float x = in.firing ? in.aimX : faces ? in.faceX : body.velocity.x;
        float z = in.firing ? in.aimZ : faces ? in.faceZ : body.velocity.z;
        float flat = (float) Math.sqrt(x * x + z * z);
        if (flat < 0.3f) {
            return;
        }
        float pitch = in.firing ? MathUtils.atan2(in.aimY, flat) * MathUtils.radiansToDegrees : 0f;
        float part = 1f - (float) Math.exp(-(in.firing ? 14f : 6f) * delta);
        float off = MathUtils.atan2(x, z) * MathUtils.radiansToDegrees - camera.yaw;
        camera.yaw += (off - 360f * Math.round(off / 360f)) * part;
        camera.pitch += (pitch - camera.pitch) * part;
    }

    /** After the camera and the sights: the shot. */
    @Override
    protected void process(int entity, float delta) {
        if (held == null) {
            return;
        }
        if (held.view.aimed > 0.9f) {
            models.aim(held.entity, eye, ahead);
        } else {
            camera.aim(eye, ahead);
        }
        if (scripted || locked || play.lost || coming >= 0 || !context.input().pressed("fire")) {
            return;
        }
        fire();
    }

    /** Along the sight. */
    void fire() {
        play.weapons.fireAt(play.player, eye, there.set(ahead).scl(FAR).add(eye));
    }

    /** No near layer and no scope for the next scene. */
    void leave() {
        sights.close();
        context.renderer().setNearLayer(-1, NEAR_VIEW);
    }
}
