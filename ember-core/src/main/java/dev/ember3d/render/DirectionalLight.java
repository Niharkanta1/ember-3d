package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A sun-like light (F3-013) shining along its entity's world forward axis (+Z), for example after
 * {@code transform.lookAt(...)}. A component: add it next to a {@code Transform}. Every model gets every directional
 * light, up to the quality tier's slots (2 on {@code LOW_POLY}, 4 on {@code SEMIREALISTIC}).
 *
 * <p>The first one with {@link #castsShadows} renders the shadow map ({@link Lighting#shadows}); a world without
 * directional lights gets a default sun ({@link Lighting#defaultSun}). In prefab JSON:
 * {@code "DirectionalLight": { "color": "#fff2e0", "intensity": 3 }}.
 */
@PublicApi
public final class DirectionalLight {

    /** Light colour, linear 0-1. */
    public final Color color = new Color(Color.WHITE);
    /** Brightness, 0 or more. */
    @FieldHelp(min = 0f)
    public float intensity = 3f;
    /** Whether it casts the shadow map; only the first such light does. */
    public boolean castsShadows = true;
}
