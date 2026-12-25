package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Team;
import java.util.Objects;

/**
 * Help for aiming with a stick (F3-161): turning gets slower while the cross is on or near an enemy. It never turns the
 * camera by itself, and the mouse does not notice it. Call {@link #update} each frame after the camera.
 */
@PublicApi
public final class AimHelp {

    private final World world;
    private final ShotQueries shots;
    private final ShotHit hit = new ShotHit();
    private final IntArray ignored = new IntArray(4);
    /** The share of the turning speed that is left over an enemy; 1 is no help. */
    public float share = 0.5f;
    /** How near to the cross counts, in metres at the enemy. */
    public float radius = 0.35f;
    /** Farther away there is none, in metres. */
    public float range = 50f;
    /** Written: the enemy that slows the turning, or {@link World#NONE}. */
    public int over = World.NONE;

    public AimHelp(World world, ShotQueries shots) {
        this.world = Objects.requireNonNull(world, "world");
        this.shots = Objects.requireNonNull(shots, "shots");
    }

    public void update(ShoulderCamera camera, int shooter, int mask, float delta) {
        ignored.clear();
        ignored.add(shooter);
        Vector3 from = camera.shoulder;
        over = share < 1f && shots.sphereCast(from, radius, camera.ahead, range, mask, ignored, hit)
                && enemy(shooter, hit.entity) ? hit.entity : World.NONE;
        float goal = over == World.NONE ? 1f : MathUtils.clamp(share, 0f, 1f);
        camera.lookShare += (goal - camera.lookShare) * (1f - (float) Math.exp(-12f * delta));
    }

    private boolean enemy(int shooter, int entity) {
        if (!world.isAlive(entity) || !world.has(entity, Hurtbox.class)) {
            return false;
        }
        Team own = world.get(shooter, Team.class);
        Team other = world.get(entity, Team.class);
        return own == null || other == null || own.id != other.id;
    }
}
