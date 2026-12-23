package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import dev.ember3d.assets.internal.BakedClips;

/** One part of a model whose copies take their poses from a picture (F3-143); a renderable's {@code userData}. */
final class BakedPart {

    final BakedClips clips;
    final NodePart part;
    /** Its first bone in the picture. */
    final int firstBone;

    BakedPart(BakedClips clips, NodePart part, int firstBone) {
        this.clips = clips;
        this.part = part;
        this.firstBone = firstBone;
    }

    /** The part a renderable shows, or null when it is not baked. */
    static BakedPart of(Renderable r) {
        return r.userData instanceof BakedPart b ? b : null;
    }
}
