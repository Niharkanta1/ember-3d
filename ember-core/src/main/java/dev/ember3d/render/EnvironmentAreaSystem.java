package dev.ember3d.render;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Lays the environment of every {@link EnvironmentArea} near the camera over the shown one (F3-124), in {@code LATE}:
 * in full inside the area, less and less over its {@code blend} metres outside. Add it after the camera's systems. An
 * environment that is not there or has mistakes is left out, and named once in the log.
 *
 * <pre>{@code
 * world.addSystem(new EnvironmentAreaSystem(world, renderer.environment(), renderer.camera()));
 * }</pre>
 */
@PublicApi
public final class EnvironmentAreaSystem extends EntitySystem {

    /** As many as can lie over an environment; with more the lowest are left out. */
    private static final int MOST = 8;
    private static final int RETRY_FRAMES = 60;
    private static final Log LOG = Log.get("render");

    private final Environments environments;
    private final PerspectiveCamera camera;
    private int followed = World.NONE;
    private final Vector3 point = new Vector3();
    private final Vector3 local = new Vector3();
    private final Matrix4 matrix = new Matrix4();
    private final EnvironmentArea[] near = new EnvironmentArea[MOST];
    private final float[] shares = new float[MOST];
    private int count;
    private final Set<String> broken = new HashSet<>();   // not tried now
    private final Set<String> told = new HashSet<>();     // said once
    private int sinceBroken;

    public EnvironmentAreaSystem(World world, Environments environments, PerspectiveCamera camera) {
        super(Phase.LATE, world.family(EnvironmentArea.class, Transform.class));
        this.environments = Objects.requireNonNull(environments, "environments");
        this.camera = Objects.requireNonNull(camera, "camera");
    }

    /** Goes by the place of an entity, such as the player, instead of the camera's; {@code World.NONE} ends it. */
    public EnvironmentAreaSystem follow(int entity) {
        followed = entity;
        return this;
    }

    @Override
    protected void begin() {
        count = 0;
        if (followed != World.NONE && world().isAlive(followed) && world().has(followed, Transform.class)) {
            world().transforms().getWorldPosition(followed, point);
        } else {
            point.set(camera.position);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        EnvironmentArea area = world().get(entity, EnvironmentArea.class);
        if (area.environment == null || area.environment.isBlank()) {
            return;
        }
        float share = share(area, world().transforms().getWorldMatrix(entity, matrix));
        if (share <= 0f) {
            return;
        }
        int at = count;
        while (at > 0 && near[at - 1].priority > area.priority) {
            at--;
        }
        if (count == MOST) {
            if (at == 0) {
                return;
            }
            at--;   // the lowest makes room
            System.arraycopy(near, 1, near, 0, at);
            System.arraycopy(shares, 1, shares, 0, at);
        } else {
            System.arraycopy(near, at, near, at + 1, count - at);
            System.arraycopy(shares, at, shares, at + 1, count - at);
            count++;
        }
        near[at] = area;
        shares[at] = share;
    }

    @Override
    protected void end() {
        environments.clearOver();
        for (int i = 0; i < count; i++) {
            String id = near[i].environment;
            near[i] = null;
            if (!broken.isEmpty() && broken.contains(id)) {
                continue;
            }
            try {
                environments.over(id, shares[i]);
            } catch (IllegalArgumentException | IllegalStateException e) {   // the rest of the level goes on
                broken.add(id);
                if (told.add(id)) {
                    LOG.error("An area's environment is left out: " + e.getMessage());
                }
            }
        }
        if (!broken.isEmpty() && ++sinceBroken >= RETRY_FRAMES) {   // it may have been loaded or put right
            sinceBroken = 0;
            broken.clear();
        }
    }

    @Override
    protected void removed() {
        environments.clearOver();
    }

    /** Writes how far the point is along an axis of the area, in metres, to {@link #local}; returns its scale. */
    private float axis(float[] m, int i) {
        int c = i * 4;
        float length = Vector3.len(m[c], m[c + 1], m[c + 2]);
        float along = (point.x - m[Matrix4.M03]) * m[c] + (point.y - m[Matrix4.M13]) * m[c + 1]
                + (point.z - m[Matrix4.M23]) * m[c + 2];
        float metres = length == 0f ? 0f : along / length;
        if (i == 0) {
            local.x = metres;
        } else if (i == 1) {
            local.y = metres;
        } else {
            local.z = metres;
        }
        return length;
    }

    /** How much of an area there is at the point: 1 inside, 0 farther outside than its blend. */
    private float share(EnvironmentArea area, Matrix4 place) {
        float x = Math.abs(area.halfSize.x) * axis(place.val, 0);
        float y = Math.abs(area.halfSize.y) * axis(place.val, 1);
        float z = Math.abs(area.halfSize.z) * axis(place.val, 2);
        float outside;
        if (area.ball) {
            if (x == 0f || y == 0f || z == 0f) {
                return 0f;
            }
            float k = Vector3.len(local.x / x, local.y / y, local.z / z);   // 1 on its surface
            outside = k <= 1f ? 0f : local.len() * (1f - 1f / k);
        } else {
            outside = Vector3.len(Math.max(0f, Math.abs(local.x) - x), Math.max(0f, Math.abs(local.y) - y),
                    Math.max(0f, Math.abs(local.z) - z));
        }
        if (outside == 0f) {
            return 1f;
        }
        float t = area.blend > 0f ? 1f - outside / area.blend : 0f;
        return t <= 0f ? 0f : t * t * (3f - 2f * t);
    }
}
