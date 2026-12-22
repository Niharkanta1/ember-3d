package dev.ember3d.terrain;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Keeps an entity that moves on the plane, such as a character without physics, on the terrain (F3-113): it goes up
 * and down with the ground, slides along ground that is too steep for it, and stops at the terrain's edge and at holes.
 * Needs a {@link TerrainWalkSystem}. Characters with physics need none, as the ground is solid for them.
 */
@PublicApi
public final class TerrainWalker {

    /** The steepest ground it walks up, in degrees; it walks down any. */
    @FieldHelp(value = "the steepest ground it walks up", unit = "°", min = 0f, max = 90f)
    public float maxSlope = 45f;
    /** Its feet over the ground, in metres. */
    @FieldHelp(value = "its feet over the ground", unit = "m")
    public float offset;

    /** Where it stood after the last step. */
    final Vector3 last = new Vector3(Float.NaN, 0f, 0f);
}
