package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;

/**
 * The conversation went on (F3-132): a new line, or only new choices with an empty text; see {@link Talks#current()}.
 *
 * @param speaking whose line it is, or {@code World.NONE} for a narrator
 */
@PublicApi
public record TalkLine(int speaking, String text) {
}
