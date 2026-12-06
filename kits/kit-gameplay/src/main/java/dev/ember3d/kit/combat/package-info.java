/**
 * Weapons, fire patterns and pooled projectiles (F3-029): a {@link dev.ember3d.kit.combat.Weapon} fires through the
 * {@link dev.ember3d.kit.combat.ProjectileSystem}, whose projectiles hurt {@code kit.common} hurtboxes of other teams,
 * stop at walls and leave impact decals. Uses {@code kit.common} only among the kit's feature packages (ADR3-007).
 */
package dev.ember3d.kit.combat;
