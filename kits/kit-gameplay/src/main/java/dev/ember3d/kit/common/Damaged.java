package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * Damage was applied (F3-008; Ember2D F-021). The knockback is a world-space vector for {@code kit.combat} and
 * {@code kit.character} to apply.
 */
@PublicApi
public record Damaged(int target, int source, int amount, int healthLeft, float knockbackX, float knockbackY,
        float knockbackZ) {
}
