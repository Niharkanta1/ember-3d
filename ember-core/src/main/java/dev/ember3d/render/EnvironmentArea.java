package dev.ember3d.render;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A part of a level with an environment of its own (F3-124), such as a cave or a swamp: a box or a ball around its
 * entity's place, turned and scaled with it. A component: add it next to a {@code Transform}. An
 * {@link EnvironmentAreaSystem} lays the environment over the shown one; what its file leaves out stays as it is
 * outside, so a cave's file may have only a fog and a grade. In prefab JSON: {@code "EnvironmentArea":
 * { "environment": "env.cave", "halfSize": [8, 3, 12], "blend": 4 }}.
 */
@PublicApi
public final class EnvironmentArea {
    /** The asset ID of the environment; empty for none. */
    @FieldHelp("the environment inside")
    public String environment = "";
    /** Metres from the middle to each side, each above 0; for a ball the reach along each axis. */
    @FieldHelp(value = "from the middle to the sides", unit = "m", min = 0f)
    public final Vector3 halfSize = new Vector3(5f, 5f, 5f);
    /** A ball instead of a box. */
    @FieldHelp("a ball instead of a box")
    public boolean ball;
    /** Metres outside the area over which its environment comes in; 0 or more. Inside it is there in full. */
    @FieldHelp(value = "how far outside it begins", unit = "m", min = 0f)
    public float blend = 3f;
    /** Where areas meet, the one with the higher priority lies over the others. */
    @FieldHelp("the higher one lies over the others")
    public int priority;
}
