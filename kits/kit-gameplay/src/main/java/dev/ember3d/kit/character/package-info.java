/**
 * Characters. Top-down movement without physics (F3-028): {@link dev.ember3d.kit.character.CharacterMotor} walks,
 * turns, dodges and takes knockback on the ground plane through planar collision;
 * {@link dev.ember3d.kit.character.TwinStickControl} steers it from twin-stick input. Movement on uneven ground for any
 * camera (F3-064): {@link dev.ember3d.kit.character.CharacterController}, steered by
 * {@link dev.ember3d.kit.character.CharacterControls}. Uses {@code kit.common} only among the kit's feature packages
 * (ADR3-007).
 */
package dev.ember3d.kit.character;
