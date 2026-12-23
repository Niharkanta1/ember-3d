package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.camera.CameraZone;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.camera.StrategyCamera;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/**
 * Where the camera of a selected thing would stand (F3-123): a camera rig's, looking at its target, or the one a
 * {@link CameraZone} asks for, looking at a character's height
 * above the floor below the middle of the zone. Walls between push it closer, as in the game.
 */
final class CameraPicture {

    /** Metres above a zone's floor that its camera looks at, as high as a character's chest. */
    static final float CHEST = 1.2f;

    /** How far it stays away from walls. */
    private static final float WALL = 0.25f;

    private SurfacePick walls;      // null for rigs that look through them
    private final Vector3 focus = new Vector3();
    private final Vector3 size = new Vector3();

    /** Whether the entity says where a camera stands. */
    static boolean shows(World world, int e) {
        return e != World.NONE && world.has(e, Transform.class) && (world.has(e, CameraZone.class)
                || world.has(e, FollowCamera.class) || world.has(e, OrbitCamera.class)
                || world.has(e, TopDownCamera.class) || world.has(e, SideCamera.class)
                || world.has(e, FirstPersonCamera.class) || world.has(e, StrategyCamera.class));
    }

    /**
     * Places {@code out}. A zone leaves some values as the game has them; {@code game} is the game's camera, whose
     * direction and field of view count then.
     */
    void place(World world, int e, SurfacePick surfaces, PerspectiveCamera out, Vector3 gameDirection,
            float gameFieldOfView) {
        world.transforms().getWorldPosition(e, focus);
        walls = world.has(e, CameraZone.class) || world.has(e, FollowCamera.class) ? surfaces : null;
        CameraZone zone = world.get(e, CameraZone.class);
        FollowCamera follow = world.get(e, FollowCamera.class);
        OrbitCamera orbit = world.get(e, OrbitCamera.class);
        TopDownCamera top = world.get(e, TopDownCamera.class);
        SideCamera side = world.get(e, SideCamera.class);
        FirstPersonCamera eyes = world.get(e, FirstPersonCamera.class);
        StrategyCamera strategy = world.get(e, StrategyCamera.class);
        if (zone != null) {
            world.transforms().getWorldMatrix(e, new com.badlogic.gdx.math.Matrix4()).getScale(size);
            float bottom = focus.y - size.y / 2f;
            SurfacePick.Hit floor = surfaces.nearest(new Ray(focus, new Vector3(0f, -1f, 0f)), any -> true);
            focus.y = Math.min(focus.y, (floor == null ? bottom : Math.max(bottom, floor.point().y)) + CHEST);
            float length = Math.max(1e-3f, gameDirection.len());
            float gamePitch = -MathUtils.asinDeg(MathUtils.clamp(gameDirection.y / length, -1f, 1f));
            float gameYaw = MathUtils.atan2(gameDirection.x, gameDirection.z) * MathUtils.radiansToDegrees;
            aim(out, zone.fixedYaw ? zone.yaw : gameYaw, zone.pitch != 0f ? zone.pitch : gamePitch,
                    zone.distance > 0f ? zone.distance : new FollowCamera().distance,
                    zone.fieldOfView > 0f ? zone.fieldOfView : gameFieldOfView);
        } else if (follow != null) {
            look(world, follow.target, follow.focusOffset);
            aim(out, follow.yaw, follow.pitch, follow.distance, follow.fieldOfView);
        } else if (orbit != null) {
            look(world, orbit.target, orbit.focusOffset);
            aim(out, orbit.yaw, orbit.pitch, orbit.distance, orbit.fieldOfView);
        } else if (top != null) {
            look(world, top.target, top.focusOffset);
            aim(out, top.yaw, top.pitch, top.distance, top.fieldOfView);
        } else if (eyes != null) {
            look(world, eyes.target, new Vector3(0f, eyes.eyeHeight, 0f));
            aim(out, eyes.yaw, -eyes.pitch, 0f, eyes.fieldOfView);
        } else if (strategy != null) {
            focus.set(strategy.focus);
            float zoom = MathUtils.clamp(strategy.zoom, 0f, 1f);
            aim(out, strategy.yaw, MathUtils.lerp(strategy.nearPitch, strategy.farPitch, zoom), strategy.nearDistance
                    * (float) Math.pow(strategy.farDistance / Math.max(0.01f, strategy.nearDistance), zoom),
                    strategy.fieldOfView);
        } else {
            look(world, side.target, new Vector3(0f, side.height, 0f));
            boolean flat = side.axis.x == 0f && side.axis.z == 0f;
            aim(out, MathUtils.atan2(flat ? 0f : side.axis.z, flat ? -1f : -side.axis.x) * MathUtils.radiansToDegrees,
                    side.pitch, side.distance, side.fieldOfView);
        }
    }

    /** At the rig's target, or at the rig itself while it has none: games often give it when they start. */
    private void look(World world, EntityRef target, Vector3 offset) {
        int e = target == null ? World.NONE : target.entity(world);
        if (e != World.NONE && world.has(e, Transform.class)) {
            world.transforms().getWorldPosition(e, focus);
        }
        focus.add(offset);
    }

    /** As the engine's rigs: yaw 0 looks along +Z, pitch is the height above the horizon. */
    private void aim(PerspectiveCamera out, float yaw, float pitch, float distance, float fieldOfView) {
        float p = MathUtils.clamp(pitch, -89f, 89f);
        float cos = MathUtils.cosDeg(p);
        out.direction.set(MathUtils.sinDeg(yaw) * cos, -MathUtils.sinDeg(p), MathUtils.cosDeg(yaw) * cos).nor();
        out.up.set(out.direction).crs(Vector3.Y).nor().crs(out.direction).nor();
        Vector3 back = new Vector3(out.direction).scl(-1f);
        SurfacePick.Hit wall = walls == null ? null : walls.nearest(new Ray(focus, back), any -> true);
        float far = wall == null ? distance : Math.min(distance, wall.distance() - WALL);
        out.position.set(focus).mulAdd(back, Math.max(0.01f, far));
        out.fieldOfView = MathUtils.clamp(fieldOfView, 1f, 170f);
    }
}
