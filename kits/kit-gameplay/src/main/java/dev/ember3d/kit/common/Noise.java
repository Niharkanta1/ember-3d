package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * Something loud happened at a place (F3-085): a shot, an explosion, a crate breaking. {@code kit.ai}'s listeners
 * within {@code loudness} metres hear it, through walls. {@code Weapon.loudness} sends it for shots;
 * a game publishes its own:
 *
 * <pre>{@code events.publish(new Noise(x, y, z, 25f, player)); }</pre>
 *
 * @param source who made it, so that its own team does not mind; {@code World.NONE} for nobody's
 */
@PublicApi
public record Noise(float x, float y, float z, float loudness, int source) {
}
