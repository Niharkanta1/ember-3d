package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.Bones;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.SquadMember;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.AimBody;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.combat.Recoil;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Ragdoll;
import dev.ember3d.physics.RigidBody;

/** The enemies' looks and ends: a rifle in the hand, crouching, shooting, and falling as ragdolls. */
public final class Soldiers {

    private static final String RAGDOLL = "ragdoll.kaykit";
    /** Newton-seconds of a shot's push on a falling body, and of a blast's per point of damage. */
    private static final float SHOT_PUSH = 90f;
    private static final float DAMAGE_PUSH = 2.2f;
    private static final float AIM_SECONDS = 0.25f;

    private final World world;
    private final PrefabLibrary prefabs;
    /** Put into their hands; null when their prefab has one as a child. */
    private final String gunPrefab;
    private final IntArray soldiers = new IntArray();
    private final Array<Held> held = new Array<>();
    /** The way the last hit pushed, for whoever dies of it. */
    private final Vector3 push = new Vector3();
    private int lastHit = World.NONE;

    public Soldiers(World world, PrefabLibrary prefabs, EventBus events, String gun) {
        this.world = world;
        this.prefabs = prefabs;
        gunPrefab = gun;
        events.on(Damaged.class, this::damaged);
        events.on(Died.class, d -> {
            if (soldiers.contains(d.entity()) && world.isAlive(d.entity())) {
                fall(d.entity());
            }
        });
    }

    public void add(int soldier) {
        soldiers.add(soldier);
        if (gunPrefab == null) {
            return;
        }
        int gun = prefabs.spawn(world, gunPrefab, 0f, -50f, 0f);
        Held h = new Held(world, soldier, gun);
        held.add(h);
        world.add(soldier, new PoseOverride()).source = h::follow;
    }

    /** Takes one out, with its rifle; the entity is the caller's to destroy. */
    public void leave(int soldier) {
        soldiers.removeValue(soldier);
        for (int i = 0; i < held.size; i++) {
            if (held.get(i).soldier == soldier) {
                world.destroy(held.removeIndex(i).gun);
                return;
            }
        }
    }

    /** Those that live. */
    public int alive() {
        return soldiers.size;
    }

    public boolean lives(int entity) {
        return soldiers.contains(entity);
    }

    public int get(int index) {
        return soldiers.get(index);
    }

    /** Who is shot knows from where, wherever it looks. */
    private void damaged(Damaged d) {
        if (!soldiers.contains(d.target()) || !world.isAlive(d.source()) || !world.isAlive(d.target())) {
            return;
        }
        Vector3 from = world.get(d.source(), Transform.class).position;
        push.set(world.get(d.target(), Transform.class).position).sub(from);
        push.y = 0f;
        push.nor().scl(Math.max(SHOT_PUSH, d.amount() * DAMAGE_PUSH));
        lastHit = d.target();
        Senses s = world.get(d.target(), Senses.class);
        if (s != null && !s.aware) {
            s.target = d.source();
            s.sinceSeen = 0f;
            s.lastX = from.x;
            s.lastZ = from.z;
            s.aware = true;
        }
    }

    private void fall(int soldier) {
        soldiers.removeValue(soldier);
        for (Class<?> part : new Class<?>[] {Brain.class, Walker.class, CoverUser.class, SquadMember.class,
            Senses.class, Intent.class, CharacterController.class, Crouch.class, Hurtbox.class, Weapon.class,
            Recoil.class, PoseOverride.class, AimBody.class, CapsuleBody.class}) {   // the dead stand in nobody's way
            world.remove(soldier, part);
        }
        Ragdoll r = world.add(soldier, new Ragdoll());
        r.data = RAGDOLL;
        if (lastHit == soldier) {
            r.push.set(push).add(0f, push.len() * 0.25f, 0f);
            r.pushAt.set(world.get(soldier, Transform.class).position).add(0f, 1.1f, 0f);
        }
        for (int i = 0; i < held.size; i++) {
            if (held.get(i).soldier == soldier) {
                held.removeIndex(i).drop();
                return;
            }
        }
    }

    /** Each frame, before the animations. */
    public void update(float delta) {
        for (int i = 0; i < soldiers.size; i++) {
            int e = soldiers.get(i);
            Crouch crouch = world.get(e, Crouch.class);
            if (crouch != null) {
                world.get(e, AnimationStates.class).set("crouch", crouch.crouched);
            }
            Intent in = world.get(e, Intent.class);
            CoverUser cover = world.get(e, CoverUser.class);
            boolean aims = in.firing || cover != null && cover.peeking;
            AimBody body = world.get(e, AimBody.class);
            AnimationLayer upper = world.get(e, AnimationLayer.class);
            if (body != null) {
                aim(e, body, in, aims, delta);
            } else if (upper != null) {
                upper.loop = true;
                upper.clip = aims ? in.firing ? "2H_Ranged_Shooting" : "2H_Ranged_Aiming" : null;
            }
        }
    }

    /** Turns one's back and arms to where it aims; the weapon is its child "gun". */
    private void aim(int soldier, AimBody body, Intent in, boolean aims, float delta) {
        if (body.weapon == null) {
            int gun = prefabs.child(world, soldier, "gun");
            body.weapon = gun == World.NONE ? null : world.ref(gun);
        }
        body.aim = MathUtils.clamp(body.aim + (aims ? delta : -delta) / AIM_SECONDS, 0f, 1f);
        float x = in.aimX;
        float z = in.aimZ;
        if (x * x + z * z > 0.01f) {
            body.yaw = MathUtils.atan2(x, z) * MathUtils.radiansToDegrees;
            body.pitch = MathUtils.atan2(in.aimY, (float) Math.sqrt(x * x + z * z)) * MathUtils.radiansToDegrees;
        }
    }

    /** Follows a bone of its owner: it is where the hand was drawn last. */
    private static final class Held {

        private final World world;
        final int soldier;
        private final int gun;
        private final Matrix4 bone = new Matrix4();
        private final Vector3 ahead = new Vector3();
        private int hand = -1;

        Held(World world, int soldier, int gun) {
            this.world = world;
            this.soldier = soldier;
            this.gun = gun;
        }

        boolean follow(int entity, Bones bones, float delta) {
            if (hand < 0) {
                hand = bones.find("handslot.r");
            }
            if (hand >= 0 && world.isAlive(gun)) {
                bones.world(hand, bone);
                Transform t = world.get(gun, Transform.class);
                bone.getTranslation(t.position);
                // ahead as its owner looks, not as the wrist turns: it reads better from afar
                world.get(entity, Transform.class).getForward(ahead);
                t.rotation.setFromAxis(Vector3.Y, MathUtils.atan2(ahead.x, ahead.z) * MathUtils.radiansToDegrees);
            }
            return false;
        }

        void drop() {
            if (!world.isAlive(gun)) {
                return;
            }
            Transform t = world.get(gun, Transform.class);
            if (t.position.y < -10f) {   // it was never drawn
                world.destroy(gun);
                return;
            }
            t.rotation.mul(new Quaternion(Vector3.Z, 35f));
            RigidBody body = world.add(gun, new RigidBody());
            body.type = RigidBody.Type.DYNAMIC;
            body.halfExtents.set(0.05f, 0.08f, 0.35f);
            body.mass = 3f;
            body.mask = 1;   // the level, not who walks there
        }
    }
}
