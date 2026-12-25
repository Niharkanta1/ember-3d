package dev.ember3d.demo.tps;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.app.EngineContext;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.core.Phase;
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.ShotEffects;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.character.AimBody;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.combat.MagazineEmpty;
import dev.ember3d.kit.combat.Recoiled;
import dev.ember3d.kit.combat.ReloadStep;
import dev.ember3d.kit.combat.ShoulderAim;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.cover.CoverMover;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Model;

/**
 * The player's body, weapons and camera (F3-164). Turns the buttons into aiming, firing, throwing and changing weapons;
 * walking and cover are the kit's systems. Runs after the camera, so that a shot goes where the cross is now.
 */
final class Hero extends EntitySystem {

    private static final String[] WEAPONS = {"rifle", "pistol", "marksman"};
    private static final float AIM_SECONDS = 0.16f;
    private static final float CHANGE_SECONDS = 0.45f;
    private static final float WALK = 2.6f;
    private static final float RUN = 5.6f;
    private static final float AIMED = 2.2f;
    /** Before the first weapon's own: what the shots spread when fired from the hip, degrees. */
    private static final float HIP = 2.4f;

    final ShoulderCamera rig;
    final CameraShake shake;
    final ShoulderAim aim;
    CoverMover mover;
    private final EngineContext context;
    private final DockPlay play;
    private final PerspectiveCamera camera;
    private final ShotEffects effects;
    private final DecalStyle hole = DecalStyle.ofMaterial("material.bullet_hole").setSize(0.09f).setLifetime(60f, 4f);
    private final Vector3 chest = new Vector3();
    private final Vector3 muzzle = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 fired = new Vector3();
    private final int[] models = new int[WEAPONS.length];
    private AimBody body;
    private float changing;
    private int coming = -1;
    private boolean scripted;
    private float baseSpread;
    /** Degrees of the view when nothing is aimed at; the player's setting. */
    float view = 60f;
    /** Nobody may do anything: a menu is open. */
    boolean locked;

    Hero(World world, EngineContext context, DockPlay play, ShotEffects effects) {
        super(Phase.LATE, world.family(CoverMover.class));
        this.context = context;
        this.play = play;
        this.effects = effects;
        camera = context.renderer().camera();
        aim = new ShoulderAim(new PhysicsShots(play.level.physics));
        int eye = world.create();
        rig = world.add(eye, new ShoulderCamera());
        shake = world.add(eye, new CameraShake());
        rig.probeMask = 1;            // the level: no soldier pushes the camera
        rig.lookSpeed = 150f;
        listen();
    }

    /** The level is ready. */
    void begin(boolean script) {
        scripted = script;
        int e = play.level.player;
        rig.target = world().ref(e);
        rig.yaw = world().get(e, Transform.class).rotation.getYaw();
        rig.lookAxis = script ? null : "look";
        body = world().get(e, AimBody.class);
        mover = world().add(e, new CoverMover());
        mover.vaultAction = "vault";
        for (int i = 0; i < WEAPONS.length; i++) {
            models[i] = context.prefabs().child(world(), e, WEAPONS[i]);
        }
        if (!script) {
            CharacterControls c = world().add(e, new CharacterControls());
            c.dropAction = null;
        }
        show(play.level.gun);
    }

    private void listen() {
        context.events().on(Recoiled.class, r -> {
            if (r.entity() == play.level.player && !scripted) {
                rig.kick(r.up(), r.right());
            }
        });
        context.events().on(HitscanHit.class, this::hit);
        context.events().on(ReloadStep.class, s -> {
            if (s.entity() == play.level.player) {
                switch (s.step()) {
                    case OUT -> at("sfx.mag-out", s.entity(), 0.7f);
                    case IN -> at("sfx.mag-in", s.entity(), 0.7f);
                    case BOLT -> at("sfx.bolt", s.entity(), 0.7f);
                    default -> { }
                }
            }
        });
        context.events().on(MagazineEmpty.class, m -> {
            if (m.entity() == play.level.player) {
                at("sfx.empty", m.entity(), 0.6f);
            }
        });
        context.events().on(AnimationEvent.class, e -> {
            if ("step".equals(e.name()) && world().isAlive(e.entity())) {
                at("sfx.step-" + MathUtils.random(1, 3), e.entity(), e.entity() == play.level.player ? 0.35f : 0.6f);
            }
        });
    }

    private void at(String sound, int entity, float loud) {
        Vector3 p = play.level.at(entity);
        context.audio().playAt(sound, p.x, p.y + 1f, p.z, loud, MathUtils.random(0.94f, 1.06f));
    }

    /** Every shot, the soldiers' too: its light, its mark and its sound. */
    private void hit(HitscanHit h) {
        fired.set(h.toX() - h.fromX(), h.toY() - h.fromY(), h.toZ() - h.fromZ());
        if (h.shooter() == play.level.player || world().isAlive(h.shooter())) {
            muzzle.set(h.fromX(), h.fromY(), h.fromZ());
            effects.flash(muzzle);
        }
        if (h.shooter() == play.level.player && context.particles() != null) {
            right.set(-fired.z, 0f, fired.x).nor().scl(-1f);
            chest.set(muzzle).mulAdd(fired.nor(), -0.35f);
            effects.eject(chest, right, play.level.at(h.shooter()).y);
        }
        if (h.target() == World.NONE || !world().isAlive(h.target())) {
            return;
        }
        boolean person = play.level.soldiers.lives(h.target()) || h.target() == play.level.player;
        String sound = person ? "sfx.hit-body" : "sfx.hit-metal";
        context.audio().playAt(sound, h.toX(), h.toY(), h.toZ(), person ? 0.8f : 0.45f, MathUtils.random(0.9f, 1.1f));
        if (!person && still(h.target())) {
            context.renderer().decals().spawn(hole, h.toX(), h.toY(), h.toZ(), h.normalX(), h.normalY(), h.normalZ(),
                    MathUtils.random(360f));
        }
    }

    private boolean still(int entity) {
        RigidBody b = world().get(entity, RigidBody.class);
        return b != null && b.type == RigidBody.Type.STATIC;
    }

    Gun gun() {
        return play.level.guns[play.level.gun];
    }

    /** The half angle in which the next shot goes, in degrees. */
    float spread() {
        return gun().weapon.spread + gun().recoil.spread;
    }

    private void show(int index) {
        for (int i = 0; i < models.length; i++) {
            world().get(models[i], Model.class).visible = i == index;
        }
        body.weapon = world().ref(models[index]);
        body.grip = index == 1 ? 0f : 1f;
        baseSpread = play.level.guns[index].weapon.spread;
        play.level.take(index);
    }

    /** Draws the body and the weapons so much, from 0 to 1. */
    void fade(float shown) {
        world().get(play.level.player, Model.class).shown = shown;
        for (int m : models) {
            world().get(m, Model.class).shown = shown;
        }
    }

    void want(int index) {
        if (index != play.level.gun && coming < 0) {
            coming = index;
            changing = CHANGE_SECONDS;
        }
    }

    /** Before the walking: what the buttons say of speed and crouching. Each frame. */
    void update(float delta) {
        CharacterController c = world().get(play.level.player, CharacterController.class);
        Crouch crouch = world().get(play.level.player, Crouch.class);
        world().get(play.level.player, AnimationStates.class).set("crouch", crouch.crouched);
        rig.fieldOfView = view;
        rig.aimFieldOfView = gun().zoom * view / 60f;
        if (coming >= 0) {
            changing -= delta;
            if (changing < CHANGE_SECONDS / 2f) {
                show(coming);
                coming = -1;
            }
        }
        if (scripted) {
            script(delta);
            return;
        }
        Input input = context.input();
        CharacterControls controls = world().get(play.level.player, CharacterControls.class);
        controls.locked = locked || play.level.lost || play.level.won;
        if (controls.locked) {
            rig.aim = Math.max(0f, rig.aim - delta / AIM_SECONDS);
            mover.aiming = false;
            return;
        }
        Gun g = gun();
        boolean reloading = g.ammo.reloadLeft > 0f;
        boolean running = input.pressed("run") && !input.pressed("aim");
        boolean aims = input.pressed("aim") && coming < 0 && !busy();
        rig.aim = MathUtils.clamp(rig.aim + (aims ? delta : -delta) / AIM_SECONDS, 0f, 1f);
        c.speed = aims ? AIMED : running ? RUN : WALK * 1.35f;
        mover.aiming = aims;
        g.recoil.aimed = rig.aim > 0.5f;
        g.weapon.spread = MathUtils.lerp(HIP, Math.min(baseSpread, 0.35f), rig.aim);
        if (input.justPressed("shoulder")) {
            rig.side = -rig.side;
        }
        if (input.justPressed("reload") && g.ammo.canReload() && !reloading) {
            g.ammo.reload = true;
        }
        if (input.justPressed("next")) {
            want((play.level.gun + 1) % WEAPONS.length);
        }
        for (int i = 0; i < WEAPONS.length; i++) {
            if (input.justPressed("weapon" + (i + 1))) {
                want(i);
            }
        }
        if (input.justPressed("grenade") && play.grenadesLeft > 0) {
            play.grenadesLeft--;
            play.grenades.throwAlong(play.level.player, camera.direction);
        }
    }

    private boolean busy() {
        return mover.state() == CoverMover.State.RUNNING || mover.state() == CoverMover.State.VAULTING;
    }

    /** A script plays through its {@link Intent}; the body and the camera follow what it does. */
    private void script(float delta) {
        Intent in = world().get(play.level.player, Intent.class);
        CoverUser u = world().get(play.level.player, CoverUser.class);
        if (in == null) {
            return;
        }
        boolean aims = in.firing || u != null && u.peeking;
        float x = aims ? in.aimX : in.moveX;
        float z = aims ? in.aimZ : in.moveZ;
        rig.aim = MathUtils.clamp(rig.aim + (aims ? delta : -delta) / 0.3f, 0f, 1f);
        if (x * x + z * z > 0.01f) {
            float yaw = MathUtils.atan2(x, z) * MathUtils.radiansToDegrees;
            float off = yaw - rig.yaw;
            off -= 360f * Math.round(off / 360f);
            rig.yaw += off * Math.min(1f, delta * (aims ? 9f : 2.5f));
            float up = aims ? MathUtils.atan2(in.aimY, (float) Math.sqrt(x * x + z * z)) * MathUtils.radiansToDegrees : -4f;
            rig.pitch += (up - rig.pitch) * Math.min(1f, delta * 5f);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        if (body == null || entity != play.level.player) {
            return;
        }
        Transform t = world().get(entity, Transform.class);
        Crouch crouch = world().get(entity, Crouch.class);
        boolean low = crouch.lowered > 0.5f;
        right.set(camera.direction).crs(Vector3.Y).nor();
        chest.set(t.position).add(0f, low ? 0.95f : 1.36f, 0f);
        if (mover.edge() != null && mover.state() == CoverMover.State.LEANING && !low) {
            chest.mulAdd(right, rig.side * 0.3f * mover.out());
        }
        muzzle.set(chest).mulAdd(right, 0.2f * rig.side).mulAdd(camera.direction, 0.6f);
        aim.update(rig, entity, chest, muzzle, gun().weapon.mask);
        if (scripted || locked || play.level.lost || play.level.won || coming >= 0 || busy()
                || !context.input().pressed("fire")) {
            mover.blind = false;
            return;
        }
        if (!mover.covered() || mover.state() == CoverMover.State.LEANING) {
            if (rig.aim < 0.5f) {
                body.yaw = rig.yaw;   // from the hip: it turns to where it shoots
                body.aim = 1f;
            }
            if (mover.mayFire(aim)) {
                play.level.weapons.fireAt(entity, aim.gun, aim.point);
            }
        } else {
            mover.blind = true;       // round the corner without looking
            if (mover.blindGun(aim.gun)) {
                gun().weapon.spread = 7f;
                play.level.weapons.fireAt(entity, aim.gun, aim.point);
            }
        }
    }
}
