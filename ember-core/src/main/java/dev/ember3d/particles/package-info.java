/**
 * 3D particles (F3-031): {@link dev.ember3d.particles.ParticleEffect}s described once, bursts fired from anywhere
 * through {@link dev.ember3d.particles.Particles} ({@code context.particles()}), and steady sources on entities
 * ({@link dev.ember3d.particles.ParticleEmitter}, {@link dev.ember3d.particles.ParticleEmitterSystem}). Particles are
 * simulated on the CPU in reused arrays and drawn as camera-facing quads by the world pass, in one draw call per
 * texture and blend mode, unlit and unsorted. Depends on {@code ember.core}, {@code ember.ecs} and
 * {@code ember.render}.
 */
package dev.ember3d.particles;
