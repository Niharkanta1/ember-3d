package dev.ember3d.animation;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;

/**
 * The {@link LimbIk}s of an entity's model (F3-161), a component. After its animation, and after
 * {@link PoseOverride#after}, the engine lets each reach for its target, in this order: one that follows a bone of
 * another limb comes after that one.
 *
 * <pre>{@code
 * LimbIk left = new LimbIk("upperarm.l", "lowerarm.l", "hand.l");
 * world.add(hero, new Limbs()).all.add(left);
 * left.target.set(grip);
 * }</pre>
 */
@PublicApi
public final class Limbs {

    public final Array<LimbIk> all = new Array<>(true, 4);
}
