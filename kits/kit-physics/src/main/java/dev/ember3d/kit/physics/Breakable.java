package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * A prop that breaks into pieces (F3-087): at 0 {@code Health} (shots, explosions), or when it strikes something faster
 * than {@link #breakSpeed}. {@link PropBreakSystem} swaps it for its pieces, which fly off with its velocity and the
 * last hit's push and fade out; a destroyed prop stays broken in an area that {@code WorldState} keeps.
 *
 * <pre>{@code
 * "Health": { "max": 30 },
 * "Breakable": { "breakSpeed": 9, "pieces": ["prefab.plank", "prefab.plank"],
 *                "pieceOffsets": [0.2, 0.1, 0, -0.2, 0.1, 0], "breakEffect": "fx.splinters", "drops": "loot.crate" }
 * }</pre>
 *
 * For breaking by impact the prop's {@code RigidBody.hitSpeed} must be set, at most {@link #breakSpeed}.
 */
@PublicApi
public final class Breakable {
    /** The piece prefabs, 0 to 6; each needs a dynamic {@code RigidBody}. */
    public String[] pieces = new String[0];
    /** Where each piece starts in the prop's space, before its scale: x, y, z per piece, in metres; missing ones are 0. */
    public float[] pieceOffsets = new float[0];
    /** Each piece's share of the last hit's push; missing ones are 1. */
    public float[] piecePushes = new float[0];
    /** Striking something faster than this breaks it or costs health, in metres per second; 0 never. */
    public float breakSpeed;
    /** Health lost per metre per second over {@link #breakSpeed}. */
    public float impactDamage = 4f;
    /** The particle effect played where it breaks, or null. */
    public String breakEffect;
    /** The sound played where it breaks, or null. */
    public String breakSound;
    /** A loot table rolled when it breaks (through the system's {@code LootRoller}), or null. */
    public String drops;

    /** Runtime: the last hit's push (knockback of {@code Damaged}), for the pieces. */
    final Vector3 lastPush = new Vector3();
    /** Runtime: checked by the system once. */
    boolean checked;
    /** Runtime: a break is on its way. */
    boolean breaking;
}
