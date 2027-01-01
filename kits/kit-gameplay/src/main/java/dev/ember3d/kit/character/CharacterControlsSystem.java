package dev.ember3d.kit.character;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Turns {@link CharacterControls} into where their {@link CharacterController}s want to go (F3-064), in the
 * {@code INPUT} phase so that the fixed steps of the frame use it. With an {@code Intent} (kit.common) on the entity it
 * writes that, else the controller. It also reads the actions for {@link Jump} and for dropping (F3-065); a press is
 * kept until a fixed step has used it.
 */
@PublicApi
public final class CharacterControlsSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.character");
    /** The stick is held down from here. */
    private static final float DOWN = -0.5f;
    /** The stick is held from here. */
    private static final float HELD = 0.2f;
    /** The cosine of the 15 degrees within which the stick keeps its direction. */
    private static final float SAME_WAY = 0.966f;

    /** The one of the character in hand, or everybody's when there are no seats. */
    private Input input;
    private final PlayerInputs seats;
    /** Whether {@code input.json} has an action. */
    private final Map<String, Boolean> known = new HashMap<>();
    private final Camera camera;
    private final Vector2 axis = new Vector2();
    private final Family rigs;
    private final Family eyes;

    /** {@code camera} is usually {@code context.renderer().camera()}; null is for side views only. */
    public CharacterControlsSystem(World world, Input input, Camera camera) {
        this(world, Objects.requireNonNull(input, "input"), null, camera);
    }

    /** Several players (F3-180): each character hears its {@link CharacterControls#seat}. */
    public CharacterControlsSystem(World world, PlayerInputs seats, Camera camera) {
        this(world, seats.input(0), seats, camera);
    }

    private CharacterControlsSystem(World world, Input input, PlayerInputs seats, Camera camera) {
        super(Phase.INPUT, world.family(CharacterController.class, CharacterControls.class));
        this.input = input;
        this.seats = seats;
        this.camera = camera;
        this.rigs = world.family(FollowCamera.class);
        this.eyes = world.family(FirstPersonCamera.class);
    }

    @Override
    protected void process(int entity, float delta) {
        CharacterControls c = world().get(entity, CharacterControls.class);
        if (seats != null) {
            input = seats.input(c.seat);
        }
        CharacterController controller = world().get(entity, CharacterController.class);
        boolean busy = world().has(entity, Busy.class);
        boolean locked = c.locked || busy;
        float x = 0f;
        float z = 0f;
        if (!locked) {
            input.axis2(c.moveAxis, axis);
            float side = (float) Math.sqrt(c.sideAxis.x * c.sideAxis.x + c.sideAxis.z * c.sideAxis.z);
            if (side > 0f) {
                x = axis.x * c.sideAxis.x / side;
                z = axis.x * c.sideAxis.z / side;
            } else if (camera != null) {
                // Away from the camera on the ground; seen from straight above, what is up on the screen.
                float fx = camera.direction.x;
                float fz = camera.direction.z;
                float length = (float) Math.sqrt(fx * fx + fz * fz);
                if (length < 0.01f) {
                    fx = camera.up.x;
                    fz = camera.up.z;
                    length = (float) Math.sqrt(fx * fx + fz * fz);
                }
                if (length > 0f) {
                    fx /= length;
                    fz /= length;
                    if (keepsWay(entity, controller, fx, fz)) {
                        fx = controller.wayX;
                        fz = controller.wayZ;
                    }
                    x = fx * axis.y - fz * axis.x;
                    z = fz * axis.y + fx * axis.x;
                }
            }
        }
        Jump jump = world().get(entity, Jump.class);
        boolean can = jump != null || world().has(entity, WallMoves.class) || world().has(entity, LedgeGrab.class);
        String action = jump != null ? jump.action : "jump";
        boolean reads = can && !locked && has(entity, action, true);
        boolean pressed = reads && input.justPressed(action);
        boolean held = reads && input.pressed(action);
        boolean drops = !locked && has(entity, c.dropAction, false) && input.justPressed(c.dropAction);
        controller.stickY = locked || c.sideAxis.isZero() ? 0f : axis.y;
        if (pressed && controller.stickY < DOWN && controller.grounded) {
            pressed = false;
            drops = true;
        }
        Crouch crouch = world().get(entity, Crouch.class);
        boolean down = crouch != null && crouches(entity, c, crouch);
        FirstPersonCamera eye = eyes(entity);
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {
            intent.crouch = down;
            if (eye != null && !busy) {
                intent.faceX = MathUtils.sinDeg(eye.yaw);
                intent.faceZ = MathUtils.cosDeg(eye.yaw);
            }
            intent.moveX = x;
            intent.moveZ = z;
            intent.jump |= pressed;
            intent.jumpHeld = held;
            intent.drop |= drops;
            return;
        }
        if (eye != null && !busy) {
            controller.faceX = MathUtils.sinDeg(eye.yaw);
            controller.faceZ = MathUtils.cosDeg(eye.yaw);
        }
        controller.moveX = x;
        controller.moveZ = z;
        controller.jumpAsked |= pressed;
        controller.jumpHeld = held;
        controller.dropAsked |= drops;
    }

    /**
     * Whether a held stick goes on where it went (F3-066). A {@link FollowCamera} that swings behind the character by
     * itself would else turn its way with it, and it would walk in circles.
     */
    private boolean keepsWay(int entity, CharacterController c, float fx, float fz) {
        float length = axis.len();
        if (length < HELD) {
            c.keepsWay = false;
            return false;
        }
        float x = axis.x / length;
        float y = axis.y / length;
        if (c.keepsWay && swings(entity) && x * c.stickAtX + y * c.stickAtY >= SAME_WAY) {
            return true;
        }
        c.keepsWay = true;
        c.wayX = fx;
        c.wayZ = fz;
        c.stickAtX = x;
        c.stickAtY = y;
        return false;
    }

    private boolean crouches(int entity, CharacterControls c, Crouch crouch) {
        if (!c.locked && has(entity, crouch.action, false)) {
            crouch.asked = crouch.toggle ? crouch.asked ^ input.justPressed(crouch.action)
                    : input.pressed(crouch.action);
        }
        return crouch.asked;
    }

    /** The camera that looks through this character's eyes and turns it, or null. */
    private FirstPersonCamera eyes(int entity) {
        for (int i = 0; i < eyes.entities().size; i++) {
            FirstPersonCamera rig = world().get(eyes.entities().get(i), FirstPersonCamera.class);
            if (rig != null && rig.enabled && rig.faceTarget && rig.target != null
                    && rig.target.entity(world()) == entity) {
                return rig;
            }
        }
        return null;
    }

    private boolean swings(int entity) {
        for (int i = 0; i < rigs.entities().size; i++) {
            FollowCamera rig = world().get(rigs.entities().get(i), FollowCamera.class);
            if (rig != null && rig.enabled && rig.returning && rig.target != null
                    && rig.target.entity(world()) == entity) {
                return true;
            }
        }
        return false;
    }

    /** Whether the bindings have the action; one that is needed and missing is logged once. */
    private boolean has(int entity, String action, boolean needed) {
        if (action == null || action.isEmpty()) {
            return false;
        }
        Boolean is = known.get(action);
        if (is == null) {
            try {
                input.actionInputs(action);
                is = true;
            } catch (IllegalArgumentException e) {
                is = false;
                if (needed) {
                    String name = world().name(entity);
                    LOG.error("entity " + entity + (name == null ? "" : " (" + name + ")") + " cannot jump: "
                            + e.getMessage());
                }
            }
            known.put(action, is);
        }
        return is;
    }
}
