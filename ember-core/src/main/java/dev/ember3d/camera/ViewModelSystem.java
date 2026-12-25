package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Renderer;
import java.util.Objects;

/**
 * Moves {@link ViewModel}s with the main camera (F3-128), in the {@code LATE} phase. Add it after the camera's system.
 *
 * <pre>{@code
 * renderer.setNearLayer(1, 55f);
 * world().addSystem(new FirstPersonCameraSystem(world(), renderer.views().main(), time, input));
 * world().addSystem(new ViewModelSystem(world(), renderer));
 * }</pre>
 */
@PublicApi
public final class ViewModelSystem extends EntitySystem {

    private static final Log LOG = Log.get("camera");
    /** Degrees behind the view at most, and metres for each of them. */
    private static final float MOST_SWAY = 6f;
    private static final float SWAY_METRES = 0.005f;
    /** The spring that a weapon of the weight 1 comes after the view with, per second. */
    private static final float FOLLOW = 20f;
    /** The springs for a landing and for a wall. */
    static final float DIP = 12f;
    private static final float WALL = 14f;
    private static final float MOST_DOWN = 0.06f;
    /** Metres of a whole bob, both feet, and how far it goes. */
    private static final float STRIDE = 2.6f;
    private static final float BOB_METRES = 0.01f;
    /** Walking faster than this, in m/s, it bobs in full. */
    private static final float WALK = 4f;
    /** What is left of sway and bob when aimed. */
    private static final float AIMED = 0.2f;
    /** The spring that brings it back after a kick, per second; it does not swing past. */
    private static final float SPRING = 18f;
    /** Farther in a frame, in metres, the eyes were put there. */
    private static final float JUMP = 5f;

    private final PerspectiveCamera camera;
    private final Renderer renderer;
    private final CameraProbe probe;
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 place = new Vector3();
    private final Quaternion turn = new Quaternion();
    private final Quaternion extra = new Quaternion();
    private final Matrix4 matrix = new Matrix4();
    private boolean warned;

    public ViewModelSystem(World world, Renderer renderer) {
        this(world, renderer, null);
    }

    /** @param probe finds the walls that weapons with a {@link ViewModel#length} are held away from; may be null */
    public ViewModelSystem(World world, Renderer renderer, CameraProbe probe) {
        super(Phase.LATE, world.family(ViewModel.class, Transform.class));
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.camera = renderer.camera();
        this.probe = probe;
    }

    @Override
    protected void process(int entity, float delta) {
        if (!warned && renderer.nearLayer() < 0) {
            warned = true;
            LOG.warn("A ViewModel is shown without a near layer and goes through walls: call Renderer.setNearLayer");
        }
        ViewModel m = world().get(entity, ViewModel.class);
        Vector3 ahead = camera.direction;
        float yaw = MathUtils.atan2(ahead.x, ahead.z) * MathUtils.radiansToDegrees;
        float pitch = (float) Math.toDegrees(Math.asin(MathUtils.clamp(ahead.y, -1f, 1f)));
        move(m, yaw, pitch, delta);

        float aimed = MathUtils.clamp(m.aimed, 0f, 1f);
        float loose = MathUtils.lerp(1f, AIMED, aimed);
        float swayed = m.sway * loose * SWAY_METRES;
        float bobbed = m.bob * loose * m.strides * BOB_METRES;
        float phase = m.walked / STRIDE * 360f;
        ViewSight sight = world().get(entity, ViewSight.class);
        if (sight == null) {
            place.set(m.sight);
        } else {
            place.set(sight.place.x, -sight.place.y, sight.eyeDistance - sight.place.z);
        }
        place.lerp(m.hip, 1f - aimed);
        wall(m, delta);
        m.down = MathUtils.clamp(m.down, 0f, MOST_DOWN);
        place.x += m.swayX * swayed + MathUtils.sinDeg(phase) * bobbed;
        place.y += m.swayY * swayed - Math.abs(MathUtils.cosDeg(phase)) * bobbed
                - MathUtils.clamp(m.lowered, 0f, 1f) * m.lowerBy - m.down;
        place.z -= m.back * m.kick + m.pushed * m.length * 0.5f;
        place.y -= m.pushed * m.length * 0.15f;

        right.set(ahead).crs(camera.up).nor();
        up.set(right).crs(ahead).nor();
        turn.setFromAxes(-right.x, up.x, ahead.x, -right.y, up.y, ahead.y, -right.z, up.z, ahead.z);
        if (m.swayTurn != 0f || m.swayRoll != 0f) {
            turn.mul(extra.set(Vector3.Y, -m.swayX * m.swayTurn * loose));
            turn.mul(extra.set(Vector3.Z, m.swayX * m.swayRoll * loose));
        }
        turn.mul(extra.set(Vector3.X, -m.back * m.kickTurn * loose + MathUtils.clamp(m.lowered, 0f, 1f) * 25f
                - m.swayY * m.swayTurn * loose - Math.min(1f, m.pushed * 2f) * m.wallTurn));
        Transform t = world().get(entity, Transform.class);
        float x = camera.position.x + right.x * place.x + up.x * place.y + ahead.x * place.z;
        float y = camera.position.y + right.y * place.x + up.y * place.y + ahead.y * place.z;
        float z = camera.position.z + right.z * place.x + up.z * place.y + ahead.z * place.z;
        t.rotation.set(turn);
        t.teleport(x, y, z);
    }

    private static void move(ViewModel m, float yaw, float pitch, float delta, Vector3 eye) {
        if (!m.started || eye.dst2(m.lastEye) > JUMP * JUMP) {
            m.started = true;
            m.lastYaw = yaw;
            m.lastPitch = pitch;
            m.lastEye.set(eye);
        }
        if (delta > 0f) {
            float w = FOLLOW / Math.max(0.1f, m.weight);
            float yaws = CameraPose.wrap(yaw - m.lastYaw) / delta;
            float pitches = -(pitch - m.lastPitch) / delta;
            // Turning right (yaw falls) leaves it at the left of its place.
            float x = m.swayX;
            float y = m.swayY;
            m.swayX = MathUtils.clamp(behind(x, m.turnX, yaws, w, delta), -MOST_SWAY, MOST_SWAY);
            m.turnX = speed(x, m.turnX, yaws, w, delta);
            m.swayY = MathUtils.clamp(behind(y, m.turnY, pitches, w, delta), -MOST_SWAY, MOST_SWAY);
            m.turnY = speed(y, m.turnY, pitches, w, delta);
        }
        float dx = eye.x - m.lastEye.x;
        float dz = eye.z - m.lastEye.z;
        float way = (float) Math.sqrt(dx * dx + dz * dz);
        m.walked = (m.walked + (m.walking ? way : 0f)) % STRIDE;
        float goal = m.walking && delta > 0f ? Math.min(1f, way / delta / WALK) : 0f;
        m.strides += (goal - m.strides) * CameraPose.blend(8f, delta);
        m.lastYaw = yaw;
        m.lastPitch = pitch;
        m.lastEye.set(eye);

        if (m.kicks > 0) {   // as fast as takes it to 1 on this spring
            m.backSpeed += m.kicks * SPRING * MathUtils.E;
            m.kicks = 0;
        }
        float part = (m.backSpeed + SPRING * m.back) * delta;   // exact, so the same at any speed
        float left = (float) Math.exp(-SPRING * delta);
        m.back = Math.min((m.back + part) * left, 1.5f);
        m.backSpeed = (m.backSpeed - SPRING * part) * left;

        part = (m.downSpeed + DIP * m.down) * delta;
        left = (float) Math.exp(-DIP * delta);
        m.down = (m.down + part) * left;
        m.downSpeed = (m.downSpeed - DIP * part) * left;
    }

    /**
     * How far a weapon is behind a view that turned with {@code rate} for {@code t} seconds: a spring that does not swing,
     * worked out exactly, so that it is the same at any number of frames (F3-163).
     */
    private static float behind(float lag, float speed, float rate, float w, float t) {
        float e = lag - 2f * rate / w;
        return (e + (rate - speed + w * e) * t) * (float) Math.exp(-w * t) + 2f * rate / w;
    }

    /** How fast it turns then. */
    private static float speed(float lag, float speed, float rate, float w, float t) {
        float e = lag - 2f * rate / w;
        float d = rate - speed;
        return rate - (d - w * (d + w * e) * t) * (float) Math.exp(-w * t);
    }

    /** A wall nearer than the weapon is long pushes it back. */
    private void wall(ViewModel m, float delta) {
        if (probe == null || !(m.length > 0f)) {
            return;
        }
        float free = probe.ray(camera.position, camera.direction, m.length, ~0,
                m.holder == null ? World.NONE : m.holder.entity(world()));
        float goal = MathUtils.clamp(1f - free / m.length, 0f, 0.8f);
        float off = m.pushed - goal;
        float part = (m.pushedSpeed + WALL * off) * delta;
        float left = (float) Math.exp(-WALL * delta);
        m.pushed = goal + (off + part) * left;
        m.pushedSpeed = (m.pushedSpeed - WALL * part) * left;
    }

    /**
     * Where a shot goes that one aims with this weapon now (F3-163): from the eyes through the front sight, the dot or the
     * cross of its {@link ViewSight} as they are seen; without one, or at the hip, along the middle of the picture. Give
     * it to {@code WeaponSystem.fireAt}. Also writes {@link ViewSight#x} and {@code y}.
     *
     * @param direction its length becomes 1
     */
    public void aim(int entity, Vector3 from, Vector3 direction) {
        ViewModel m = world().get(entity, ViewModel.class);
        if (m == null) {
            throw new IllegalArgumentException("aim: entity " + entity + " has no ViewModel");
        }
        from.set(camera.position);
        ViewSight s = world().get(entity, ViewSight.class);
        if (s == null || m.aimed <= 0f && s.kind == ViewSight.Kind.IRON) {
            direction.set(camera.direction);
        } else {
            world().transforms().getWorldMatrix(entity, matrix);
            if (s.kind == ViewSight.Kind.IRON) {
                asSeen(direction.set(s.front).mul(matrix));
                direction.sub(camera.position).nor();
            } else {   // along the weapon
                direction.set(matrix.val[Matrix4.M02], matrix.val[Matrix4.M12], matrix.val[Matrix4.M22]).nor();
            }
        }
        if (s != null) {
            float deep = Math.max(1e-3f, direction.dot(camera.direction));
            right.set(camera.direction).crs(camera.up).nor();
            up.set(right).crs(camera.direction).nor();
            float high = tan(camera.fieldOfView) * deep;
            s.x = 0.5f + 0.5f * direction.dot(right) / (high * camera.viewportWidth / camera.viewportHeight);
            s.y = 0.5f + 0.5f * direction.dot(up) / high;
        }
    }

    private void move(ViewModel m, float yaw, float pitch, float delta) {
        move(m, yaw, pitch, delta, camera.position);
    }

    /**
     * Where the {@link ViewModel#muzzle} is seen, as a place in the world as far away as it is held: what starts there
     * begins on the screen where the weapon ends, though the weapon has a field of view of its own.
     */
    public void muzzle(int entity, Vector3 out) {
        ViewModel m = world().get(entity, ViewModel.class);
        if (m == null) {
            throw new IllegalArgumentException("muzzle: entity " + entity + " has no ViewModel");
        }
        world().transforms().getWorldMatrix(entity, matrix);
        asSeen(out.set(m.muzzle).mul(matrix));
    }

    /** From where a point of a weapon is to where the main camera sees it. */
    private void asSeen(Vector3 out) {
        if (renderer.nearLayer() < 0) {
            return;
        }
        float wider = tan(camera.fieldOfView) / tan(renderer.nearFieldOfView());
        out.sub(camera.position);
        float deep = out.dot(camera.direction);
        out.mulAdd(camera.direction, -deep).scl(wider).mulAdd(camera.direction, deep).add(camera.position);
    }

    private static float tan(float degrees) {
        return (float) Math.tan(Math.toRadians(degrees) / 2.0);
    }
}
