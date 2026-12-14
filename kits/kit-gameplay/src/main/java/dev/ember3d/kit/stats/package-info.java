/**
 * Attributes and modifiers (F3-045): a {@link dev.ember3d.kit.stats.Stats} component holds an entity's modifiers
 * (add, multiply, override; permanent or timed; by source) and computes each attribute's value from a base;
 * {@link dev.ember3d.kit.stats.StatsSystem} writes the values into component fields through
 * {@link dev.ember3d.kit.stats.StatBinding}s the game registers, so upgrades, buffs and equipment change numbers the
 * other kits already read. Among the kit's feature packages it uses only {@code kit.common} (ADR3-007).
 */
package dev.ember3d.kit.stats;
