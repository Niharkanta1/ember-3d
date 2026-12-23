package dev.ember3d.animation;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Hangs an entity on a bone of its parent's model (F3-135): a sword in a hand, a hat, a lantern with its light, an
 * effect at a foot. The parent is the entity it was given with {@code world.transforms().setParent}, or the one above
 * it in a prefab; when that one has no {@code Model}, the next above that has.
 *
 * <pre>{@code
 * int sword = prefabs.spawn(world, "prefab.sword", 0, 0, 0);
 * world.transforms().setParent(sword, player, false);
 * world.add(sword, new BoneAttachment("handslot.r"));
 * }</pre>
 *
 * Each frame, after the parent is posed and before anything is drawn, the engine writes position and rotation of the
 * entity's {@code Transform}; its scale stays its own, times that of the parent. Its children, lights and trails go
 * with it. In a fixed step it is where it was drawn last. With an unknown bone, a message lists those there are and
 * the entity stays where its {@code Transform} says. Plain data.
 */
@PublicApi
public final class BoneAttachment {

    /** The bone's name in the model file; the message for a wrong one lists them. */
    public String bone = "";
    /** Metres from the bone, along the bone's axes and in the parent's scale. */
    public final Vector3 offset = new Vector3();
    /** Turned against the bone, degrees: around x (pitch), y (yaw) and z (roll). */
    public final Vector3 turn = new Vector3();

    /** For the component registry and prefabs. */
    public BoneAttachment() {
    }

    public BoneAttachment(String bone) {
        this.bone = bone;
    }
}
