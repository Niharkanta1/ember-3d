/**
 * Level loading (F3-021, ADR3-006): glTF files authored in Blender become entities. Mesh nodes are drawn, nodes with
 * custom properties become prefabs, spawn points and lights. Colliders and triggers (Phase 2) are read from
 * {@link dev.ember3d.scene3d.LevelNode#properties}. Room modules (F3-035): {@link dev.ember3d.scene3d.RoomModules} reads
 * a room's footprint, role and door sockets from its glTF, and {@link dev.ember3d.scene3d.RoomGrid} places rooms on the
 * grid.
 */
package dev.ember3d.scene3d;
