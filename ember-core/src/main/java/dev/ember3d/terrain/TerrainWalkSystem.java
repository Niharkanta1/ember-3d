package dev.ember3d.terrain;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Puts each {@link TerrainWalker} on the ground after it was moved, in the fixed step (F3-113). Add it to the world
 * after the systems that move characters. An entity that was put elsewhere, more than 2 m away in a step, is taken as
 * it is. No garbage.
 */
@PublicApi
public final class TerrainWalkSystem extends EntitySystem {

    private static final float PUT = 2f;

    private final World world;
    private final Terrain terrain;
    private final Vector3 normal = new Vector3();

    public TerrainWalkSystem(World world, Terrain terrain) {
        super(Phase.FIXED, world.family(TerrainWalker.class, Transform.class));
        this.world = world;
        this.terrain = Objects.requireNonNull(terrain, "terrain");
    }

    @Override
    protected void process(int entity, float delta) {
        TerrainWalker walker = world.get(entity, TerrainWalker.class);
        Vector3 at = world.get(entity, Transform.class).position;
        Vector3 last = walker.last;
        float dx = at.x - last.x;
        float dz = at.z - last.z;
        float ground = terrain.heightAt(at.x, at.z);
        if (dx * dx + dz * dz <= PUT * PUT) {   // false at first, as last is not a number
            if (Float.isNaN(ground)) {
                at.x = last.x;
                at.z = last.z;
                ground = terrain.heightAt(at.x, at.z);
            } else if (terrain.slopeAt(at.x, at.z) > walker.maxSlope) {
                terrain.normalAt(at.x, at.z, normal);
                float flat = (float) Math.sqrt(normal.x * normal.x + normal.z * normal.z);
                float upX = -normal.x / flat;
                float upZ = -normal.z / flat;
                float up = dx * upX + dz * upZ;
                if (up > 0f) {   // along the slope, but not up
                    at.x -= upX * up;
                    at.z -= upZ * up;
                    float beside = terrain.heightAt(at.x, at.z);
                    if (Float.isNaN(beside) || beside > terrain.heightAt(last.x, last.z) + 0.02f
                            && terrain.slopeAt(at.x, at.z) > walker.maxSlope) {   // into a corner
                        at.x = last.x;
                        at.z = last.z;
                        beside = terrain.heightAt(at.x, at.z);
                    }
                    ground = beside;
                }
            }
        }
        if (!Float.isNaN(ground)) {
            at.y = ground + walker.offset;
        }
        last.set(at);
    }
}
