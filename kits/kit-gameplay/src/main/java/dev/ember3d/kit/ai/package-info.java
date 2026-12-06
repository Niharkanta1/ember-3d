/**
 * Enemy and NPC behaviour (F3-030): {@link dev.ember3d.kit.ai.Senses} (sight on the plane with memory),
 * {@link dev.ember3d.kit.ai.Brain} with named {@link dev.ember3d.kit.ai.AiState}s, and
 * {@link dev.ember3d.kit.ai.Swarm} steering on shared flow fields. It acts through {@code kit.common}'s {@code Intent},
 * which {@code kit.character} and {@code kit.combat} read; it uses {@code kit.common} only among the kit's feature
 * packages (ADR3-007).
 */
package dev.ember3d.kit.ai;
