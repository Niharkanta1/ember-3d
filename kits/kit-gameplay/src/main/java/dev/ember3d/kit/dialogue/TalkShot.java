package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;

/** Where the camera of a conversation stands (F3-133); a line of the story asks for one with {@code #shot:close}. */
@PublicApi
public enum TalkShot {
    /** Past the shoulder of who listens, at who speaks. */
    SHOULDER,
    /** The speaker's face. */
    CLOSE,
    /** Both, from the side. */
    BOTH,
    /** Both and where they are, from the side and above. */
    WIDE
}
