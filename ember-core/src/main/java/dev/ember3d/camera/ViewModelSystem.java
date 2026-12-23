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
    private static final float SWAY_BACK = 10f;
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
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 place = new Vector3();
    private final Quaternion turn = new Quaternion();
    private final Quaternion extra = new Quaternion();
    private final Matrix4 matrix = new Matrix4();
    private boolean warned;

    public ViewModelSystem(World world, Renderer renderer) {
        super(Phase.LATE, world.family(ViewModel.class, Transform.class));
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.camera = renderer.camera();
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
        place.set(m.hip).lerp(m.sight, aimed);
        place.x += m.swayX * swayed + MathUtils.sinDeg(phase) * bobbed;
        place.y += m.swayY * swayed - Math.abs(MathUtils.cosDeg(phase)) * bobbed
                - MathUtils.clamp(m.lowered, 0f, 1f) * m.lowerBy;
        place.z -= m.back * m.kick;

        right.set(ahead).crs(camera.up).nor();
        up.set(right).crs(ahead).nor();
        turn.setFromAxes(-right.x, up.x, ahead.x, -right.y, up.y, ahead.y, -right.z, up.z, ahead.z);
        turn.mul(extra.set(Vector3.X, -m.back * m.kickTurn * loose + MathUtils.clamp(m.lowered, 0f, 1f) * 25f));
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
        float keep = (float) Math.exp(-SWAY_BACK * delta);
        // Turning right (yaw falls) leaves it at the left of its place.
        m.swayX = MathUtils.clamp(m.swayX + CameraPose.wrap(yaw - m.lastYaw), -MOST_SWAY, MOST_SWAY) * keep;
        m.swayY = MathUtils.clamp(m.swayY - (pitch - m.lastPitch), -MOST_SWAY, MOST_SWAY) * keep;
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
        out.set(m.muzzle).mul(matrix);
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
