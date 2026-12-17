package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.kit.character.CharacterBackend;
import dev.ember3d.kit.character.CharacterHit;
import dev.ember3d.kit.character.CharacterMove;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.CapsuleMove;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import java.util.Objects;

/**
 * Moves the characters of {@code kit.character} on {@code ember-physics} (F3-064): a {@code CharacterController} with a
 * {@link CapsuleBody} walks over the bodies of a {@link Physics}. Make it, and add the
 * {@code CharacterControllerSystem}, before the {@code PhysicsSystem}.
 */
@PublicApi
public final class PhysicsCharacters implements CharacterBackend {

    private static final Log LOG = Log.get("kit.physics");

    private final Physics physics;
    private final CapsuleMove met = new CapsuleMove();
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();

    public PhysicsCharacters(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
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
        if (!physics.hasCapsule(entity)) {
            return false;
        }
        physics.moveCapsule(entity, velocity, stick, delta, met);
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
