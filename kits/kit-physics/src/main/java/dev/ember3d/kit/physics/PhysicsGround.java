package dev.ember3d.kit.physics;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.GroundCollision;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.Objects;

/**
 * The collision of generated ground on {@code ember-physics} (F3-078): static height fields (F3-076) of 33 x 33 samples,
 * a quarter of a plan cell (16 m) each, one made a step: Jolt takes milliseconds on the phone to make a whole cell's
 * field. Each body keeps its own copy of its heights.
 */
@PublicApi
public final class PhysicsGround implements GroundCollision {

    /** Samples per side of one piece's height field. */
    public static final int SAMPLES = Math.round(GroundRule.CELL_SIZE / 2f / GroundRule.SAMPLE_SPACING) + 1;
    /** The side of one piece, in metres. */
    public static final float PIECE_SIZE = GroundRule.CELL_SIZE / 2f;

    private final Physics physics;
    private float friction = 0.8f;

    public PhysicsGround(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
    }

    /** The ground's friction (0.8 by default). */
    public PhysicsGround setFriction(float friction) {
        this.friction = friction;
        return this;
    }

    @Override
    public int pieces(AreaGround ground) {
        return columns(ground) * ((ground.samplesZ() - 1) / (SAMPLES - 1));
    }

    @Override
    public void create(World world, AreaGround ground, int piece, IntArray out) {
        int px = piece % columns(ground);
        int pz = piece / columns(ground);
        float[] heights = new float[SAMPLES * SAMPLES];
        ground.copyHeights(px * (SAMPLES - 1), pz * (SAMPLES - 1), SAMPLES, heights);
        int e = world.create();
        world.add(e, new Transform()).teleport(ground.minX() + px * PIECE_SIZE, 0f, ground.minZ() + pz * PIECE_SIZE);
        RigidBody body = new RigidBody().heightField(heights, SAMPLES, GroundRule.SAMPLE_SPACING);
        body.friction = friction;
        world.add(e, body);
        out.add(e);
        physics.makeBodies();
    }

    private static int columns(AreaGround ground) {
        return (ground.samplesX() - 1) / (SAMPLES - 1);
    }
}
