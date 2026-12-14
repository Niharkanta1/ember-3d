package dev.ember3d.kit.stats;

import dev.ember3d.core.PublicApi;

/**
 * How a {@link Modifier} changes an attribute (F3-045). The value is {@code (base + Σ ADD) × (1 + Σ MULTIPLY)}, or the
 * latest {@code OVERRIDE}.
 */
@PublicApi
public enum ModifierKind {
    /** Adds the value to the base. */
    ADD,
    /** Adds the value, a fraction (0.2 = +20%), to the summed percentage. */
    MULTIPLY,
    /** Replaces the result; the latest added wins. */
    OVERRIDE
}
