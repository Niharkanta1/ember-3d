package dev.ember3d.render;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A box of a level, mostly a room, whose things reflect the room and have its light in their shade, instead of the
 * sky's (F3-154). A component: add it next to a {@code Transform}, whose place is the box's middle and which turns and
 * scales it. In prefab and map JSON: {@code "ReflectionProbe": { "size": [8, 3, 6] }}.
 *
 * <p>All around the box's middle a picture is taken of what stands still, without skinned models and particles: when
 * the probe is first drawn, and again at {@link SkyLight#refresh()}. With a {@link #picture} from the editor nothing is
 * taken. A model uses the probe that its own middle is in, so a wall between two rooms should be two models. Only on
 * {@link QualityTier#SEMIREALISTIC}; others ignore it.
 */
@PublicApi
public final class ReflectionProbe {
    /** From side to side, in metres, each above 0. The sides should be where the room's walls are. */
    @FieldHelp(value = "from side to side; best where the walls are", unit = "m", min = 0f)
    public final Vector3 size = new Vector3(10f, 4f, 10f);
    /** Metres around the box's sides, half of them outside, over which it changes to the next box or the sky. */
    @FieldHelp(value = "over how much it changes to the next one", unit = "m", min = 0f)
    public float margin = 1f;
    /** Times the light and the reflections, 0 or more. */
    @FieldHelp(value = "times its light and reflections", min = 0f)
    public float intensity = 1f;
    /** The asset ID of a picture that the editor took, a {@code .probe.hdr} file; empty: taken when first drawn. */
    @FieldHelp("a picture taken by the editor; empty: taken when the map is loaded")
    public String picture = "";
}
