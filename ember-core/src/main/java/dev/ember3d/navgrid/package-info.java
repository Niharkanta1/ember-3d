/**
 * Grid navigation on the XZ plane (F3-025, ADR3-008): a {@link dev.ember3d.navgrid.NavGrid} of walkable cells with
 * costs, built from planar colliders by {@link dev.ember3d.navgrid.NavGridBuilder}; A* paths
 * ({@link dev.ember3d.navgrid.PathFinder}) for single agents and {@link dev.ember3d.navgrid.FlowField}s shared by
 * swarms. Cells may have heights (F3-086): a {@link dev.ember3d.navgrid.NavAgent} then walks, drops and jumps from
 * cell to cell, and {@link dev.ember3d.navgrid.NavObstacles} keeps them blocked where things stand that may move. Pure
 * Java and deterministic; nothing allocates per query or rebuild. Depends only on {@code ember.core},
 * {@code ember.ecs} and {@code ember.collision}.
 */
package dev.ember3d.navgrid;
