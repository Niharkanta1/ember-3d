/**
 * Using things in the world (F3-047): {@link dev.ember3d.kit.interaction.InteractionSystem} keeps each
 * {@link dev.ember3d.kit.interaction.Interactor}'s focus on the best {@link dev.ember3d.kit.interaction.Interactable}
 * in reach and publishes {@link dev.ember3d.kit.interaction.Interacted} when its action is pressed or held;
 * {@link dev.ember3d.kit.interaction.InteractionPrompt} shows what will happen above the focused thing. Among the kit's
 * feature packages it uses only {@code kit.common} (ADR3-007).
 */
package dev.ember3d.kit.interaction;
