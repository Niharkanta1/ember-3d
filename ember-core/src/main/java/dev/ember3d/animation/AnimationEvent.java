package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/**
 * A clip of the entity passed a moment that has a name in the model's clip file (F3-068), for example a foot coming
 * down. Queued once on every pass, whatever the frame rate, also for characters out of view. Of two mixed clips the
 * heavier one sends, in a fade the new one; an {@link AnimationLayer} sends its own.
 *
 * <pre>{@code
 * events.on(AnimationEvent.class, e -> { if (e.name().equals("step")) sound.play("step"); });
 * }</pre>
 */
@PublicApi
public record AnimationEvent(int entity, String clip, String name) {
}
