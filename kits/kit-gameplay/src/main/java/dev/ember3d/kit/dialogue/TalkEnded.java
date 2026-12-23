package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;

/** A conversation is over, and both are free again (F3-132). One of them may be dead. */
@PublicApi
public record TalkEnded(int actor, int other) {
}
