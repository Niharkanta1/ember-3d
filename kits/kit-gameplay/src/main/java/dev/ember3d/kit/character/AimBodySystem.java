package dev.ember3d.kit.character;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.animation.Bones;
import dev.ember3d.animation.LimbIk;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Intent;
import java.util.Objects;

/**
 * Lets characters with an {@link AimBody} look and hold their weapon where they aim (F3-161). In {@code INPUT} it says
 * where the feet face, so add it after the {@link CharacterControlsSystem}; the back and the arms are posed when the
 * model is drawn, through {@link PoseOverride#after} and {@code Limbs}, which it adds.
 */
@PublicApi
public final class AimBodySystem extends EntitySystem {

    /** The feet have stepped round when they are so near to the aim, in degrees. */
    private static final float ROUND = 4f;
    /** Wanting to go slower than this share of the speed is standing. */
    private static final float STANDS = 0.05f;
    /** The spring that brings the weapon back after a kick, per second; it does not swing past. */
    private static final float SPRING = 20f;

    private final Time time;
    private final Family rigs;
    private final Matrix4 body = new Matrix4();
    private final Matrix4 pose = new Matrix4();
    private final Matrix4 hand = new Matrix4();
    private final Vector3 at = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 v = new Vector3();
    private final Quaternion q = new Quaternion();
    private final Quaternion held = new Quaternion();
    private final Quaternion held2 = new Quaternion();

    public AimBodySystem(World world, Time time) {
        super(Phase.INPUT, world.family(AimBody.class, CharacterController.class));
        this.time = Objects.requireNonNull(time, "time");
        rigs = world.family(ShoulderCamera.class);
    }

    @Override
    protected void process(int entity, float delta) {
        AimBody b = world().get(entity, AimBody.class);
        CharacterController c = world().get(entity, CharacterController.class);
        if (b.right == null) {
            b.right = new LimbIk(b.rightArm[0], b.rightArm[1], b.rightArm[2]);
            b.left = new LimbIk(b.leftArm[0], b.leftArm[1], b.leftArm[2]);
        }
        AfterPose.install(world(), entity, b, this::pose, b.right, b.left);
        follow(entity, b);
        spring(b, delta);
        b.sideNow += MathUtils.clamp((b.side < 0 ? -1f : 1f) - b.sideNow, -8f * delta, 8f * delta);
        b.leanNow += (b.lean - b.leanNow) * (1f - (float) Math.exp(-12f * delta));
        if (b.aim < 0.5f) {
            b.stepping = false;
            return;
        }
        Intent intent = world().get(entity, Intent.class);
        float mx = intent != null ? intent.moveX : c.moveX;
        float mz = intent != null ? intent.moveZ : c.moveZ;
        float sin = MathUtils.sinDeg(b.yaw);
        float cos = MathUtils.cosDeg(b.yaw);
        float off = wrap(b.yaw - c.yaw);
        boolean goes = mx * mx + mz * mz > STANDS * STANDS;
        b.stepping = !goes && Math.abs(off) > (b.stepping ? ROUND : b.mostTurn);
        boolean faces = goes || b.stepping;
        float fx = faces ? sin : 0f;
        float fz = faces ? cos : 0f;
        if (goes) {
            float front = mx * sin + mz * cos;
            float side = mz * sin - mx * cos;
            float whole = (float) Math.sqrt(front * front + side * side);
            // round the ellipse between ahead, aside and backwards
            float along = front < 0f ? b.backwardsShare : 1f;
            float share = 1f / (float) Math.sqrt(sq(front / whole / Math.max(0.05f, along))
                    + sq(side / whole / Math.max(0.05f, b.asideShare)));
            share = MathUtils.lerp(1f, share, b.aim);
            mx *= share;
            mz *= share;
        }
        if (intent != null) {
            intent.faceX = fx;
            intent.faceZ = fz;
            intent.moveX = mx;
            intent.moveZ = mz;
        } else {
            c.faceX = fx;
            c.faceZ = fz;
            c.moveX = mx;
            c.moveZ = mz;
        }
    }

    /** A camera over its shoulder says where it aims. */
    private void follow(int entity, AimBody b) {
        for (int i = 0; i < rigs.entities().size; i++) {
            ShoulderCamera rig = world().get(rigs.entities().get(i), ShoulderCamera.class);
            if (rig != null && rig.enabled && rig.target != null && rig.target.entity(world()) == entity) {
                b.yaw = rig.yaw;
                b.pitch = rig.pitch;
                b.aim = rig.aim;
                b.side = rig.side;
                Crouch crouch = world().get(entity, Crouch.class);
                rig.lowered = crouch == null ? 0f : crouch.lowered;
                return;
            }
        }
    }

    private static void spring(AimBody b, float delta) {
        if (b.backSpeed != 0f || b.back01 != 0f) {   // critically damped, exact for any frame
            float x = b.back01;
            float speed = b.backSpeed * SPRING * (float) Math.E;
            float k = (float) Math.exp(-SPRING * delta);
            float w = speed + SPRING * x;
            b.back01 = Math.min(1.5f, (x + w * delta) * k);
            b.backSpeed = (speed - SPRING * w * delta) * k / (SPRING * (float) Math.E);
            if (b.back01 < 1e-4f && Math.abs(b.backSpeed) < 1e-4f) {
                b.back01 = 0f;
                b.backSpeed = 0f;
            }
        }
    }

    /** When it is drawn, after its clips. */
    private boolean pose(int entity, Bones bones, float delta) {
        AimBody b = world().get(entity, AimBody.class);
        if (b == null) {
            return false;
        }
        follow(entity, b);   // the camera has moved since INPUT
        float aim = MathUtils.clamp(b.aim, 0f, 1f);
        world().transforms().getInterpolatedWorldMatrix(entity, time.alpha(), body);
        body.getTranslation(at);
        float faces = MathUtils.atan2(body.val[Matrix4.M02], body.val[Matrix4.M22]) * MathUtils.radiansToDegrees;
        b.turned = MathUtils.clamp(wrap(b.yaw - faces), -b.mostTurn, b.mostTurn) * aim;
        float yaw = MathUtils.lerp(faces, faces + wrap(b.yaw - faces), aim);
        ahead.set(MathUtils.sinDeg(yaw) * MathUtils.cosDeg(b.pitch), MathUtils.sinDeg(b.pitch),
                MathUtils.cosDeg(yaw) * MathUtils.cosDeg(b.pitch));
        right.set(-MathUtils.cosDeg(yaw), 0f, MathUtils.sinDeg(yaw));
        if (aim > 0f || b.leanNow != 0f) {
            turnBack(b, bones, b.pitch * aim);
        }
        BoneAttachment on = attachment(b);
        int slot = on == null ? -1 : bones.find(on.bone);
        if (slot < 0) {
            b.right.weight = 0f;
            b.right.turnWeight = 0f;
            b.left.weight = 0f;
            b.left.turnWeight = 0f;
            return false;
        }
        held.setEulerAngles(on.turn.y, on.turn.x, on.turn.z);
        b.right.weight = b.carries ? 1f : aim;
        b.right.turnWeight = b.right.weight;
        if (b.right.weight > 0f) {
            aimWeapon(entity, b, bones, on, slot, faces, aim);
        }
        Transform weapon = world().get(b.weapon.entity(world()), Transform.class);
        b.left.of = on.bone;
        b.left.target.set(b.second).scl(weapon.scale);
        held.transform(b.left.target).add(on.offset);
        b.left.turn.set(held).mul(b.secondTurn);
        b.left.weight = MathUtils.clamp(b.grip, 0f, 1f);
        b.left.turnWeight = b.secondTurn.isIdentity() ? 0f : b.left.weight;
        return false;
    }

    private BoneAttachment attachment(AimBody b) {
        int weapon = b.weapon == null ? World.NONE : b.weapon.entity(world());
        return weapon == World.NONE || world().get(weapon, Transform.class) == null ? null
                : world().get(weapon, BoneAttachment.class);
    }

    private void turnBack(AimBody b, Bones bones, float bend) {
        int count = b.back.length;
        for (int i = 0; i < count; i++) {
            int bone = bones.find(b.back[i]);
            if (bone < 0) {
                continue;
            }
            bones.world(bone, pose).getTranslation(v);
            hand.setToTranslation(v).rotate(ahead, b.leanNow / count).rotate(right, bend / count)
                    .rotate(Vector3.Y, b.turned / count)
                    .translate(-v.x, -v.y, -v.z).mul(pose);
            bones.setWorld(bone, hand);
        }
    }

    /** Where the right hand has to be, so that the weapon in it is at the shoulder and along the aim. */
    private void aimWeapon(int entity, AimBody b, Bones bones, BoneAttachment on, int slot, float faces,
            float aim) {
        Crouch crouch = world().get(entity, Crouch.class);
        float lowered = crouch == null ? 0f : crouch.lowered;
        up.set(right).crs(ahead).nor();
        // leaning, the shoulders go to the side and a little down
        float height = b.eye.y - lowered;
        float upper = height * 0.55f;
        v.set(at).add(0f, height - upper * (1f - MathUtils.cosDeg(b.leanNow)), 0f)
                .mulAdd(right, upper * MathUtils.sinDeg(b.leanNow));
        v.mulAdd(right, b.hold.x * b.sideNow + b.eye.x).mulAdd(up, b.hold.y)
                .mulAdd(ahead, b.hold.z + b.eye.z - b.kickBack * b.back01);
        // the weapon: +Z along the aim, +Y up, so +X is to its left
        q.setFromAxes(false, -right.x, up.x, ahead.x, -right.y, up.y, ahead.y, -right.z, up.z, ahead.z);
        q.mul(held2.setFromAxis(Vector3.X, -b.kickUp * b.back01));
        int chest = b.carries && aim < 1f && b.back.length > 0 ? bones.find(b.back[b.back.length - 1]) : -1;
        if (chest >= 0) {
            float sin = MathUtils.sinDeg(faces);
            float cos = MathUtils.cosDeg(faces);
            bones.world(chest, pose).getTranslation(at);
            at.add(-cos * b.carry.x + sin * b.carry.z, b.carry.y, sin * b.carry.x + cos * b.carry.z);
            v.lerp(at, 1f - aim);
            q.slerp(held2.setEulerAngles(faces + b.carryLeft, -b.carryUp, 0f), 1f - aim);
        }
        q.mul(held2.set(held).conjugate());   // now the bone's
        float scale = (float) Math.cbrt(Math.abs(body.det3x3()));
        at.set(on.offset).scl(scale);
        q.transform(at);
        v.sub(at);
        // from the slot to the hand it is on
        int end = bones.find(b.right.end);
        if (end < 0) {
            return;
        }
        bones.world(end, hand);
        bones.world(slot, pose);
        pose.inv().mul(hand);   // the hand in the slot's space
        hand.set(v, q, up.set(scale, scale, scale)).mul(pose);
        hand.getTranslation(b.right.target);
        hand.getRotation(b.right.turn, true);
    }

    private static float sq(float x) {
        return x * x;
    }

    private static float wrap(float degrees) {
        float turned = degrees % 360f;
        return turned > 180f ? turned - 360f : turned <= -180f ? turned + 360f : turned;
    }
}
