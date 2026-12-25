package dev.ember3d.kit.character;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.Bones;
import dev.ember3d.animation.LimbIk;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Finds the ground under the feet of characters with a {@link FootIk} and puts them on it, when the model is drawn
 * (F3-161). It asks the {@link CharacterBackend} two rays a character and frame, only for models that are seen.
 */
@PublicApi
public final class FootIkSystem extends EntitySystem {

    /** Slower than this, in m/s, it stands. */
    private static final float STANDS = 0.15f;
    /** After so many seconds of standing the clips have come to rest, and the feet stay. */
    private static final float SETTLED = 0.35f;
    /** Turning by more than so many degrees takes the feet along. */
    private static final float TURNS = 2f;
    /** Ground steeper than this, as the height of its normal, does not tilt a foot. */
    private static final float STEEP = 0.6f;

    private final Time time;
    private final CharacterBackend backend;
    private final CharacterHit hit = new CharacterHit();
    private final Matrix4 body = new Matrix4();
    private final Matrix4 pose = new Matrix4();
    private final Vector3 at = new Vector3();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();
    private final Vector3 under = new Vector3();
    private final Quaternion tilt = new Quaternion();
    private final Quaternion turn = new Quaternion();

    public FootIkSystem(World world, Time time, CharacterBackend backend) {
        super(Phase.UPDATE, world.family(FootIk.class, CharacterController.class));
        this.time = Objects.requireNonNull(time, "time");
        this.backend = Objects.requireNonNull(backend, "backend");
    }

    @Override
    protected void process(int entity, float delta) {
        FootIk f = world().get(entity, FootIk.class);
        if (f.right.leg == null) {
            f.right.leg = new LimbIk(f.rightLeg[0], f.rightLeg[1], f.rightLeg[2]);
            f.left.leg = new LimbIk(f.leftLeg[0], f.leftLeg[1], f.leftLeg[2]);
        }
        AfterPose.install(world(), entity, f, this::pose, f.right.leg, f.left.leg);
    }

    private boolean pose(int entity, Bones bones, float delta) {
        FootIk f = world().get(entity, FootIk.class);
        CharacterController c = world().get(entity, CharacterController.class);
        if (f == null || c == null) {
            return false;
        }
        world().transforms().getInterpolatedWorldMatrix(entity, time.alpha(), body);
        body.getTranslation(at);
        float speed = (float) Math.sqrt(c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z);
        boolean stands = c.grounded && speed < STANDS;
        float turned = Math.abs((c.yaw - f.yaw) % 360f);
        if (!stands || Math.min(turned, 360f - turned) > TURNS) {
            f.stands = 0f;
            f.yaw = c.yaw;
            f.right.kept = false;
            f.left.kept = false;
        } else {
            f.stands += delta;
        }
        float weight = c.grounded ? MathUtils.clamp(f.weight, 0f, 1f) : 0f;
        ground(entity, f, f.right, bones, weight, delta);
        ground(entity, f, f.left, bones, weight, delta);
        // the hips go down for the lower foot, not up for the higher one
        float down = Math.min(0f, Math.min(f.right.higher, f.left.higher));
        int hips = f.hips == null ? -1 : bones.find(f.hips);
        if (hips >= 0 && down < -1e-4f) {
            bones.world(hips, pose);
            pose.val[Matrix4.M13] += down;
            bones.setWorld(hips, pose);
        }
        return false;
    }

    private void ground(int entity, FootIk f, FootIk.Foot foot, Bones bones, float weight, float delta) {
        LimbIk leg = foot.leg;
        int bone = bones.find(leg.end);
        if (bone < 0) {
            return;
        }
        bones.world(bone, pose).getTranslation(leg.target);
        pose.getRotation(leg.turn, true);
        if (f.stands > SETTLED) {
            if (!foot.kept) {
                foot.kept = true;
                foot.keeps.set(leg.target).sub(at);
            }
            leg.target.x = at.x + foot.keeps.x;
            leg.target.z = at.z + foot.keeps.z;
        }
        float higher = 0f;
        to.set(Vector3.Y);
        if (weight > 0f) {
            from.set(leg.target.x, at.y + f.most, leg.target.z);
            under.set(from.x, at.y - f.most, from.z);
            if (backend.cast(entity, from, under, 0f, backend.mask(entity), hit)) {
                higher = MathUtils.clamp(hit.point.y - at.y, -f.most, f.most);
                if (hit.normal.y > STEEP) {
                    to.set(hit.normal);
                }
            }
        }
        float ease = f.follow > 0f ? 1f - (float) Math.exp(-f.follow * delta) : 1f;
        foot.higher += (higher * weight - foot.higher) * ease;
        foot.normal.lerp(to, ease).nor();
        leg.target.y += foot.higher;
        tilt.setFromCross(Vector3.Y, foot.normal);
        leg.turn.set(turn.set(tilt).mul(leg.turn));
        leg.weight = 1f;
        leg.turnWeight = 1f;
    }
}
