package dev.ember3d.render;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A round shadow on the ground below an entity (F3-073), which shows where a jump will land. With a
 * {@code CharacterController} the {@code GroundShadowSystem} of {@code kit.character} finds its place; other games call
 * {@link #place} at the fixed step themselves. Over a pit there is none.
 *
 * <p>The entity's {@code Transform} is taken as its feet. Beside a shadow of the sun it fades in with the height, so
 * that a standing character does not have two.
 */
@PublicApi
public final class GroundShadow {

    /** Metres. */
    @FieldHelp(unit = "m", min = 0f)
    public float radius = 0.45f;
    /** Darkness on the ground, 0 to 1. */
    @FieldHelp(min = 0f, max = 1f)
    public float strength = 0.55f;
    /** Metres above the ground at which it has vanished; it grows fainter and wider on the way. */
    @FieldHelp(value = "above the ground, where the shadow is gone", unit = "m", min = 0f)
    public float maxHeight = 6f;
    /** Part of the radius for which there is ground, 0 to 1: near an edge it is drawn smaller than it sticks out. */
    public float fit = 1f;
    /** Where the ground is; set by {@link #place}. */
    public final Vector3 point = new Vector3();
    /** Out of the ground, length 1; set by {@link #place}. */
    public final Vector3 normal = new Vector3(0f, 1f, 0f);
    /** Whether there is ground; without it nothing is drawn. */
    public boolean onGround;

    private final Vector3 before = new Vector3();

    public GroundShadow() {
    }

    /** Puts it on the ground. Call it once in every fixed step: it is drawn between this place and the one before. */
    public void place(Vector3 point, Vector3 normal) {
        before.set(onGround ? this.point : point);
        this.point.set(point);
        this.normal.set(normal);
        onGround = true;
    }

    /** There is no ground below. */
    public void remove() {
        onGround = false;
    }

    /** The place between the last step's, at 0, and this one's, at 1. */
    public Vector3 getInterpolatedPoint(float alpha, Vector3 out) {
        return out.set(before).lerp(point, alpha);
    }
}
