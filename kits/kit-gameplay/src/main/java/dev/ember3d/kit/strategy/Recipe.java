package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/**
 * How something is made (F3-149); an entry of {@code work.json}.
 *
 * @param kind the kind of work, such as farm, craft or cook
 * @param in what it takes
 * @param out what comes out
 * @param seconds how long it takes somebody of the usual skill and mood
 */
@PublicApi
public record Recipe(String name, String kind, Price in, Price out, float seconds) {
}
