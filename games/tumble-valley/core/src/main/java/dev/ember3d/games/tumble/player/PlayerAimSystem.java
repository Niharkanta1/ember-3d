package dev.ember3d.games.tumble.player;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.input.TwinStick;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.physics.AimMode;
import dev.ember3d.kit.physics.HeightAim;
import java.util.Objects;

/**
 * Aims and pulls the trigger for the player, in {@code INPUT}: the aim stick or the pointer through {@link HeightAim}
 * in {@link #mode}, {@link AimMode#UNDER_POINTER_AND_SNAP} by default (F3-084), so shots go up and down to what the gun
 * can see; the player turns to the aim while aiming or firing, and the {@link Trigger} is pulled towards the point
 * while the fire action is held (the weapon system's {@code fireAt} until another is set). Moving stays with the
 * character kit's controls. Allocates nothing.
 */
public final class PlayerAimSystem extends EntitySystem {

    /** The gun over the feet, metres: at the shoulder, so it sees over a lip a little sooner. */
    public static final float GUN_HEIGHT = 1.2f;
    /** The gun ahead of the player's middle, metres. */
    private static final float GUN_AHEAD = 0.4f;
    /** Closer than this to the gun the point is pushed out along the aim, metres. */
    private static final float NEAREST = 0.5f;

    /** What firing does: shoots or throws from the gun towards the point. */
    @FunctionalInterface
    public interface Trigger {
        void fire(int shooter, Vector3 gun, Vector3 point);
    }

    /** The camera's yaw in degrees, so stick directions match the screen. */
    public float viewYaw;
    /** How the aim finds heights (F3-075's helpers, a setting). */
    public AimMode mode = AimMode.UNDER_POINTER_AND_SNAP;

    private final Input input;
    private final HeightAim heightAim;
    private final PlayerAim aim;
    private final TwinStick stick;
    private Trigger trigger;
    private final Vector2 flat = new Vector2();
    private final Ray ray = new Ray();

    public PlayerAimSystem(World world, Input input, HeightAim heightAim, WeaponSystem weapons, PlayerAim aim) {
        super(Phase.INPUT, world.family(Transform.class, CharacterController.class, CharacterControls.class));
        this.input = Objects.requireNonNull(input, "input");
        this.heightAim = Objects.requireNonNull(heightAim, "heightAim");
        this.aim = Objects.requireNonNull(aim, "aim");
        stick = new TwinStick(input, "move", "aim", "fire");
        trigger = Objects.requireNonNull(weapons, "weapons")::fireAt;
    }

    /** Sets what firing does (the game's arsenal). */
    public PlayerAimSystem setTrigger(Trigger trigger) {
        this.trigger = Objects.requireNonNull(trigger, "trigger");
        return this;
    }

    @Override
    protected void begin() {
        aim.shooter = World.NONE;
        aim.aiming = false;
        aim.firing = false;
        aim.wayX = 0f;
        aim.wayZ = 0f;
    }

    @Override
    protected void process(int player, float delta) {
        Vector3 feet = world().get(player, Transform.class).position;
        stick.viewYaw = viewYaw;
        stick.update(feet.x, feet.y + GUN_HEIGHT, feet.z);
        stick.aim(flat);
        aim.shooter = player;
        aim.source = stick.aimSource();
        aim.aiming = stick.aiming();
        aim.firing = stick.firing();
        aim.gun.set(feet.x + flat.x * GUN_AHEAD, feet.y + GUN_HEIGHT, feet.z + flat.y * GUN_AHEAD);
        boolean mouse = aim.source == TwinStick.AimSource.MOUSE;
        boolean stickAims = aim.source == TwinStick.AimSource.STICK && aim.aiming;
        Ray pointer = mouse ? input.pointerRay(ray) : null;
        if (pointer != null && !finite(pointer)) {
            pointer = null;   // a window of no size (minimised, resized) has no pointer ray
        }
        aim.target = heightAim.aim(player, aim.gun, pointer, stickAims ? flat.x : 0f, stickAims ? flat.y : 0f,
                mode, aim.point);
        float dx = aim.point.x - feet.x;
        float dz = aim.point.z - feet.z;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        if (length > 1e-3f) {
            aim.wayX = dx / length;
            aim.wayZ = dz / length;
        }
        if (aim.gun.dst2(aim.point) < NEAREST * NEAREST) {
            aim.point.set(aim.gun).add(aim.wayX * NEAREST, 0f, aim.wayZ * NEAREST);
        }
        CharacterController c = world().get(player, CharacterController.class);
        boolean faceAim = aim.aiming || aim.firing;
        c.faceX = faceAim ? aim.wayX : 0f;
        c.faceZ = faceAim ? aim.wayZ : 0f;
        if (aim.firing && !aim.gun.epsilonEquals(aim.point, 1e-4f)) {
            trigger.fire(player, aim.gun, aim.point);
        }
    }

    private static boolean finite(Ray r) {
        return Float.isFinite(r.origin.x) && Float.isFinite(r.origin.y) && Float.isFinite(r.origin.z)
                && Float.isFinite(r.direction.x) && Float.isFinite(r.direction.y) && Float.isFinite(r.direction.z);
    }
}
