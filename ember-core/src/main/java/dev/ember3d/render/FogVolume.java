package dev.ember3d.render;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A box or ball with lit fog of its own (F3-166): a cellar, a swamp, a spell. A component: add it next to a
 * {@code Transform}, whose place is its middle and which turns and scales it. In prefab and map JSON:
 * {@code "FogVolume": { "size": [6, 2, 6], "thickness": 0.3 }}. Its colour, its slow clouds and how it shines towards
 * lights are those of {@link LitFog}, which need not be on. The sixteen nearest in a view are drawn. Only on
 * {@link QualityTier#SEMIREALISTIC}; others ignore it.
 */
@PublicApi
public final class FogVolume {
    /** From side to side, in metres. */
    @FieldHelp(value = "from side to side", unit = "m", min = 0f)
    public final Vector3 size = new Vector3(6f, 2f, 6f);
    /** A ball, or an egg where the sides differ, instead of a box. */
    @FieldHelp("a ball instead of a box")
    public boolean round;
    /** How much it hides, for each metre, on top of the fog around it. */
    @FieldHelp(value = "how much it hides in a metre", min = 0f)
    public float thickness = 0.2f;
    /** Metres from its sides inwards over which it gets as thick as that. */
    @FieldHelp(value = "how far in it reaches its full thickness", unit = "m", min = 0f)
    public float edge = 1f;
}
