/**
 * Planar collision on the XZ plane (F3-023, ADR3-005): {@link dev.ember3d.collision.Collider} shapes (circles, turned
 * boxes, convex polygons) with height ranges and layers; {@link dev.ember3d.collision.Collision} moves circle
 * {@link dev.ember3d.collision.Mover}s with sliding and answers rays, circle casts and overlaps; the fixed-step
 * {@link dev.ember3d.collision.CollisionSystem} keeps its grid in sync and queues trigger events. Pure Java and
 * deterministic; nothing allocates per call. Depends only on {@code ember.core}, {@code ember.ecs} and
 * {@code ember.event}.
 */
package dev.ember3d.collision;
