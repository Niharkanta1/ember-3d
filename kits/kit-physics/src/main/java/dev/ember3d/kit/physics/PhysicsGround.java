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
import dev.ember3d.physics.Water;
import java.util.Objects;

/**
 * The collision of generated ground on {@code ember-physics} (F3-078): static height fields (F3-076) of 33 x 33 samples,
 * a quarter of a plan cell (16 m) each, one made a step: Jolt takes milliseconds on the phone to make a whole cell's
 * field. Each body keeps its own copy of its heights. An area with ground below its theme's water level gets one
 * {@link Water} as well (F3-082); draw it with {@code WaterSurfaces}.
 */
@PublicApi
public final class PhysicsGround implements GroundCollision {

    /** Samples per side of one piece's height field. */
    public static final int SAMPLES = Math.round(GroundRule.CELL_SIZE / 2f / GroundRule.SAMPLE_SPACING) + 1;
    /** The side of one piece, in metres. */
    public static final float PIECE_SIZE = GroundRule.CELL_SIZE / 2f;

    /** How far the water reaches below the lowest ground, in metres. */
    private static final float UNDER = 1f;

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
        return fields(ground) + 1;   // the last one is the water
    }

    @Override
    public void create(World world, AreaGround ground, int piece, IntArray out) {
        if (piece == fields(ground)) {
            water(world, ground, out);
            physics.makeBodies();   // sorts the pieces' bodies once, in a step of its own
            return;
        }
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
        physics.makeBodiesUnsorted();
    }

    /** One {@link Water} over the whole area at its theme's level, if any of its ground lies lower (F3-082). */
    private static void water(World world, AreaGround ground, IntArray out) {
        float level = ground.plan().theme().waterLevel();
        float lowest = Float.POSITIVE_INFINITY;
        for (int i = 0, count = ground.samplesX() * ground.samplesZ(); i < count; i++) {
            lowest = Math.min(lowest, ground.height(i % ground.samplesX(), i / ground.samplesX()));
        }
        if (lowest >= level) {
            return;
        }
        float halfX = (ground.samplesX() - 1) * GroundRule.SAMPLE_SPACING / 2f;
        float halfZ = (ground.samplesZ() - 1) * GroundRule.SAMPLE_SPACING / 2f;
        float halfY = (level - lowest + UNDER) / 2f;
        int e = world.create();
        world.add(e, new Transform()).teleport(ground.minX() + halfX, level - halfY, ground.minZ() + halfZ);
        world.add(e, new Water()).halfExtents.set(halfX, halfY, halfZ);
        world.setName(e, "water " + ground.plan().name());
        out.add(e);
    }

    private static int fields(AreaGround ground) {
        return columns(ground) * ((ground.samplesZ() - 1) / (SAMPLES - 1));
    }

    private static int columns(AreaGround ground) {
        return (ground.samplesX() - 1) / (SAMPLES - 1);
    }
}
