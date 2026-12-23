package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;

/** A conversation began (F3-132); its first {@link TalkLine} follows. */
@PublicApi
public record TalkStarted(int actor, int other) {
}
