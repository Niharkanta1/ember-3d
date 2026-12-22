/**
 * Seeded world generation (F3-038, ADR3-006): {@link dev.ember3d.kit.procgen.SectorGenerator} places room modules
 * (F3-035) on a sector's grid from {@link dev.ember3d.kit.procgen.ProcgenRules} and a world seed, and returns a
 * {@link dev.ember3d.kit.procgen.SectorLayout}: plain data for streaming, saves and the minimap. Neighbouring sectors
 * meet at one door per edge. {@link dev.ember3d.kit.procgen.WorldStreamer} (F3-039) generates sectors as the player
 * approaches and loads their rooms within a per-frame budget; {@link dev.ember3d.kit.procgen.WorldState} (F3-040)
 * keeps what changed in each room in the world flags; {@link dev.ember3d.kit.procgen.Rooms} (F3-041) runs room fights,
 * doors and keys.
 *
 * <p>Dungeons (F3-111) are separate from sectors: {@link dev.ember3d.kit.procgen.DungeonGenerator} makes a
 * {@link dev.ember3d.kit.procgen.DungeonLayout} from {@link dev.ember3d.kit.procgen.DungeonRules}, and
 * {@link dev.ember3d.kit.procgen.DungeonBuilder} builds it of tiles. Among the kit's feature packages it uses only
 * {@code kit.common} (ADR3-007).
 */
package dev.ember3d.kit.procgen;
