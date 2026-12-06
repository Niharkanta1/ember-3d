package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/**
 * Queued when a clip that does not loop ({@link Animator#loop} false) reaches its end (F3-026).
 *
 * @param entity the entity whose {@link Animator} played it
 * @param clip   the clip's name
 */
@PublicApi
public record AnimationFinished(int entity, String clip) {
}
