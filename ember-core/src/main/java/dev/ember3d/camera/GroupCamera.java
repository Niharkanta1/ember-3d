package dev.ember3d.camera;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/**
 * A camera looking down at several targets at a fixed angle (F3-181), which moves away as they part, so that all stay
 * in the picture up to {@link #farthest}. Put it on a camera entity and add a {@link GroupCameraSystem}. With one
 * target it is a {@link TopDownCamera} without dead zone and look-ahead. Metres, seconds, degrees; yaw 0 looks along
 * +Z.
 *
 * <p>At the limit the game chooses: {@code GroupEdgeSystem} of the gameplay kit holds the figures at the picture's edge
 * ({@link #hold}), or {@link #wanted} above {@link #farthest} says that it is time to split the screen.
 */
@PublicApi
public final class GroupCamera {

    /** How near to the most outward a target also counts as being there, in metres of distance. */
    private static final float OUTERMOST = 0.5f;

    /** Everybody to keep in the picture. Those that are gone are skipped; without any the camera stays. */
    public final Array<EntityRef> targets = new Array<>(true, 4);
    /** Added to each target's position (aim at a character's chest with y = 1). */
    public final Vector3 focusOffset = new Vector3();
    /** Distance from the focus to the eye with everybody together. */
    public float nearest = 12f;
    /** The most it goes away. */
    public float farthest = 26f;
    /** Share of the picture's width and height kept free at each edge, 0 to 0.45. */
    public float margin = 0.12f;
    /** Angle of the view above the horizon, 20 to 89 degrees. */
    public float pitch = 55f;
    /** Turn around Y; 0 looks along +Z. */
    public float yaw;
    /** Vertical field of view, in degrees. */
    public float fieldOfView = 50f;
    /** Easing towards the middle, per second; 0 follows instantly. */
    public float smoothing = 8f;
    /** Easing of the way back to the nearer, per second; it goes away as fast as it must. */
    public float zoomSmoothing = 2f;
    /** Limits for the focus: {@code x}, {@code y} are world X and Z; null for none. They go before {@link #margin}. */
    public Rectangle bounds;
    /** Window pixels per snapped pixel (the pixelate effect's {@code pixelSize}); 0 turns snapping off. */
    public float pixelSnap;
    /** Over the last metres of distance before the limit, {@link #hold} slows down; 0 stops at once. */
    public float softness = 1.5f;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;
    /** The point the camera looks at: written every frame while there are targets; set it to place the camera. */
    public final Vector3 focus = new Vector3();

    // ---- Written by the system ----
    /** Distance now. */
    public float distance;
    /** The distance that would show everybody, not limited; above {@link #farthest} somebody can be outside. */
    public float wanted;

    final Vector3 base = new Vector3();
    boolean following;
    boolean warned;
    /** Targets there in the last frame. */
    int count;
    final Array<Vector3> places = new Array<>(true, 4);
    // The view's axes, and the half picture per metre of distance less the margin.
    final Vector3 right = new Vector3();
    final Vector3 up = new Vector3();
    final Vector3 ahead = new Vector3();
    float across;
    float along;
    /** Where the next are measured from. */
    final Vector3 origin = new Vector3();
    /** The distance that each edge asks for: right, left, upper, lower. */
    final float[] edges = new float[4];
    float wantedAcross;
    float wantedAlong;
    float sin;
    float cos;
    private final Vector3 scratch = new Vector3();
    private final Vector2 acrossBy = new Vector2();
    private final Vector2 alongBy = new Vector2();
    private final Vector2 middleBy = new Vector2();

    /**
     * Takes out of a movement over the ground what would carry a target out of the picture at the limit; for systems
     * that move figures. Along the edge, inwards, and with others coming along it stays as it is.
     *
     * @param move the wanted movement, x and z of the world, in any unit; changed here
     * @return whether it was changed
     */
    public boolean hold(World world, int entity, Vector2 move) {
        if (!enabled || !following || count < 2 || move.isZero() || !has(world, entity)
                || world.get(entity, Transform.class) == null) {
            return false;
        }
        Vector3 at = scratch;
        world.transforms().getWorldPosition(entity, at).add(focusOffset).sub(origin);
        float x = at.dot(right) / across;
        float y = at.dot(up) / along;
        float z = at.dot(ahead);
        // What a metre by this target does to each edge it is at, and those to the two distances (see the system).
        acrossBy.setZero();
        middleBy.setZero();
        alongBy.setZero();
        for (int edge = 0; edge < 4; edge++) {
            float side = edge % 2 == 0 ? 1f : -1f;
            if ((edge < 2 ? x : y) * side - z < edges[edge] - OUTERMOST) {
                continue;
            }
            Vector3 axis = edge < 2 ? right : up;
            float scale = side / (edge < 2 ? across : along);
            float gx = axis.x * scale - ahead.x;
            float gz = axis.z * scale - ahead.z;
            if (edge < 2) {
                acrossBy.add(gx / 2f, gz / 2f);
            } else {
                middleBy.add(side * gx * along / (2f * sin), side * gz * along / (2f * sin));
                if (edge == 3) {
                    alongBy.add(gx, gz);
                }
            }
        }
        acrossBy.mulAdd(middleBy, cos);
        alongBy.mulAdd(middleBy, sin / along + cos);
        boolean held = hold(move, acrossBy, wantedAcross) | hold(move, alongBy, wantedAlong);
        if (held) {   // in a corner the one can send it out by the other
            hold(move, acrossBy, wantedAcross);
        }
        return held;
    }

    /** @param by how much farther the camera has to be for a metre along x and z */
    private boolean hold(Vector2 move, Vector2 by, float need) {
        float free = softness > 0f ? MathUtils.clamp((farthest - need) / softness, 0f, 1f) : need < farthest ? 1f : 0f;
        float outwards = move.dot(by);
        if (free >= 1f || outwards <= 0f) {
            return false;
        }
        move.mulAdd(by, -outwards / by.len2() * (1f - free));
        return true;
    }

    private boolean has(World world, int entity) {
        for (int i = 0; i < targets.size; i++) {
            EntityRef ref = targets.get(i);
            if (ref != null && ref.entity(world) == entity) {
                return true;
            }
        }
        return false;
    }
}
