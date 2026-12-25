package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * From the cross on the screen to the barrel (F3-161): the camera looks past the shoulder and the shot leaves the weapon,
 * so what the cross points at need not be what is hit. Call {@link #update} each frame after the camera, show
 * {@link #place} when {@link #blocked}, and fire with {@link WeaponSystem#fireAt} from {@link #gun} at {@link #point}.
 */
@PublicApi
public final class ShoulderAim {

    /** Things so much nearer than the point aimed at are in the way, in metres. */
    private static final float NEARER = 0.12f;
    /** The shot goes on so far behind the point, to be sure to meet it. */
    private static final float BEHIND = 0.05f;

    private final ShotQueries shots;
    private final ShotHit hit = new ShotHit();
    private final IntArray ignored = new IntArray(4);
    private final Vector3 way = new Vector3();

    /** Written: where the shot starts: the muzzle, or the chest when the muzzle is inside a wall. */
    public final Vector3 gun = new Vector3();
    /** Written: what the cross points at. */
    public final Vector3 point = new Vector3();
    /** Written: something stands between the muzzle and that point. */
    public boolean blocked;
    /** Written: where the shot ends: on what is in the way, or at {@link #point}. */
    public final Vector3 place = new Vector3();
    /** Written: the entity there, or {@link World#NONE}. */
    public int entity = World.NONE;

    public ShoulderAim(ShotQueries shots) {
        this.shots = Objects.requireNonNull(shots, "shots");
    }

    /**
     * Works out one shooter's shot.
     *
     * @param chest  a place inside the shooter at the height of the weapon
     * @param muzzle where the barrel ends
     * @param mask   the layers that stop the shot, as {@link Weapon#mask}
     */
    public void update(ShoulderCamera camera, int shooter, Vector3 chest, Vector3 muzzle, int mask) {
        ignored.clear();
        ignored.add(shooter);
        camera.point(point);
        gun.set(muzzle);
        blocked = false;
        entity = World.NONE;
        way.set(muzzle).sub(chest);
        float out = way.len();
        if (out > 0.01f && shots.raycast(chest, way, out, mask, ignored, hit)) {
            gun.set(chest);
        }
        way.set(point).sub(gun);
        float far = way.len();
        if (way.dot(camera.ahead) < 0.5f * far || far < 0.05f) {   // beside or behind the weapon: straight on
            point.set(gun).mulAdd(camera.ahead, 1f);
            way.set(camera.ahead);
            far = 1f;
        }
        place.set(point);
        if (shots.raycast(gun, way, far + BEHIND, mask, ignored, hit)) {
            entity = hit.entity;
            if (hit.distance < far - NEARER) {
                blocked = true;
                place.set(hit.point);
            }
        }
    }
}
