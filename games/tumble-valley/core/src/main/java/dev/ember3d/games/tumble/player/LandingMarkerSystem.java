package dev.ember3d.games.tumble.player;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * A ring where a jump or fall will end (F3-075's helper, kept for the game), in {@code UPDATE}: the flight is followed
 * with the character's speed and gravity (stronger on the way down, as {@link Jump#fallGravity}) until a ray meets
 * ground. Allocates nothing.
 */
public final class LandingMarkerSystem extends EntitySystem {

    /** The length of one step of the followed flight, seconds. */
    private static final float STEP = 1f / 30f;
    /** The longest flight followed, seconds. */
    private static final float LONGEST = 3f;
    /** Ground is no steeper than this: the y of its normal. */
    private static final float GROUND_NORMAL_Y = 0.5f;
    private static final float ABOVE_GROUND = 0.03f;

    private final Physics physics;
    private final int marker;
    private final int mask;
    private final CastHit hit = new CastHit();
    private final Vector3 place = new Vector3();
    private final Vector3 speed = new Vector3();
    private final Vector3 way = new Vector3();

    /**
     * {@code marker} is an entity with a {@link Transform} and a {@link Model}, shown only while a jump lasts;
     * {@code mask} the layers the ray meets.
     */
    public LandingMarkerSystem(World world, Physics physics, int marker, int mask) {
        super(Phase.UPDATE, world.family(Transform.class, CharacterController.class, Jump.class));
        this.physics = Objects.requireNonNull(physics, "physics");
        this.marker = marker;
        this.mask = mask;
    }

    @Override
    protected void begin() {
        world().get(marker, Model.class).visible = false;
    }

    @Override
    protected void process(int player, float delta) {
        CharacterController c = world().get(player, CharacterController.class);
        if (c.grounded) {
            return;
        }
        Jump jump = world().get(player, Jump.class);
        if (landing(world().get(player, Transform.class).position, c, jump.fallGravity, player)) {
            Transform t = world().get(marker, Transform.class);
            t.position.set(hit.point).mulAdd(hit.normal, ABOVE_GROUND);
            t.rotation.setFromCross(Vector3.Y, hit.normal);
            world().get(marker, Model.class).visible = true;
        }
    }

    /** Follows the flight from {@code feet}; true with the ground in {@link #hit}. */
    private boolean landing(Vector3 feet, CharacterController c, float fallGravity, int player) {
        place.set(feet);
        speed.set(c.velocity).add(c.platformVelocity);
        for (float time = 0f; time < LONGEST; time += STEP) {
            float gravity = speed.y < 0f ? c.gravity * fallGravity : c.gravity;
            speed.y = Math.max(speed.y - gravity * STEP, -c.maxFall);
            way.set(speed).scl(STEP);
            float length = way.len();
            if (length > 1e-5f) {
                way.scl(1f / length);
                if (physics.raycast(place, way, length, mask, player, hit) && hit.normal.y >= GROUND_NORMAL_Y) {
                    return true;
                }
                place.mulAdd(way, length);
            }
        }
        return false;
    }
}
