/**
 * Level loading (F3-021, ADR3-006): glTF files authored in Blender become entities. Mesh nodes are drawn, nodes with
 * custom properties become prefabs, spawn points and lights. Colliders, triggers (Phase 2) and room sockets (Phase 3)
 * are read from {@link dev.ember3d.scene3d.LevelNode#properties}.
 */
package dev.ember3d.scene3d;
