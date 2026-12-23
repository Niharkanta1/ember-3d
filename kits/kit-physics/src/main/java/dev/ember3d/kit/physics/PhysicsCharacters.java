package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterBackend;
import dev.ember3d.kit.character.CharacterHit;
import dev.ember3d.kit.character.CharacterMove;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.CapsuleMove;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.Water;
import dev.ember3d.physics.WaterHit;
import java.util.Objects;

/**
 * Moves the characters of {@code kit.character} on {@code ember-physics} (F3-064): a {@code CharacterController} with a
 * {@link CapsuleBody} walks over the bodies of a {@link Physics}. Make it, and add the
 * {@code CharacterControllerSystem}, before the {@code PhysicsSystem}.
 */
@PublicApi
public final class PhysicsCharacters implements CharacterBackend {

    private static final Log LOG = Log.get("kit.physics");

    /** From this far above the feet down to this far below, in metres, the ground under water is looked for. */
    private static final float LOOK_UP = 0.5f;
    private static final float LOOK_DOWN = 20f;
    /** In deep water it may go this much deeper, or it could not walk out over uneven ground. */
    private static final float UNEVEN = 0.05f;
    private static final Vector3 DOWN = new Vector3(0f, -1f, 0f);

    private final Physics physics;
    private final CapsuleMove met = new CapsuleMove();
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();
    private final Vector3 from = new Vector3();
    private final WaterHit water = new WaterHit();
    private final World world;

    public PhysicsCharacters(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
        world = physics.world();
        if (physics.hasSystem()) {
            LOG.warn("The PhysicsSystem was made before PhysicsCharacters: add the CharacterControllerSystem before "
                    + "it, else characters are shown a step ahead of what they stand on");
        }
    }

    @Override
    public Class<?> marker() {
        return CapsuleBody.class;
    }

    @Override
    public boolean move(int entity, Vector3 velocity, boolean stick, float delta, CharacterMove out) {
        return move(entity, velocity, stick, delta, World.NONE, out);
    }

    @Override
    public boolean move(int entity, Vector3 velocity, boolean stick, float delta, int through, CharacterMove out) {
        if (!physics.hasCapsule(entity)) {
            return false;
        }
        physics.moveCapsule(entity, velocity, stick, delta, through, met);
        out.grounded = met.grounded;
        out.sliding = met.sliding;
        out.ground = met.ground;
        out.groundNormal.set(met.groundNormal);
        out.groundVelocity.set(met.groundVelocity);
        out.turned = met.turned;
        out.moved.set(met.moved);
        out.wall = met.wall;
        out.wallNormal.set(met.wallNormal);
        out.ceiling = met.ceiling;
        out.crushedBy = met.crushedBy;
        return true;
    }

    @Override
    public float radius(int entity) {
        return physics.capsuleRadius(entity);
    }

    @Override
    public float height(int entity) {
        return physics.capsuleHeight(entity);
    }

    @Override
    public boolean resize(int entity, float height) {
        return physics.setCapsuleHeight(entity, height);
    }

    @Override
    public float maxSlope(int entity) {
        return physics.capsuleMaxSlope(entity);
    }

    @Override
    public boolean dropThrough(int entity) {
        return physics.dropThrough(entity);
    }

    @Override
    public boolean hold(int body, Vector3 point, Vector3 local) {
        if (!physics.hasBody(body)) {
            return false;
        }
        physics.toBody(body, point, local);
        return true;
    }

    @Override
    public boolean follow(int body, Vector3 local, float delta, Vector3 out) {
        if (!physics.hasBody(body)) {
            return false;
        }
        physics.placeAhead(body, local, delta, out);
        return true;
    }

    @Override
    public float waterDepth(int entity) {
        world.transforms().getWorldPosition(entity, from);
        return physics.waterAt(from.x, from.y, from.z, water) ? water.depth : 0f;
    }

    @Override
    public boolean tooDeep(int entity, Vector3 feet) {
        float top = feet.y + LOOK_UP;
        if (!physics.waterOver(feet.x, feet.y - LOOK_DOWN, top, feet.z, water)) {
            return false;
        }
        Water there = world.get(water.water, Water.class);
        if (there == null || water.level - feet.y + LOOK_DOWN <= there.deep) {
            return false;
        }
        float level = water.level;
        float deep = there.deep;
        from.set(feet.x, top, feet.z);
        float ground = physics.raycast(from, DOWN, LOOK_UP + LOOK_DOWN, mask(entity), entity, hit) ? hit.point.y
                : feet.y - LOOK_DOWN;
        float now = level - feet.y;
        return level - ground > (now > deep ? now + UNEVEN : deep);
    }

    @Override
    public int mask(int entity) {
        return physics.capsuleMask(entity);
    }

    @Override
    public boolean fits(int entity, Vector3 feet) {
        return physics.capsuleFits(entity, feet);
    }

    @Override
    public boolean cast(int entity, Vector3 from, Vector3 to, float radius, int mask, CharacterHit out) {
        way.set(to).sub(from);
        float length = way.len();
        boolean found = radius > 0f ? physics.sphereCast(from, radius, way, length, mask, entity, hit)
                : physics.raycast(from, way, length, mask, entity, hit);
        if (found) {
            out.entity = hit.entity;
            out.distance = hit.distance;
            out.point.set(hit.point);
            out.normal.set(hit.normal);
        }
        return found;
    }
}
