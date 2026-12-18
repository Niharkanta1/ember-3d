package dev.ember3d.proto.heights.aim;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.input.TwinStick;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.proto.heights.component.Target;
import java.util.Objects;

/**
 * Reads the aim stick and the pointer in {@code INPUT} and writes {@link PlayerAim} by its {@link AimMode}; turns the
 * player to the aim while aiming or firing. In every mode, a target in sight near the way of aiming is aimed at on its
 * own height, so shots go up and down wherever the gun can see. Moving stays with the character kit's controls.
 */
public final class PlayerAimSystem extends EntitySystem {

    /** The gun above the feet, in metres: at the shoulder, so it sees over a lip a little sooner. */
    public static final float GUN_HEIGHT = 1.2f;
    /** The gun ahead of the player's middle, in metres. */
    private static final float GUN_AHEAD = 0.4f;
    /** Today's stick snapping on the ground (TwinStickControl's defaults). */
    private static final float FLAT_SNAP_CONE = 30f;
    private static final float FLAT_SNAP_RANGE = 12f;
    private static final float FLAT_SNAP_STRENGTH = 0.5f;
    /** Aiming up and down: a target in sight this near the way of aiming is aimed at on its height. */
    private static final float HEIGHT_CONE = 12f;
    private static final float HEIGHT_RANGE = 20f;

    /** The camera's yaw in degrees, so stick directions match the screen. */
    public float viewYaw;

    private final Input input;
    private final PlayerAim aim;
    private final PointerAim pointerAim;
    private final HeightSnap heightSnap;
    private final Family targets;
    private final TwinStick stick;
    private final FloatArray targetsXz = new FloatArray();
    private final Vector2 flat = new Vector2();
    private final Vector3 point = new Vector3();
    private final Ray ray = new Ray();

    public PlayerAimSystem(World world, Input input, PlayerAim aim, PointerAim pointerAim, HeightSnap heightSnap) {
        super(Phase.INPUT, world.family(Transform.class, CharacterController.class, CharacterControls.class));
        this.input = Objects.requireNonNull(input, "input");
        this.aim = Objects.requireNonNull(aim, "aim");
        this.pointerAim = Objects.requireNonNull(pointerAim, "pointerAim");
        this.heightSnap = Objects.requireNonNull(heightSnap, "heightSnap");
        this.targets = world.family(Transform.class, Target.class);
        this.stick = new TwinStick(input, "move", "aim", "fire");
    }

    @Override
    protected void begin() {
        aim.shooter = World.NONE;
        aim.aiming = false;
        aim.firing = false;
    }

    @Override
    protected void process(int player, float delta) {
        Vector3 feet = world().get(player, Transform.class).position;
        float gunY = feet.y + GUN_HEIGHT;
        stick.viewYaw = viewYaw;
        stick.update(feet.x, gunY, feet.z);
        aim.source = stick.aimSource();
        boolean stickAims = aim.source == TwinStick.AimSource.STICK && stick.aiming();
        if (stickAims && aim.mode != AimMode.UNDER_POINTER_AND_SNAP) {
            stick.snapAim(groundTargets(), targetsXz.size / 2, FLAT_SNAP_CONE, FLAT_SNAP_RANGE, FLAT_SNAP_STRENGTH);
        }
        stick.aim(flat);
        aim.shooter = player;
        aim.aiming = stick.aiming();
        aim.firing = stick.firing();
        aim.snapped = World.NONE;
        aim.origin.set(feet.x + flat.x * GUN_AHEAD, gunY, feet.z + flat.y * GUN_AHEAD);
        aim.direction.set(flat.x, 0f, flat.y);
        stick.aimPoint(aim.point);

        if (aim.source == TwinStick.AimSource.MOUSE) {
            int under = pointerAim.find(input.pointerRay(ray), player, point);
            boolean onTarget = under != World.NONE && world().get(under, Target.class) != null;
            if (aim.mode == AimMode.LEVEL && !onTarget) {
                under = World.NONE;   // today's aim on the plane, unless the pointer is on a target
            }
            if (onTarget) {
                // The camera's ray meets a target on the top of its head, which a lower gun only grazes: aim at the
                // part of it the gun can see.
                if (!heightSnap.visiblePoint(aim.origin, under, player, point)) {
                    point.set(world().get(under, Transform.class).position).add(0f, HeightSnap.CHEST, 0f);
                }
                aim.snapped = under;
            }
            if (under != World.NONE) {
                aim.point.set(point);
                turnTo(feet, point);
            }
        } else if (aim.mode == AimMode.UNDER_POINTER_AND_SNAP && stickAims) {
            aim.snapped = heightSnap.find(aim.origin, flat.x, flat.y, player, point);
            if (aim.snapped != World.NONE) {
                aim.point.set(point);
                turnTo(feet, point);
            }
        }
        if (aim.snapped == World.NONE && (aim.aiming || aim.firing)) {
            // In every mode: a target in sight near the way of aiming is aimed at on its own height, up or down.
            aim.snapped = heightSnap.find(aim.origin, flat.x, flat.y, HEIGHT_CONE, HEIGHT_RANGE, player, point);
            if (aim.snapped != World.NONE) {
                aim.point.set(point);
                turnTo(feet, point);
            }
        }

        CharacterController c = world().get(player, CharacterController.class);
        boolean faceAim = aim.aiming || aim.firing;
        c.faceX = faceAim ? flat.x : 0f;
        c.faceZ = faceAim ? flat.y : 0f;
    }

    /** Aims from the gun at {@code target}, which is now the aimed point; the player turns towards it. */
    private void turnTo(Vector3 feet, Vector3 target) {
        float dx = target.x - feet.x;
        float dz = target.z - feet.z;
        if (dx * dx + dz * dz > 1e-4f) {
            flat.set(dx, dz).nor();
            aim.origin.set(feet.x + flat.x * GUN_AHEAD, aim.origin.y, feet.z + flat.y * GUN_AHEAD);
        }
        aim.direction.set(target).sub(aim.origin);
        if (aim.direction.isZero(1e-4f)) {
            aim.direction.set(flat.x, 0f, flat.y);
        }
        aim.direction.nor();
    }

    /** Standing targets as x, z pairs, for today's snapping on the ground. */
    private float[] groundTargets() {
        targetsXz.clear();
        IntArray all = targets.entities();
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            if (world().get(entity, Target.class).standing()) {
                Vector3 p = world().get(entity, Transform.class).position;
                targetsXz.add(p.x, p.z);
            }
        }
        return targetsXz.items;
    }
}
