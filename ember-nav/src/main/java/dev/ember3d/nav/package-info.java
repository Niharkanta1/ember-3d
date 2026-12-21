/**
 * Navigation meshes (F3-095, ADR3-008), beside the grid navigation of {@code ember.navgrid}: a
 * {@link dev.ember3d.nav.NavMeshBuilder} makes a {@link dev.ember3d.nav.NavMesh} from a
 * {@link dev.ember3d.nav.NavInput}, whole or as tiles, on the spot or on a worker thread
 * ({@link dev.ember3d.nav.NavBuilds}); {@link dev.ember3d.nav.NavMeshBytes} saves it. A
 * {@link dev.ember3d.nav.NavQuery} finds ways and points on it (F3-096), {@link dev.ember3d.nav.NavPathRequests} many
 * ways over several frames. Y is up, units are metres and degrees. Games that use this module need Android 7.
 */
package dev.ember3d.nav;
