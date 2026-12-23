package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;

/** One can talk to it (F3-132), through {@link Talks}. Many can share one story. */
@PublicApi
public final class Talker {
    /** The asset of the Ink story, for example {@code ink.village}; one in the player's language comes first. */
    public String story = "";
    /** Where in the story it begins: a knot or stitch ({@code smith}, {@code smith.shop}). Empty: where it stands. */
    public String knot = "";
    /** The name shown, or a string ID. Lines of a speaker called this are theirs. */
    public String name = "";
    /** Turns to whoever talks to it; false for a notice board. */
    public boolean turns = true;
    /** Where its eyes are above its feet, metres, for {@link TalkCamera}; 0: as high as that camera says. */
    public float eyeHeight;
}
