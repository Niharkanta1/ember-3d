/**
 * Skeletal animation playback (F3-026): an {@link dev.ember3d.animation.Animator} next to a skinned
 * {@code Model} plays the model's glTF clips by name, with cross-fades, speed, looping and
 * {@link dev.ember3d.animation.AnimationFinished} events. Clips advance with the game's scaled frame time in the
 * render phase. Layers, state machines, root motion and keyed events are Phase 5. Depends on {@code ember.core},
 * {@code ember.ecs}, {@code ember.event} and {@code ember.render}.
 */
package dev.ember3d.animation;
