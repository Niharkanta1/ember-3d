package dev.ember3d.kit.common;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Hit points (F-021). Changed through {@link HealthSystem}, which also counts down the invulnerability window. */
@PublicApi
public final class Health {
    /** Full health. */
    @FieldHelp(min = 1f)
    public int max = 3;
    /** Current health; -1 starts full. */
    @FieldHelp(value = "-1 starts with max", min = -1f)
    public int current = -1;
    /** After a hit, further damage is ignored for this long (seconds). */
    @FieldHelp(value = "after a hit", unit = "s", min = 0f)
    public float invulnerableSeconds = 0.5f;
    /**
     * Every hit costs {@code amount x damageMultiplier} (difficulty, armour). With health counted in small units, whole
     * numbers can express halving too: Gold in Shadows counts quarter hearts and uses 1 (easy), 2 (normal), 3 (hard).
     */
    public int damageMultiplier = 1;
    /** Despawn the entity when it dies (see {@link Despawn}). */
    public boolean destroyOnDeath;
    /** Runtime: seconds of invulnerability left. */
    public float invulnerableLeft;
    /** Runtime: set once health reaches 0. */
    public boolean dead;
}
