package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.render.Model;
import dev.ember3d.render.RenderView;
import java.util.Objects;

/**
 * Aims a camera from {@link FirstPersonCamera} rigs (F3-127), in the {@code LATE} phase. A {@link CameraShake} on the
 * rig's entity shakes it.
 *
 * <pre>{@code
 * world().addSystem(new FirstPersonCameraSystem(world(), renderer.views().main(), time, input));
 * }</pre>
 */
@PublicApi
public final class FirstPersonCameraSystem extends EntitySystem {

    /** Steeper than this much height for a metre of way is a step of a stair, not a slope. */
    private static final float STEP = 1.2f;
    /** Changes of height below this, in metres a frame, are no steps. */
    private static final float LEAST = 0.01f;
    /** More than this is a fall or a jump, and so far behind it may be at most; metres. */
    private static final float MOST = 0.6f;

    private final PerspectiveCamera camera;
    private final RenderView view;
    private final Time time;
    private final Input input;
    private final RigGuard guard;
    private final CameraPose pose = new CameraPose();
    private final Vector2 look = new Vector2();
    private final Vector2 drag = new Vector2();
    private final Vector3 at = new Vector3();
    private final IntArray family = new IntArray();

    /** Aims the camera of {@code view}, and leaves the target's models out of it. */
    public FirstPersonCameraSystem(World world, RenderView view, Time time, Input input) {
        this(world, Objects.requireNonNull(view, "view").camera(), view, time, input);
    }

    /** Aims a camera; the target's own models stay in the picture. */
    public FirstPersonCameraSystem(World world, PerspectiveCamera camera, Time time, Input input) {
        this(world, camera, null, time, input);
    }

    private FirstPersonCameraSystem(World world, PerspectiveCamera camera, RenderView view, Time time, Input input) {
        super(Phase.LATE, world.family(FirstPersonCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.view = view;
        this.time = Objects.requireNonNull(time, "time");
        this.input = Objects.requireNonNull(input, "input");
        this.guard = new RigGuard(world);
    }

    @Override
    protected void process(int entity, float delta) {
        FirstPersonCamera rig = world().get(entity, FirstPersonCamera.class);
        if (!rig.enabled) {
            show(rig);
            rig.followed = World.NONE;
            return;
        }
        float minPitch = MathUtils.clamp(rig.minPitch, CameraPose.MIN_PITCH, CameraPose.MAX_PITCH);
        float maxPitch = MathUtils.clamp(rig.maxPitch, minPitch, CameraPose.MAX_PITCH);
        if (!rig.warned && (minPitch != rig.minPitch || maxPitch != rig.maxPitch)) {
            rig.warned = true;
            RigGuard.LOG.warn("FirstPersonCamera on " + RigGuard.name(world(), entity) + ": minPitch must be below "
                    + "maxPitch, both between -89 and 89 (were " + rig.minPitch + ", " + rig.maxPitch + "); clamped");
        }
        settle(rig, delta);
        float zoom = MathUtils.clamp(rig.zoom, 0f, 1f);
        float fov = MathUtils.clamp(MathUtils.lerp(rig.fieldOfView, rig.zoomFieldOfView, zoom), CameraPose.MIN_FOV,
                CameraPose.MAX_FOV);
        turn(entity, rig, fov, delta);
        rig.pitch = MathUtils.clamp(rig.pitch, minPitch, maxPitch);

        int followed = rig.target == null ? World.NONE : rig.target.entity(world());
        if (followed != World.NONE && world().get(followed, Transform.class) == null) {
            followed = World.NONE;
        }
        if (followed != rig.followed) {
            show(rig);
        }
        if (followed != World.NONE) {
            world().transforms().getInterpolatedWorldPosition(followed, time.alpha(), at);
            if (followed != rig.followed) {
                rig.behind = 0f;
                rig.behindSpeed = 0f;
            } else {
                step(rig, delta);
            }
            rig.lastAt.set(at);
            rig.eye.set(at.x, at.y + rig.eyeHeight - rig.lowered - rig.behind, at.z);
            hide(rig, followed);
        }
        rig.followed = followed;

        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        at.set(rig.eye);
        pose.place(camera, at, rig.yaw, -rig.pitch, 0f, fov, 0f, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    /** Lets what is left of the kicks come back. */
    private static void settle(FirstPersonCamera rig, float delta) {
        float part = CameraPose.blend(rig.kickReturn, delta);
        float up = rig.kickPitch * part;
        float aside = rig.kickYaw * part;
        rig.pitch -= up;
        rig.yaw -= aside;
        rig.kickPitch -= up;
        rig.kickYaw -= aside;
    }

    private void turn(int entity, FirstPersonCamera rig, float fov, float delta) {
        look.setZero();
        if (rig.lookAxis != null && !rig.noAxis) {
            try {
                input.axis2(rig.lookAxis, look);
            } catch (IllegalArgumentException e) {
                rig.noAxis = true;
                RigGuard.LOG.warn("FirstPersonCamera on " + RigGuard.name(world(), entity) + " does not turn with a "
                        + "stick: " + e.getMessage() + ". Set lookAxis to one of them, or to null");
            }
        }
        input.lookDelta(drag).scl(rig.dragSpeed);
        float slower = tan(fov) / tan(MathUtils.clamp(rig.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV));
        float aside = (look.x * rig.lookSpeed * delta + drag.x) * slower;
        float up = (look.y * rig.lookSpeed * delta - drag.y) * slower;
        up = rig.invertPitch ? -up : up;
        rig.yaw -= aside;
        rig.pitch += up;
        // Pulling against a kick uses it up: it does not come back a second time.
        rig.kickPitch = against(rig.kickPitch, up);
        rig.kickYaw = against(rig.kickYaw, -aside);
    }

    private static float against(float kick, float turned) {
        if (kick * turned >= 0f) {
            return kick;
        }
        return Math.abs(turned) >= Math.abs(kick) ? 0f : kick + turned;
    }

    private static float tan(float degrees) {
        return (float) Math.tan(Math.toRadians(degrees) / 2.0);
    }

    /** Takes a sudden change of height as a step, which the eyes come after. */
    private static void step(FirstPersonCamera rig, float delta, float x, float y, float z) {
        float up = y - rig.targetCarried.y * delta;
        float way = (float) Math.sqrt(x * x + z * z);
        if (rig.targetGrounded && rig.stepSmoothing > 0f && Math.abs(up) > Math.max(LEAST, STEP * way)
                && Math.abs(up) < MOST) {
            rig.behind = MathUtils.clamp(rig.behind + up, -MOST, MOST);
        }
        if (!(rig.stepSmoothing > 0f)) {
            rig.behind = 0f;
            rig.behindSpeed = 0f;
            return;
        }
        // A spring that does not swing past, as far behind on a stair as a plain blend, but it begins softly.
        float w = 2f * rig.stepSmoothing;
        float part = (rig.behindSpeed + w * rig.behind) * delta;
        float keep = (float) Math.exp(-w * delta);
        rig.behind = (rig.behind + part) * keep;
        rig.behindSpeed = (rig.behindSpeed - w * part) * keep;
    }

    private void step(FirstPersonCamera rig, float delta) {
        step(rig, delta, at.x - rig.lastAt.x, at.y - rig.lastAt.y, at.z - rig.lastAt.z);
    }

    /** Puts the target's models, with what it holds and wears, into the layer that this view leaves out. */
    private void hide(FirstPersonCamera rig, int followed) {
        if (view == null || rig.hiddenLayer < 0 || rig.hiddenLayer > 31) {
            show(rig);
            return;
        }
        int bit = 1 << rig.hiddenLayer;
        if ((view.layers() & bit) != 0) {
            view.setLayers(view.layers() & ~bit);
        }
        family.clear();
        family.add(followed);
        for (int i = 0; i < family.size; i++) {
            int entity = family.get(i);
            Model model = world().get(entity, Model.class);
            if (model != null && model.layer != rig.hiddenLayer) {
                rig.hidden.add(model);
                rig.layers.add(model.layer);
                model.layer = rig.hiddenLayer;
            }
            world().transforms().getChildren(entity, family);
        }
    }

    private static void show(FirstPersonCamera rig) {
        for (int i = 0; i < rig.hidden.size; i++) {
            rig.hidden.get(i).layer = rig.layers.get(i);
        }
        rig.hidden.clear();
        rig.layers.clear();
    }
}
