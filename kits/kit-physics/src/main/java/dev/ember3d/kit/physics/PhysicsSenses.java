package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.SenseQueries;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Team;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import java.util.Objects;

/**
 * Lets the enemies of {@code kit.ai} see over heights through {@code ember-physics} (F3-085): a ray to the target's
 * chest, then one to its head, so the lip of a ledge hides who stands behind it. Ground, walls and props block sight;
 * characters and whatever has a {@link Team} do not.
 *
 * <pre>{@code
 * SenseQueries senses = new PhysicsSenses(physics);
 * world().addSystem(new PerceptionSystem(world(), senses, context.events()));
 * world().addSystem(new SwarmSystem(world(), senses, grid, ground::heightAt));
 * }</pre>
 */
@PublicApi
public final class PhysicsSenses implements SenseQueries {

    /** Actors in the way are looked past at most this many times per ray. */
    private static final int MAX_SKIPS = 8;
    /** Chest and head as parts of a character's height, in the order they are tried. */
    private static final float[] PARTS = {0.7f, 0.88f};
    /** The height of a target without a capsule, in metres. */
    private static final float HEIGHT = 1.7f;

    private final Physics physics;
    private final World world;
    private final CastHit hit = new CastHit();
    private final IntArray past = new IntArray();
    private final Vector3 feet = new Vector3();
    private final Vector3 way = new Vector3();

    public PhysicsSenses(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
        world = physics.world();
    }

    @Override
    public boolean sees(int looker, Vector3 eye, int target, int mask) {
        world.transforms().getWorldPosition(target, feet);
        float height = physics.hasCapsule(target) ? physics.capsuleHeight(target) : HEIGHT;
        for (float share : PARTS) {
            way.set(feet).add(0f, height * share, 0f).sub(eye);
            if (reaches(looker, eye, target, mask)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean clear(Vector3 from, Vector3 to, int mask) {
        way.set(to).sub(from);
        return way.isZero() || reaches(World.NONE, from, World.NONE, mask);
    }

    private boolean reaches(int looker, Vector3 eye, int target, int mask) {
        float length = way.len();
        if (!physics.raycast(eye, way, length, mask, looker, hit) || target != World.NONE && hit.entity == target) {
            return true;
        }
        past.clear();
        past.add(looker);
        for (int skip = 0; skip < MAX_SKIPS && isActor(hit.entity); skip++) {
            past.add(hit.entity);
            if (!physics.raycast(eye, way, length, mask, past, hit) || target != World.NONE && hit.entity == target) {
                return true;
            }
        }
        return false;
    }

    private boolean isActor(int entity) {
        return physics.hasCapsule(entity) || world.has(entity, Team.class);
    }

    @Override
    public boolean canMove(int entity) {
        return world.has(entity, CharacterController.class);
    }
}
