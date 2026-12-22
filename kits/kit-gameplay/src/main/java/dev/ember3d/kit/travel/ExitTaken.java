package dev.ember3d.kit.travel;

import dev.ember3d.core.PublicApi;

/**
 * An exit is taken (F3-126). Published before the next scene is made, so what the game wants to carry over, such as
 * health or items, can be put aside here.
 *
 * @param entity who went through, or {@code World.NONE} when the game opened the way itself
 * @param arrival the tag of the spawn point in the next map, never empty
 */
@PublicApi
public record ExitTaken(int exit, int entity, String map, String arrival) {
}
