package dev.ember3d.kit.common;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * Hit-flash timing (F3-008; Ember2D F-026): {@link #strength} is 1 for {@link #seconds} after the entity is
 * {@link Damaged}, then 0. Phase 1's model rendering adds the field that {@link HitFlashSystem} writes the flash into;
 * until then games and tests can read {@link #strength}.
 */
@PublicApi
public final class HitFlash {
    public float seconds = 0.1f;
    public final Color color = new Color(Color.WHITE);
    /** Runtime: seconds of flash left. */
    public float left;
    /** Runtime: 1 while flashing, else 0. */
    public float strength;
}
