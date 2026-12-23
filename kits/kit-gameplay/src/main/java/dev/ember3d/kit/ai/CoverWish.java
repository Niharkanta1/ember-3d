package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/** What cover one looks for (F3-130). Metres. */
@PublicApi
public final class CoverWish {

    /** It goes this far at most, as the crow flies. */
    public float within = 18f;
    /** It likes to be this far from the threat. */
    public float distance = 12f;
    /** Nearer to the threat than this it goes the less gladly the nearer it is. */
    public float least = 5f;
    /** It looks for a place from which it sees the threat from another side. */
    public boolean flank;
    /** A point it does not want, such as the one it just left; -1 for none. */
    public int not = -1;
    /** What it can walk on, as {@link Walker#kind}. */
    public int kind;
    /** How many places are looked at closely, best first: up to twelve rays each. */
    public int looks = 4;
    /** So many of the best are passed over: those that were looked at in vain before. */
    public int skip;
}
