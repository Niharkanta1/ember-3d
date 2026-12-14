/**
 * Seeded world generation (F3-038, ADR3-006): {@link dev.ember3d.kit.procgen.SectorGenerator} places room modules
 * (F3-035) on a sector's grid from {@link dev.ember3d.kit.procgen.ProcgenRules} and a world seed, and returns a
 * {@link dev.ember3d.kit.procgen.SectorLayout}: plain data for streaming, saves and the minimap. Neighbouring sectors
 * meet at one door per edge. {@link dev.ember3d.kit.procgen.WorldStreamer} (F3-039) generates sectors as the player
 * approaches and loads their rooms within a per-frame budget. It uses no other kit feature package (ADR3-007).
 */
package dev.ember3d.kit.procgen;
