package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GroundShadow;
import java.util.Objects;

/**
 * Finds the ground below every {@link CharacterController} that has a {@link GroundShadow} (F3-073). Add it after the
 * {@link CharacterControllerSystem}, with the same backend. Bodies on the character's own mask count as ground, also
 * moving ones and one-way ones below its feet.
 */
@PublicApi
public final class GroundShadowSystem extends EntitySystem {

    /** Where the ray starts above the feet, in metres: above what the feet may sink in. */
    private static final float ABOVE = 0.05f;
    /** How far below the feet of a standing character the ground is looked for, on a slope as well. */
    private static final float STANDING = 0.5f;
    /** The edge of the shadow has ground if there is some this close to its plane, in metres: a step is no edge. */
    private static final float EDGE = 0.35f;
    /** The edge is looked for in every fourth step. */
    private static final int EVERY = 4;
    /** How fast the size follows, parts of the radius a second. */
    private static final float FOLLOWS = 8f;

    private final CharacterBackend backend;
    private final CharacterHit hit = new CharacterHit();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();
    private final Vector3 side = new Vector3();
    private int step;

    public GroundShadowSystem(World world, CharacterBackend backend) {
        super(Phase.FIXED, world.family(Transform.class, CharacterController.class, GroundShadow.class));
        this.backend = Objects.requireNonNull(backend, "backend");
    }

    @Override
    protected void begin() {
        step++;
    }

    @Override
    protected void process(int entity, float delta) {
        CharacterController c = world().get(entity, CharacterController.class);
        GroundShadow s = world().get(entity, GroundShadow.class);
        if (!c.started) {
            return;
        }
        Vector3 feet = world().get(entity, Transform.class).position;
        int mask = backend.mask(entity);
        boolean had = s.onGround;
        from.set(feet.x, feet.y + ABOVE, feet.z);
        if (c.grounded && c.groundNormal.y > 0.9999f) {
            s.place(feet, c.groundNormal);
        } else {
            to.set(feet.x, feet.y - (c.grounded ? STANDING : s.maxHeight), feet.z);
            if (backend.cast(entity, from, to, 0f, mask, hit) && hit.normal.y > 0.05f) {
                s.place(hit.point, hit.normal);
            } else if (c.grounded) {   // its middle is over the edge it stands on
                s.place(feet, Vector3.Y);
            } else {
                s.remove();
                return;
            }
        }
        if (!had) {
            s.fit = fit(entity, s, mask);
        } else if ((step + entity) % EVERY == 0) {
            float most = FOLLOWS * delta * EVERY;
            s.fit += Math.max(-most, Math.min(most, fit(entity, s, mask) - s.fit));
        }
    }

    /** The part of the radius up to which there is ground on all four sides. */
    private float fit(int entity, GroundShadow s, int mask) {
        float least = 1f;
        for (int i = 0; i < 4; i++) {
            float x = i == 0 ? 1f : i == 1 ? -1f : 0f;
            float z = i == 2 ? 1f : i == 3 ? -1f : 0f;
            side.set(x, -(s.normal.x * x + s.normal.z * z) / s.normal.y, z).nor().scl(s.radius);
            if (ground(entity, s, least, mask)) {
                continue;
            }
            float there = 0f;
            float missing = least;
            for (int j = 0; j < 4; j++) {
                float middle = (there + missing) * 0.5f;
                if (ground(entity, s, middle, mask)) {
                    there = middle;
                } else {
                    missing = middle;
                }
            }
            least = there;
        }
        return least;
    }

    private boolean ground(int entity, GroundShadow s, float part, int mask) {
        from.set(side).scl(part).add(s.point);
        to.set(from.x, from.y - EDGE, from.z);
        from.y += EDGE * 0.5f;
        return backend.cast(entity, from, to, 0f, mask, hit);
    }
}
