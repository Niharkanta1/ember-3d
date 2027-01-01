package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;

/** Somebody who walks for ever between the spawn points of their map whose tag is their own name. */
public final class Round {
    /** Seconds at each. */
    public float rest = 4f;
    final Array<Vector3> spots = new Array<>();
    int next;
    float waited;
}
