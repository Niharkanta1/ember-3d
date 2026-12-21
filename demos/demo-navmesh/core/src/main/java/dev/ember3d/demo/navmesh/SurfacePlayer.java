package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;

/**
 * Moves the player along the navmesh itself, without physics (F3-101): {@link NavQuery#moveAlongSurface} slides it
 * along the mesh's edges, and the level's floors say how high it stands. A budget run walks it with {@link #walkTo}.
 */
final class SurfacePlayer extends EntitySystem {

    /** Marks the player, and holds where it is on the mesh. */
    static final class Steered {
        final NavPoint point = new NavPoint();
        float yaw;
    }

    static final float SPEED = 6f;
    private static final float TURN = 720f;
    /** The mesh lies at most this far above or below its floor, metres. */
    private static final float MESH_OFF = 0.6f;

    private final Input input;
    private final Camera camera;
    private final LevelFloors floors;
    private final NavQuery query;
    private final NavFilter filter = new NavFilter();
    private final NavMeshPath path = new NavMeshPath();
    private final NavPoint moved = new NavPoint();
    private final Vector2 stick = new Vector2();
    private final Vector3 to = new Vector3();
    private final Vector3 goal = new Vector3();
    private boolean auto;
    private int corner;
    private float again;
    /** Where it wants to go now, length 0 to 1. */
    float wishX;
    float wishZ;

    /** @param input null for one that only walks by {@link #walkTo} */
    SurfacePlayer(World world, Input input, Camera camera, TowerLevel tower) {
        super(Phase.FIXED, world.family(Steered.class, Transform.class));
        this.input = input;
        this.camera = camera;
        floors = tower.floors;
        query = new NavQuery(tower.mesh);
    }

    /** Walks to a point by itself, instead of the stick. */
    void walkTo(Vector3 point) {
        auto = true;
        goal.set(point);
        again = 0f;
    }

    @Override
    protected void process(int entity, float delta) {
        Steered s = world().get(entity, Steered.class);
        Transform t = world().get(entity, Transform.class);
        if (auto) {
            followPath(t.position, delta);
        } else {
            readStick();
        }
        // Looked for anew each step: a tile under it may have been built again.
        if ((wishX != 0f || wishZ != 0f) && query.nearest(t.position, filter, s.point)) {
            to.set(t.position.x + wishX * SPEED * delta, s.point.position.y, t.position.z + wishZ * SPEED * delta);
            if (query.moveAlongSurface(s.point, to, filter, moved)) {
                Vector3 p = moved.position;
                t.position.set(p.x, floors.near(p.x, p.z, p.y, MESH_OFF), p.z);
            }
            float want = MathUtils.atan2(wishX, wishZ) * MathUtils.radiansToDegrees;
            float turn = MathUtils.clamp((want - s.yaw + 540f) % 360f - 180f, -TURN * delta, TURN * delta);
            s.yaw = (s.yaw + turn + 360f) % 360f;
            t.setRotation(s.yaw, 0f, 0f);
        }
    }

    private void readStick() {
        wishX = 0f;
        wishZ = 0f;
        if (input == null) {
            return;
        }
        input.axis2("move", stick);
        float x = camera.direction.x;
        float z = camera.direction.z;
        float length = (float) Math.sqrt(x * x + z * z);
        if (length > 1e-3f) {
            wishX = (x * stick.y - z * stick.x) / length;
            wishZ = (z * stick.y + x * stick.x) / length;
        }
    }

    private void followPath(Vector3 at, float delta) {
        wishX = 0f;
        wishZ = 0f;
        again -= delta;
        if (again <= 0f) {
            again = 1f;
            corner = 1;
            query.findPath(at, goal, filter, path);
        }
        for (; corner < path.size(); corner++) {
            path.corner(corner, to);
            float x = to.x - at.x;
            float z = to.z - at.z;
            float away = (float) Math.sqrt(x * x + z * z);
            if (away > 0.3f) {
                wishX = x / away;
                wishZ = z / away;
                return;
            }
        }
    }
}
