package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/** A place behind something, as {@link CoverPoints#find} gives it (F3-130). */
@PublicApi
public final class CoverSpot {

    /** Its number in {@link CoverPoints}, or -1 for none. */
    public int point = -1;
    /** Where to stand, at the ground. */
    public final Vector3 place = new Vector3();
    /** Where to stand to shoot: the place itself for {@link CoverKind#LOW}, else beside the cover. */
    public final Vector3 peek = new Vector3();
    public CoverKind kind = CoverKind.LOW;
}
